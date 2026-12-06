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
        val layout=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(32,48,32,32)}
        layout.addView(TextView(this).apply{text="FxFx — Fingerprint alpha";textSize=25f})
        status=TextView(this);layout.addView(status)
        master=Switch(this).apply{text="Liquid-glass fingerprint";isEnabled=false};layout.addView(master)
        ripple=Switch(this).apply{text="Fingerprint success shockwave";isEnabled=false};layout.addView(ripple)
        layout.addView(Button(this).apply{text="Select exact lock-screen wallpaper";setOnClickListener{startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{type="image/*";addCategory(Intent.CATEGORY_OPENABLE)},101)}})
        layout.addView(Button(this).apply{text="Clear selected wallpaper";setOnClickListener{File(filesDir,"wallpaper.jpg").delete();changed();sync()}})
        layout.addView(TextView(this).apply{text="Enable FxFx in an API 102-compatible LSPosed framework; select System UI and Samsung Biometrics. Choose the exact lock-screen image first, then enable and reboot. If visuals fail, disable the module. Native authentication is untouched. Experimental; AOD, live wallpaper and lock-screen cropping are not supported.";textSize=16f})
        setContentView(layout)
        master.setOnCheckedChangeListener{_,v->if(!binding)write("enabled",v)}
        ripple.setOnCheckedChangeListener{_,v->if(!binding)write("ripple",v)}
        sync();XposedServiceHelper.registerListener(listener)
    }
    private fun sync(){binding=true;val p=runCatching{service?.getRemotePreferences("fxfx")}.getOrNull();master.isEnabled=p!=null;ripple.isEnabled=p!=null;master.isChecked=p?.getBoolean("enabled",false)?:false;ripple.isChecked=p?.getBoolean("ripple",true)?:true;status.text=(if(p!=null)"Framework connected" else "Framework not connected")+"\nWallpaper: "+(if(File(filesDir,"wallpaper.jpg").exists())"Selected" else "Not selected");binding=false}
    private fun write(key:String,value:Boolean){runCatching{service?.getRemotePreferences("fxfx")?.edit()?.putBoolean(key,value)?.apply()}.onFailure{status.text="Settings write failed: ${it.message}"}}
    private fun changed(){runCatching{service?.getRemotePreferences("fxfx")?.edit()?.putLong("wallpaper_revision",System.currentTimeMillis())?.apply()}}
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){super.onActivityResult(requestCode,resultCode,data);if(requestCode!=101 || resultCode!=RESULT_OK)return;val uri=data?.data?:return
        status.text="Preparing wallpaper…";Thread{val result=runCatching{
            val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true};contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,opts)};require(opts.outWidth>0 && opts.outHeight>0);var sample=1;while(maxOf(opts.outWidth,opts.outHeight)/sample>4096)sample*=2
            val b=contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=sample})}?:error("Cannot decode image")
            val tmp=File(filesDir,"wallpaper.tmp");tmp.outputStream().use{check(b.compress(Bitmap.CompressFormat.JPEG,97,it))};b.recycle();check(tmp.renameTo(File(filesDir,"wallpaper.jpg")))
        };runOnUiThread{if(result.isSuccess){changed();sync()}else status.text="Wallpaper import failed: ${result.exceptionOrNull()?.message}"}}.start()
    }
}
