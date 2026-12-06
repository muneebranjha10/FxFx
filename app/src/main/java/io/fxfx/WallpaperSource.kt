package io.fxfx

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.Shader
import android.os.Process
import android.os.SystemClock
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

// Only read the current wallpaper through the existing wallpaper service or its
// own renderer. No screen capture, image picker, files exported or stored.
internal object WallpaperSource {
    private data class Frame(val bitmap: Bitmap,val crop: Rect?,val which:Int)
    private val worker=Executors.newSingleThreadExecutor()
    private val loading=AtomicBoolean(false)
    @Volatile private var frame:Frame?=null
    @Volatile private var rendered:Frame?=null
    @Volatile private var attemptedAt=-60000L
    @Volatile private var lastRevision=-1L
    @Volatile private var generation=0L
    @Volatile private var lastId=-2
    private var lastRendererInput:java.lang.ref.WeakReference<Bitmap>?=null
    fun invalidate(){generation++;frame=null;rendered=null;lastRendererInput=null;attemptedAt=-60000L}
    fun noteRendered(context:Context,which:Int,source:Bitmap){
        if(which and WallpaperManager.FLAG_LOCK==0 || source.isRecycled)return
        if(lastRendererInput?.get()===source && rendered!=null)return
        runCatching {
            val b=source.copy(Bitmap.Config.ARGB_8888,false) ?: return
            rendered=Frame(b,null,which)
            lastRendererInput=java.lang.ref.WeakReference(source)
            FxModule.log("Automatic Samsung lock-wallpaper renderer source: ${b.width}x${b.height}")
        }.onFailure{FxModule.log("Wallpaper renderer unavailable",it)}
    }
    fun get(context:Context,revision:Long):Bitmap?{
        val now=SystemClock.uptimeMillis()
        if((revision!=lastRevision || now-attemptedAt>if(frame==null && rendered==null) 1500L else 5000L) && loading.compareAndSet(false,true)){
            attemptedAt=now;lastRevision=revision
            val epoch=generation
            val app=context.applicationContext?:context
            worker.execute {
                try{
                    val wm=WallpaperManager.getInstance(app)
                    val lockId=wm.getWallpaperId(WallpaperManager.FLAG_LOCK)
                    val which=if(lockId<0)WallpaperManager.FLAG_SYSTEM else WallpaperManager.FLAG_LOCK
                    val id=if(lockId<0)wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM)else lockId
                    if(epoch!=generation)return@execute
                    if(id!=lastId){if(lastId!=-2)rendered=null;lastId=id;frame=null}
                    // Shared live wallpaper has no static image that can be matched safely.
                    val live=runCatching{wm.javaClass.getMethod("getWallpaperInfo",Int::class.javaPrimitiveType).invoke(wm,which)}.getOrNull()
                    if(live!=null || (which==WallpaperManager.FLAG_SYSTEM && wm.wallpaperInfo!=null)){frame=null;rendered=null;return@execute}
                    if(frame!=null && frame?.which==which)return@execute
                    val user=(runCatching{Process.myUserHandle().javaClass.getMethod("getIdentifier").invoke(Process.myUserHandle()) as Int}.getOrNull()?:0)
                    val file=runCatching{wm.getWallpaperFile(which)?.use{BitmapFactory.decodeFileDescriptor(it.fileDescriptor)}}.getOrNull()
                    val native=file?:runCatching{
                        val m=wm.javaClass.getMethod("getBitmapAsUser",Int::class.javaPrimitiveType,Boolean::class.javaPrimitiveType,Int::class.javaPrimitiveType,Boolean::class.javaPrimitiveType)
                        m.invoke(wm,user,false,which,false) as? Bitmap
                    }.getOrNull()?:runCatching{
                        wm.javaClass.getMethod("getBitmap",Int::class.javaPrimitiveType).invoke(wm,which) as? Bitmap
                    }.getOrNull()
                    if(epoch!=generation)return@execute
                    if(native!=null && !native.isRecycled){
                        // getWallpaperFile supplies the wallpaper service image, often already cropped.
                        // Applying an original-image crop again can make the lens visibly misalign.
                        val crop:Rect?=null
                        frame=Frame(native,crop,which)
                        FxModule.log("Automatic wallpaper loaded: ${native.width}x${native.height}, which=$which, crop=$crop")
                    }else FxModule.log("Wallpaper service did not supply current image; retain stock fingerprint")
                }catch(t:Throwable){FxModule.log("Automatic wallpaper unavailable",t)}
                finally{loading.set(false)}
            }
        }
        return rendered?.bitmap?:frame?.bitmap
    }
    fun texture(bitmap:Bitmap,w:Int,h:Int,x:Int,y:Int):BitmapShader{
        val crop=(if(rendered?.bitmap===bitmap)rendered else frame)?.takeIf{it.bitmap===bitmap}?.crop
        val cw=crop?.width()?:bitmap.width;val ch=crop?.height()?:bitmap.height
        val scale=maxOf(w.toFloat()/cw,h.toFloat()/ch)
        val matrix=Matrix().apply{
            setScale(scale,scale)
            postTranslate((w-cw*scale)*0.5f-(crop?.left?:0)*scale-x,(h-ch*scale)*0.5f-(crop?.top?:0)*scale-y)
        }
        return BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP).apply{filterMode=BitmapShader.FILTER_MODE_LINEAR;setLocalMatrix(matrix)}
    }
}
