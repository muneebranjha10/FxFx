package io.fxfx

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.io.File

class SettingsActivity:Activity(){
    private var service:XposedService?=null
    private lateinit var status:TextView
    private lateinit var master:Switch
    private lateinit var ripple:Switch
    private var binding=false
    private val listener=object:XposedServiceHelper.OnServiceListener {
        override fun onServiceBind(s:XposedService){runOnUiThread{service=s;sync()}}
        override fun onServiceDied(s:XposedService){runOnUiThread{if(service===s)service=null;sync()}}
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        File(filesDir,"wallpaper.jpg").delete(); File(filesDir,"wallpaper.tmp").delete()
        val layout=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(32,48,32,32)}
        layout.addView(TextView(this).apply{text="FxFx — Fingerprint v0.14";textSize=25f})
        status=TextView(this);layout.addView(status)
        master=Switch(this).apply{text="Liquid-glass fingerprint";isEnabled=false};layout.addView(master)
        ripple=Switch(this).apply{text="Fingerprint success shockwave";isEnabled=false};layout.addView(ripple)
        layout.addView(TextView(this).apply{text="Enable FxFx in an API 102-compatible LSPosed framework; select System UI and Samsung Biometrics. Wallpaper is detected automatically. Enable and reboot. If visuals fail, disable the module. Native authentication is untouched. Experimental: static lock-screen wallpaper, screen-aligned image sampling; exact Samsung crop not guaranteed. Experimental Samsung layered wallpaper preview fallback: uses the wallpaper service thumbnail if accessible, not live frames. Alignment and resolution may differ. Other live wallpapers and AOD are not supported. Native icon is retained when a wallpaper cannot be sampled.";textSize=16f})
        layout.addView(Button(this).apply{text="Test optical motion (grid preview)";setOnClickListener{startActivity(Intent(this@SettingsActivity,OpticalPreviewActivity::class.java))}})
        setContentView(layout)
        master.setOnCheckedChangeListener{_,v->if(!binding)write("enabled",v)}
        ripple.setOnCheckedChangeListener{_,v->if(!binding)write("ripple",v)}
        sync();XposedServiceHelper.registerListener(listener)
    }
    private fun sync(){binding=true;val p=runCatching{service?.getRemotePreferences("fxfx")}.getOrNull();master.isEnabled=p!=null;ripple.isEnabled=p!=null;master.isChecked=p?.getBoolean("enabled",false)?:false;ripple.isChecked=p?.getBoolean("ripple",true)?:true;status.text=(if(p!=null)"Framework connected" else "Framework not connected")+"\nWallpaper: Automatic (current lock screen)";binding=false}
    private fun write(key:String,value:Boolean){runCatching{service?.getRemotePreferences("fxfx")?.edit()?.putBoolean(key,value)?.apply()}.onFailure{status.text="Settings write failed: ${it.message}"}}
}
