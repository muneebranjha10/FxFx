package io.fxfx

import android.app.Activity
import android.os.Bundle
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import android.content.Context

// Non-secure, synthetic reference texture. Uses exactly the same AGSL as the
// fingerprint view; separates shader issues from Samsung wallpaper integration.
class OpticalPreviewActivity:Activity(){
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        setContentView(Preview(this))
    }
    private class Preview(context:Context):View(context){
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        private val text=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.WHITE;textSize=14f*resources.displayMetrics.scaledDensity}
        private val effect=RuntimeShader(FxShader.SOURCE)
        private var texture:Bitmap?=null
        private val start=SystemClock.uptimeMillis()
        private var waveStart=0L
        override fun onTouchEvent(event:android.view.MotionEvent):Boolean {
            if(event.actionMasked==android.view.MotionEvent.ACTION_UP){waveStart=SystemClock.uptimeMillis();invalidate();performClick()}
            return true
        }
        override fun performClick():Boolean{super.performClick();return true}
        override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){
            if(w<=0||h<=0)return
            val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            val c=Canvas(b)
            c.drawColor(Color.rgb(25,49,60))
            val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{strokeWidth=2f*resources.displayMetrics.density}
            val step=(22*resources.displayMetrics.density).toInt().coerceAtLeast(1)
            for(i in 0..w step step){p.color=if((i/step)%4==0)Color.rgb(160,218,162)else Color.rgb(82,137,156);c.drawLine(i.toFloat(),0f,i.toFloat(),h.toFloat(),p)}
            for(i in 0..h step step){p.color=if((i/step)%4==0)Color.rgb(239,197,105)else Color.rgb(82,137,156);c.drawLine(0f,i.toFloat(),w.toFloat(),i.toFloat(),p)}
            texture=b
            effect.setInputShader("wallpaper",BitmapShader(b,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP).apply{filterMode=BitmapShader.FILTER_MODE_LINEAR})
        }
        override fun onDraw(canvas:Canvas){
            val b=texture?:return
            canvas.drawBitmap(b,0f,0f,null)
            val r=width*0.098f;val x=width/2f;val y=height*0.49f
            effect.setFloatUniform("center",x,y);effect.setFloatUniform("radius",r)
            effect.setFloatUniform("time",((SystemClock.uptimeMillis()-start)%600000L)/1000f)
            effect.setFloatUniform("press",0f);effect.setFloatUniform("progress",0f);effect.setFloatUniform("mode",0f);effect.setFloatUniform("extent",1f)
            paint.shader=effect
            if(canvas.isHardwareAccelerated)canvas.drawRect(x-r*1.05f,y-r*1.05f,x+r*1.05f,y+r*1.05f,paint)
            canvas.drawText("FxFx • optical motion test",16f,text.textSize*2f,text)
            val elapsed=SystemClock.uptimeMillis()-waveStart
            if(waveStart!=0L && elapsed<480L && canvas.isHardwareAccelerated){
                effect.setFloatUniform("progress",elapsed/480f)
                effect.setFloatUniform("mode",1f)
                effect.setFloatUniform("extent",kotlin.math.hypot(maxOf(x,width-x),maxOf(y,height-y)))
                canvas.drawRect(0f,0f,width.toFloat(),height.toFloat(),paint)
            }
            canvas.drawText("Tap to test the rainbow unlock wave.",16f,text.textSize*4f,text)
            postInvalidateOnAnimation()
        }
    }
}
