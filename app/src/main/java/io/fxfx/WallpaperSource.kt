package io.fxfx

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import android.os.Process
import android.os.SystemClock
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

// Static wallpaper and Samsung's wallpaper-only thumbnail API. Never capture the display, bypass protected content,
// or use an old image as a substitute after a confirmed wallpaper change.
internal object WallpaperSource {
    private data class Frame(val bitmap:Bitmap,val which:Int,val id:Int)
    private val worker=Executors.newSingleThreadExecutor()
    private val loading=AtomicBoolean(false)
    private val state=Any()
    @Volatile private var frame:Frame?=null
    @Volatile private var rendered:Frame?=null
    @Volatile private var attemptedAt=-60000L
    @Volatile private var lastRevision=-1L
    @Volatile private var generation=0L
    @Volatile private var lastId=-2
    @Volatile private var lastWhich=0
    @Volatile private var unsupportedLive=false
    fun isLiveUnsupported()=unsupportedLive
    @Volatile private var callback:(()->Unit)?=null
    private var lastRendererInput:java.lang.ref.WeakReference<Bitmap>?=null
    fun setOnChanged(action:()->Unit){callback=action}
    private fun notifyChanged(){runCatching{callback?.invoke()}}
    fun invalidate(){
        synchronized(state){generation++;frame=null;rendered=null;lastRendererInput=null;attemptedAt=-60000L;lastId=-2;lastWhich=0;unsupportedLive=false}
        FxModule.log("v0.13 wallpaper invalidated; fresh source requested")
        notifyChanged()
    }
    fun noteRendered(context:Context,which:Int,source:Bitmap){
        // Only a known lock wallpaper from the existing renderer.
        if(unsupportedLive || which and WallpaperManager.FLAG_LOCK==0 || source.isRecycled)return
        val epoch=generation
        val id=runCatching{WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_LOCK)}.getOrDefault(-1)
        if(id<=0)return
        synchronized(state){if(lastRendererInput?.get()===source && rendered?.id==id)return}
        runCatching{
            val b=source.copy(Bitmap.Config.ARGB_8888,false)?:return
            synchronized(state){
                if(epoch!=generation)return
                if(lastId>0 && (lastId!=id || lastWhich!=WallpaperManager.FLAG_LOCK))return
                rendered=Frame(b,WallpaperManager.FLAG_LOCK,id)
                lastRendererInput=java.lang.ref.WeakReference(source)
            }
            notifyChanged()
        }.onFailure{FxModule.log("Wallpaper renderer unavailable",it)}
    }
    fun get(context:Context,revision:Long):Bitmap?{
        val now=SystemClock.uptimeMillis()
        val retry=if(unsupportedLive) 5000L else if(frame==null && rendered==null) 650L else 1800L
        if((revision!=lastRevision || now-attemptedAt>=retry) && loading.compareAndSet(false,true)){
            attemptedAt=now;lastRevision=revision
            val epoch=generation
            val app=context.applicationContext?:context
            worker.execute{
                try{
                    val wm=WallpaperManager.getInstance(app)
                    fun identity():Pair<Int,Int>{
                        val lock=wm.getWallpaperId(WallpaperManager.FLAG_LOCK)
                        return if(lock>0) WallpaperManager.FLAG_LOCK to lock else WallpaperManager.FLAG_SYSTEM to wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM)
                    }
                    val (which,id)=identity()
                    var changed=false
                    synchronized(state){
                        if(epoch!=generation)return@execute
                        if(id!=lastId || which!=lastWhich){
                            frame=null
                            if(rendered?.id!=id || rendered?.which!=which)rendered=null
                            lastId=id;lastWhich=which;unsupportedLive=false;changed=true
                        }
                    }
                    if(changed)notifyChanged()
                    val user=runCatching{Process.myUserHandle().javaClass.getMethod("getIdentifier").invoke(Process.myUserHandle()) as Int}.getOrDefault(0)
                    val live=runCatching{wm.javaClass.getMethod("getWallpaperInfo",Int::class.javaPrimitiveType).invoke(wm,which) as? android.app.WallpaperInfo}.getOrNull()
                        ?: if(which==WallpaperManager.FLAG_SYSTEM)runCatching{wm.wallpaperInfo}.getOrNull() else null
                    fun type(flag:Int):Int?=runCatching{
                        (wm.javaClass.getMethod("semGetWallpaperType",Int::class.javaPrimitiveType).invoke(wm,flag) as? Number)?.toInt()
                    }.getOrNull()
                    val lockType=type(WallpaperManager.FLAG_LOCK or 4)
                    val sharedType=if(which==WallpaperManager.FLAG_SYSTEM)type(7) else null
                    val layered=lockType==7 || sharedType==7 ||
                        live?.serviceName=="com.samsung.android.wallpaper.live.layered.LayeredWallpaperService"
                    if(layered){
                        // This API is referenced by the supplied Samsung SystemUI
                        // DEX, and the device report shows a wallpaper thumbnail
                        // request for which=6, userId=0, rotation=0 returning a FD.
                        // It is a wallpaper-only preview, not a live screen capture.
                        synchronized(state){if(epoch!=generation)return@execute;rendered=null}
                        if(frame?.let{it.id==id && it.which==which && !it.bitmap.isRecycled}==true)return@execute
                        val display=app.getSystemService(android.hardware.display.DisplayManager::class.java)?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
                        val rotation=display?.rotation?:0
                        var thumbnail:Bitmap?=null
                        var sourceFlag=0
                        val targets=if(which==WallpaperManager.FLAG_SYSTEM)intArrayOf(6,7)else intArrayOf(6)
                        for(flag in targets){
                            thumbnail=runCatching{
                                val method=wm.javaClass.getMethod("semGetThumbnailFileDescriptor",Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,Int::class.javaPrimitiveType)
                                (method.invoke(wm,flag,user,rotation) as? android.os.ParcelFileDescriptor)?.use{
                                    BitmapFactory.decodeFileDescriptor(it.fileDescriptor)
                                }
                            }.onFailure{
                                if(!unsupportedLive)FxModule.log("v0.13 Samsung wallpaper thumbnail request failed: which=$flag",it)
                            }.getOrNull()?.takeUnless{it.isRecycled || it.width<128 || it.height<128}
                            if(thumbnail!=null){sourceFlag=flag;break}
                        }
                        if(identity()!=(which to id)){invalidate();return@execute}
                        val safe=thumbnail?.copy(Bitmap.Config.ARGB_8888,false)
                        if(safe!=null){
                            synchronized(state){if(epoch!=generation)return@execute;frame=Frame(safe,which,id);unsupportedLive=false}
                            FxModule.log("v0.13 layered wallpaper preview ready: which=$sourceFlag id=$id rotation=$rotation ${safe.width}x${safe.height}")
                            notifyChanged()
                        }else{
                            var first=false
                            synchronized(state){if(epoch!=generation)return@execute;first=!unsupportedLive;unsupportedLive=true;frame=null;rendered=null}
                            if(first){FxModule.log("v0.13 layered wallpaper preview unavailable; native draw preserved; retrying");notifyChanged()}
                        }
                        return@execute
                    }
                    if(live!=null){
                        var first=false
                        synchronized(state){if(epoch!=generation)return@execute;first=!unsupportedLive;unsupportedLive=true;frame=null;rendered=null}
                        if(first){FxModule.log("v0.13 other live wallpaper unsupported; native fingerprint retained");notifyChanged()}
                        return@execute
                    }
                    synchronized(state){if(epoch!=generation)return@execute;unsupportedLive=false}
                    if(frame?.let{it.id==id && it.which==which && !it.bitmap.isRecycled}==true)return@execute
                    // Samsung's phone-display flag may be required on some
                    // firmware. Always request the same lock/system target.
                    val flags=intArrayOf(which,which or 4)
                    var native:Bitmap?=null
                    var source=""
                    for(flag in flags){
                        native=runCatching{wm.getWallpaperFile(flag)?.use{BitmapFactory.decodeFileDescriptor(it.fileDescriptor)}}.getOrNull()
                        if(native!=null){source="file:$flag";break}
                    }
                    if(native==null){
                        runCatching{wm.javaClass.getMethod("forgetLoadedWallpaper").invoke(wm)}
                        for(flag in flags){
                            native=runCatching{
                                wm.javaClass.getMethod("getBitmapAsUser",Int::class.javaPrimitiveType,Boolean::class.javaPrimitiveType,Int::class.javaPrimitiveType,Boolean::class.javaPrimitiveType).invoke(wm,user,false,flag,false) as? Bitmap
                            }.getOrNull()?:runCatching{
                                wm.javaClass.getMethod("getBitmap",Int::class.javaPrimitiveType).invoke(wm,flag) as? Bitmap
                            }.getOrNull()
                            if(native!=null){source="manager:$flag";break}
                        }
                    }
                    val image=native?.takeUnless{it.isRecycled}
                    // A change during decode must not publish the stale frame.
                    if(identity()!=(which to id)){invalidate();return@execute}
                    if(image!=null){
                        // Isolate from the framework's mutable/recycled cache.
                        val safe=image.copy(Bitmap.Config.ARGB_8888,false)?:return@execute
                        synchronized(state){if(epoch!=generation)return@execute;frame=Frame(safe,which,id)}
                        FxModule.log("v0.13 wallpaper ready: id=$id which=$which source=$source ${safe.width}x${safe.height}")
                        notifyChanged()
                    }else if(changed)FxModule.log("v0.13 no readable wallpaper yet: id=$id which=$which; retrying with stock icon")
                }catch(t:Throwable){FxModule.log("Automatic wallpaper unavailable",t)}
                finally{loading.set(false)}
            }
        }
        return if(unsupportedLive)null else (rendered?.bitmap?:frame?.bitmap)?.takeUnless{it.isRecycled}
    }
    fun texture(bitmap:Bitmap,w:Int,h:Int,x:Int,y:Int):BitmapShader{
        val scale=maxOf(w.toFloat()/bitmap.width,h.toFloat()/bitmap.height)
        val matrix=Matrix().apply{setScale(scale,scale);postTranslate((w-bitmap.width*scale)*0.5f-x,(h-bitmap.height*scale)*0.5f-y)}
        return BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP).apply{filterMode=BitmapShader.FILTER_MODE_LINEAR;setLocalMatrix(matrix)}
    }
}
