package io.fxfx

import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.RuntimeShader
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import java.lang.reflect.Executable
import java.util.WeakHashMap
import kotlin.math.hypot

class FxModule : XposedModule() {
    private var process: String? = null
    override fun onModuleLoaded(param: ModuleLoadedParam) { process=param.processName }
    override fun onPackageReady(param: PackageReadyParam) {
        if (!param.isFirstPackage || param.packageName !in SCOPES || (process!=null && process!=param.packageName)) return
        if (installed) return
        installed=true; logger=this; log("FxFx v0.10 process=$process package=${param.packageName}")
        try {
            prefs=getRemotePreferences("fxfx")
            reload(); prefs?.registerOnSharedPreferenceChangeListener(listener)
        } catch(t: Throwable) { log("Preferences unavailable; visual changes disabled",t) }
        try {
            if(param.packageName==BIO) installBio(param.classLoader) else installSystemUi(param.classLoader)
            WallpaperSource.setOnChanged { main.post { targets.keys.toList().forEach { targets[it]?.wallpaperChanged(); it.invalidate() } } }
            main.post { app()?.let { registerWallpaperChanges(it) } }
        } catch(t: Throwable) { log("Hook setup failed",t) }
    }
    private fun hook(method: Executable, block: (XposedInterface.Chain)->Any?) {
        try { hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain -> block(chain) }; log("Hooked ${method.declaringClass.simpleName}.${method.name}") }
        catch(t: Throwable){ log("Hook failed: $method",t) }
    }
    private fun after(type: Class<*>, name: String, action: (Any?)->Unit) {
        type.declaredMethods.filter { it.name==name }.forEach { m -> hook(m) { chain ->
            val result=chain.proceed(); runCatching { action(chain.thisObject) }.onFailure { log(name,it) }; result
        } }
    }
    private fun installBio(loader: ClassLoader) {
        val prefix="$BIO.fingerprint."
        val keyguard=Class.forName(prefix+"UdfpsKeyguardSensorWindow",false,loader)
        val base=Class.forName(prefix+"UdfpsSensorWindow",false,loader)
        val client=Class.forName(prefix+"UdfpsKeyguardClient",false,loader)
        fun attach(window: Any?) {
            if (!keyguard.isInstance(window)) return
            val v=field(window,"mAnimationView") as? ImageView ?: return
            main.post {
                registerWallpaperChanges(v.context)
                if (!targets.containsKey(v)) { targets[v]=Lens(v); log("Samsung keyguard animation view discovered: ${v.width}x${v.height}") }
                installActualIconDraw(v)
                targets[v]?.install()
                v.invalidate()
            }
        }
        for (name in listOf("initSensorLayout","setSensorIcon","showSensorIcon")) after(keyguard,name,::attach)
        for (name in listOf("init","initFromBaseWindow","initLayout","addView","showSensorIcon","setSensorIcon")) after(base,name,::attach)
        for(name in listOf("prepareWindows","start","showSensorIcon","showIconOnAuthenticationFail")) after(client,name){attach(field(it,"mKeyguardWindow"))}
        after(client,"onCaptureStart") { press(it,true) }
        for(name in listOf("onCaptureComplete","onAuthenticationFailed","onAuthenticationError","onAuthenticationSucceeded","stop","stopImmediate")) after(client,name) { press(it,false) }
        val draw=ImageView::class.java.getDeclaredMethod("onDraw",Canvas::class.java)
        hook(draw) { chain ->
            val v=chain.thisObject as? ImageView
            val c=chain.args.firstOrNull() as? Canvas
            val lens=if(v!=null) targets[v] else null
            val rendered=if(v!=null && c!=null && lens!=null) runCatching { lens.replaceStock(c) }.getOrElse { log("Lens draw failed; stock restored",it); lens.disable(); false } else false
            if(rendered) null else chain.proceed()
        }
    }
    // Lottie may override ImageView.onDraw and never call its superclass.
    // Hook the actual subclass drawing method as well as ImageView; only
    // suppress drawing for registered keyguard icons with an active lens.
    private val iconDrawHooks=mutableSetOf<Class<*>>()
    private fun installActualIconDraw(view:ImageView){
        var type:Class<*>?=view.javaClass
        while(type!=null && type!=ImageView::class.java){
            val current=type
            val method=runCatching{current.getDeclaredMethod("onDraw",Canvas::class.java)}.getOrNull()
            if(method!=null){
                if(iconDrawHooks.add(current))hook(method){chain->
                    val icon=chain.thisObject as? ImageView
                    val canvas=chain.args.firstOrNull() as? Canvas
                    val lens=if(icon!=null)targets[icon]else null
                    val handled=if(lens!=null && canvas!=null)runCatching{lens.replaceStock(canvas)}.getOrElse{lens.disable();log("Subclass draw fallback",it);false}else false
                    if(handled)null else chain.proceed()
                }
                return
            }
            type=current.superclass
        }
    }
    private fun press(client: Any?, down: Boolean) {
        val v=field(field(client,"mKeyguardWindow"),"mAnimationView") as? ImageView ?: return
        main.post { targets[v]?.pressed=down; targets[v]?.refresh(); v.invalidate() }
    }
    private var wallpaperRegistered=false
    private var colorsRegistered=false
    private val refreshWallpaper=Runnable{
        WallpaperSource.invalidate()
        app()?.let{if(enabled)WallpaperSource.get(it,revision)}
    }
    private fun registerWallpaperChanges(ctx:Context){
        val context=ctx.applicationContext?:ctx
        if(!wallpaperRegistered)runCatching{
            val filter=android.content.IntentFilter().apply{
                addAction(android.content.Intent.ACTION_WALLPAPER_CHANGED)
                addAction(android.content.Intent.ACTION_SCREEN_ON)
            }
            context.registerReceiver(object:android.content.BroadcastReceiver(){
                override fun onReceive(c:Context?,i:android.content.Intent?){
                    if(i?.action==android.content.Intent.ACTION_WALLPAPER_CHANGED){
                        main.removeCallbacks(refreshWallpaper)
                        main.postDelayed(refreshWallpaper,180)
                    }else if(i?.action==android.content.Intent.ACTION_SCREEN_ON){
                        if(enabled)WallpaperSource.get(context,revision)
                        targets.keys.toList().forEach{targets[it]?.install();targets[it]?.refresh();it.invalidate()}
                    }
                }
            },filter,Context.RECEIVER_EXPORTED)
            wallpaperRegistered=true
        }.onFailure{log("Wallpaper receiver unavailable",it)}
        if(!colorsRegistered)runCatching{
            val wm=android.app.WallpaperManager.getInstance(context)
            wm.addOnColorsChangedListener(android.app.WallpaperManager.OnColorsChangedListener{_,which->
                if(which and 3!=0){
                    main.removeCallbacks(refreshWallpaper)
                    main.postDelayed(refreshWallpaper,350)
                }
            },main)
            colorsRegistered=true
        }.onFailure{log("Wallpaper colors listener unavailable",it)}
    }
    private fun installSystemUi(loader: ClassLoader) {
        runCatching {
            val engine=Class.forName("com.android.systemui.wallpapers.ImageWallpaper\$CanvasEngine",false,loader)
            engine.declaredMethods.filter{it.name=="drawFrameOnCanvas"}.forEach{method->hook(method){chain->
                val result=chain.proceed()
                if(enabled)runCatching{
                    val w=(call(chain.thisObject,"getWallpaperFlags") as? Int) ?: (field(chain.thisObject,"mWhich") as? Number)?.toInt() ?: 0
                    val b=chain.args.firstOrNull{it is android.graphics.Bitmap} as? android.graphics.Bitmap
                    val ctx=call(chain.thisObject,"getDisplayContext") as? Context ?: app()
                    if(b!=null && ctx!=null && runCatching{ctx.display?.displayId==Display.DEFAULT_DISPLAY}.getOrDefault(false))WallpaperSource.noteRendered(ctx,w,b)
                }.onFailure{log("Wallpaper source hook failed",it)}
                result
            }}
        }.onFailure{log("Samsung wallpaper renderer hook unavailable",it)}
        val monitor=Class.forName("com.android.keyguard.KeyguardUpdateMonitor",false,loader)
        monitor.declaredMethods.filter { it.name=="onFingerprintAuthenticated" && it.parameterTypes.size==2 }.forEach { m ->
            hook(m) { chain ->
                // Observe a real success only; never alter arguments, result or keyguard state.
                val ctx=field(chain.thisObject,"mContext") as? Context ?: app()
                val eligible=runCatching { enabled && ripple && ctx!=null && ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked==true }.getOrDefault(false)
                val point=if(eligible) (call(field(chain.thisObject,"mAuthController"),"getUdfpsLocation") as? android.graphics.Point)?.let{PointF(it.x.toFloat(),it.y.toFloat())} else null
                val result=chain.proceed()
                if(eligible && ctx!=null) main.post { runCatching { Ripple.play(ctx,point) }.onFailure { log("Ripple unavailable",it) } }
                result
            }
        }
        monitor.declaredMethods.filter { it.name=="setKeyguardShowing" || it.name=="onKeyguardVisibilityChanged" || it.name=="handleKeyguardVisibilityChanged" }.forEach { m ->
            hook(m) { chain -> val result=chain.proceed(); if(enabled) (field(chain.thisObject,"mContext") as? Context ?: app())?.let { WallpaperSource.get(it,revision) }; result }
        }
        main.post { app()?.let { if(enabled) WallpaperSource.get(it,revision) } }
    }
    companion object {
        internal const val BIO="com.samsung.android.biometrics.app.setting"
        internal val SCOPES=setOf(BIO,"com.android.systemui")
        private var installed=false
        private var logger: XposedInterface?=null
        private var prefs: SharedPreferences?=null
        private val main=Handler(Looper.getMainLooper())
        private val targets=WeakHashMap<ImageView,Lens>()
        @Volatile internal var enabled=false
        @Volatile internal var ripple=true
        @Volatile internal var revision=0L
        private val listener=SharedPreferences.OnSharedPreferenceChangeListener { _,_->reload(); main.post { targets.keys.toList().forEach { targets[it]?.refresh(); it.invalidate() }; app()?.let { if(enabled) WallpaperSource.get(it,revision) } } }
        private fun reload() { runCatching { enabled=prefs?.getBoolean("enabled",false) ?: false; ripple=prefs?.getBoolean("ripple",true) ?: true; revision=prefs?.getLong("wallpaper_revision",0L) ?: 0L }.onFailure { enabled=false } }
        internal fun log(s: String,t: Throwable?=null) { if(t==null) Log.i("FxFx",s) else Log.e("FxFx",s,t); try { if(t==null) logger?.log(Log.INFO,"FxFx",s) else logger?.log(Log.ERROR,"FxFx",s,t) } catch(_:Throwable){} }
        internal fun field(obj:Any?,name:String):Any? { var c=obj?.javaClass; while(c!=null){ val type=c; try{return type.getDeclaredField(name).apply{isAccessible=true}.get(obj)}catch(_:NoSuchFieldException){c=type.superclass}catch(_:Throwable){return null} }; return null }
        internal fun call(obj:Any?,name:String):Any? { if(obj==null)return null; return runCatching { obj.javaClass.methods.first{it.name==name && it.parameterCount==0}.apply{isAccessible=true}.invoke(obj) }.getOrNull() }
        internal fun app():Application?=runCatching { Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as? Application }.getOrNull()
    }
}

// Draw in the existing biometric window's parent overlay, independent of
// Lottie's drawable size. No new window, input interception or auth changes.
private class Lens(view:ImageView):android.graphics.drawable.Drawable(), View.OnAttachStateChangeListener {
    private val ref=java.lang.ref.WeakReference(view)
    private var hostRef:java.lang.ref.WeakReference<View>?=null
    private var attached=false
    private var failed=false
    var pressed=false
    private var amount=0f
    private var previous=0L
    private var lastGood=0L
    private var sourceLogged=false
    private var stockSuppressedLogged=false
    private var waitingLogged=false
    private var shader:RuntimeShader?=null
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val pos=IntArray(2)
    private val hostPos=IntArray(2)
    private var cachedBitmap:android.graphics.Bitmap?=null
    private var cachedTransform=""
    private var scheduled=false
    private val next=Runnable { scheduled=false; refresh() }
    init { view.addOnAttachStateChangeListener(this) }
    fun install(){
        val v=ref.get()?:return
        if(!v.isAttachedToWindow)return
        val host=(v.parent as? View)?:v
        if(attached && hostRef?.get()===host){refresh();return}
        remove()
        hostRef=java.lang.ref.WeakReference(host)
        host.overlay.add(this)
        attached=true
        FxModule.log("v0.10 overlay installed: ${host.javaClass.simpleName}, icon ${v.javaClass.simpleName}")
        refresh()
    }
    private fun remove(){
        val host=hostRef?.get()
        host?.removeCallbacks(next)
        if(attached)host?.overlay?.remove(this)
        attached=false;scheduled=false;lastGood=0L;hostRef=null
    }
    override fun onViewAttachedToWindow(v:View){install()}
    override fun onViewDetachedFromWindow(v:View){remove()}
    fun disable(){failed=true;lastGood=0L;remove();ref.get()?.invalidate()}
    private fun eligible(v:View)= !failed && FxModule.enabled && v.isAttachedToWindow && v.isShown && v.alpha>0.01f && v.width>=8 && v.height>=8 && v.display?.state==Display.STATE_ON && v.context.getSystemService(PowerManager::class.java)?.isInteractive==true
    fun wallpaperChanged(){
        cachedBitmap=null;cachedTransform="";lastGood=0L;waitingLogged=false;sourceLogged=false;stockSuppressedLogged=false
        val v=ref.get()?:return
        if(!failed && v.isAttachedToWindow){install();refresh()}
        v.invalidate()
    }
    fun refresh(){
        val v=ref.get()?:return
        val h=hostRef?.get()?:return
        if(!attached)return
        setBounds(0,0,h.width,h.height)
        invalidateSelf()
        h.invalidate()
        if(!eligible(v)){lastGood=0L;v.invalidate()}else if(!scheduled){schedule(32)}
    }
    private fun schedule(delay:Long){
        val h=hostRef?.get()?:return
        if(scheduled||!attached)return
        scheduled=true
        if(delay<=0)h.postOnAnimation(next)else h.postDelayed(next,delay)
    }
    fun replaceStock(canvas:Canvas):Boolean{
        val v=ref.get()?:return false
        if(!attached && !failed)install()
        if(!eligible(v)||!canvas.isHardwareAccelerated)return false
        if(WallpaperSource.get(v.context,FxModule.revision)==null){lastGood=0L;refresh();return false}
        // Suppress stock drawing only after the independent optical layer has
        // successfully rendered a recent frame. Failure restores stock.
        if(lastGood==0L || SystemClock.uptimeMillis()-lastGood>200L){
            refresh()
            return false
        }
        if(!stockSuppressedLogged){stockSuppressedLogged=true;FxModule.log("v0.10 confirmed custom lens replacing native icon draw")}
        return true
    }
    override fun draw(canvas:Canvas){
        val v=ref.get()?:return
        val h=hostRef?.get()?:return
        if(!eligible(v)||!canvas.isHardwareAccelerated){lastGood=0L;return}
        try{
            val bitmap=WallpaperSource.get(v.context,FxModule.revision)
            if(bitmap==null || bitmap.isRecycled){
                lastGood=0L
                if(!waitingLogged){waitingLogged=true;FxModule.log("v0.10 waiting for automatic wallpaper; stock icon retained")}
                v.invalidate();schedule(250);return
            }
            val screen=v.context.getSystemService(WindowManager::class.java)?.maximumWindowMetrics?.bounds ?: return
            v.getLocationOnScreen(pos);h.getLocationOnScreen(hostPos)
            val x=pos[0]-hostPos[0]+v.width/2f
            val y=pos[1]-hostPos[1]+v.height/2f
            val available=minOf(x,y,h.width-x,h.height-y)
            val r=minOf(screen.width()*0.098f,available/1.055f)
            if(r<4f){lastGood=0L;v.invalidate();return}
            val s=shader?:RuntimeShader(FxShader.SOURCE).also{shader=it;paint.shader=it}
            val transform="${screen.width()},${screen.height()},${hostPos[0]},${hostPos[1]}"
            if(cachedBitmap!==bitmap||cachedTransform!=transform){
                s.setInputShader("wallpaper",WallpaperSource.texture(bitmap,screen.width(),screen.height(),hostPos[0],hostPos[1]))
                cachedBitmap=bitmap;cachedTransform=transform
            }
            val now=SystemClock.uptimeMillis()
            val dt=if(previous==0L)16f else (now-previous).coerceIn(1L,100L).toFloat()
            previous=now
            amount+=((if(pressed)1f else 0f)-amount)*(dt/90f).coerceAtMost(1f)
            s.setFloatUniform("center",x,y);s.setFloatUniform("radius",r)
            s.setFloatUniform("time",(now%600000L)/1000f);s.setFloatUniform("press",amount)
            s.setFloatUniform("progress",0f);s.setFloatUniform("mode",0f);s.setFloatUniform("extent",1f)
            canvas.drawRect(x-r*1.05f,y-r*1.05f,x+r*1.05f,y+r*1.05f,paint)
            val first=lastGood==0L
            lastGood=now
            if(first)v.invalidate()
            if(!sourceLogged){sourceLogged=true;FxModule.log("v0.10 optical overlay active: screen=${screen.width()}x${screen.height()}, host=${h.width}x${h.height}, icon=${v.width}x${v.height}, radius=$r, wallpaper=${bitmap.width}x${bitmap.height}")}
            schedule(0)
        }catch(t:Throwable){FxModule.log("v0.10 optical overlay failed; stock restored",t);lastGood=0L;failed=true;v.invalidate();h.post{remove()}}
    }
    override fun setAlpha(alpha:Int){paint.alpha=alpha}
    override fun setColorFilter(filter:android.graphics.ColorFilter?){paint.colorFilter=filter}
    @Suppress("DEPRECATION")
    override fun getOpacity()=PixelFormat.TRANSLUCENT
}

private object Ripple {
    private var last=0L
    private var current:Wave?=null
    fun play(context:Context,reported:PointF?){
        val now=SystemClock.uptimeMillis(); if(now-last<650 || !FxModule.enabled || !FxModule.ripple) return
        val bitmap=WallpaperSource.get(context,FxModule.revision) ?: return
        val wm=context.getSystemService(WindowManager::class.java) ?: return
        val bounds=wm.maximumWindowMetrics.bounds
        val p=reported?.takeIf{it.x>0 && it.x<bounds.width() && it.y>0 && it.y<bounds.height()} ?: sensor(context,bounds.width(),bounds.height()) ?: run{FxModule.log("No reliable UDFPS coordinates; ripple skipped");return}
        val view=Wave(context,bitmap,p,wm); val params=WindowManager.LayoutParams(-1,-1,2015,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,PixelFormat.TRANSLUCENT).apply { title="FxFxFingerprintRipple"; layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS; fitInsetsTypes=0 }
        current?.finish(); wm.addView(view,params); current=view; last=now; FxModule.log("Fingerprint ripple started at $p")
    }
    private fun sensor(ctx:Context,w:Int,h:Int):PointF? {
        val display=ctx.getSystemService(android.hardware.display.DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        if(display.rotation!=android.view.Surface.ROTATION_0)return null
        val fm=ctx.getSystemService("fingerprint") ?: return null
        val sensors=FxModule.call(fm,"getSensorPropertiesInternal") as? List<*> ?: return null
        val s=sensors.firstOrNull{FxModule.call(it,"isAnyUdfpsType")==true} ?: return null
        val loc=FxModule.call(s,"getLocation") ?: return null
        val x=(FxModule.field(loc,"sensorLocationX") as? Number)?.toFloat() ?: return null
        val y=(FxModule.field(loc,"sensorLocationY") as? Number)?.toFloat() ?: return null
        val natural=display.supportedModes.maxOfOrNull{minOf(it.physicalWidth,it.physicalHeight)} ?: return null
        if(natural<=0)return null
        val k=minOf(w,h).toFloat()/natural
        return PointF(x*k,y*k).takeIf{it.x>0 && it.x<w && it.y>0 && it.y<h}
    }
}
private class Wave(ctx:Context,private val bitmap:android.graphics.Bitmap,private val point:PointF,private val wm:WindowManager):View(ctx){
    private val shader=RuntimeShader(FxShader.SOURCE)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{shader=this@Wave.shader}
    private var start=0L
    private var ended=false
    private val pos=IntArray(2)
    private val timeout=Runnable{finish()}
    override fun onAttachedToWindow(){super.onAttachedToWindow();postDelayed(timeout,650)}
    override fun onDetachedFromWindow(){removeCallbacks(timeout);super.onDetachedFromWindow()}
    fun finish(){if(ended)return;ended=true;removeCallbacks(timeout);post{runCatching{if(isAttachedToWindow)wm.removeViewImmediate(this)}}}
    override fun onDraw(canvas:Canvas){
        if(ended || !FxModule.enabled || !FxModule.ripple || !canvas.isHardwareAccelerated){finish();return}
        try {
            val now=SystemClock.uptimeMillis(); if(start==0L)start=now
            val t=(now-start)/320f; if(t>=1f){finish();return}
            getLocationOnScreen(pos); val b=wm.maximumWindowMetrics.bounds
            val x=point.x-pos[0];val y=point.y-pos[1]
            shader.setInputShader("wallpaper",WallpaperSource.texture(bitmap,b.width(),b.height(),pos[0],pos[1]))
            shader.setFloatUniform("center",x,y);shader.setFloatUniform("radius",width*0.095f);shader.setFloatUniform("time",0f);shader.setFloatUniform("press",0f);shader.setFloatUniform("progress",t);shader.setFloatUniform("mode",1f);shader.setFloatUniform("extent",hypot(maxOf(x,width-x),maxOf(y,height-y)))
            canvas.drawRect(0f,0f,width.toFloat(),height.toFloat(),paint);postInvalidateOnAnimation()
        }catch(t:Throwable){FxModule.log("Ripple draw failed",t);finish()}
    }
}
