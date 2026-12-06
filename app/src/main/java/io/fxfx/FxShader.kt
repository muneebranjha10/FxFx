package io.fxfx

// Refraction/chromatic sampling concept adapted from GlassLayer 1.4.0
// (Mahmud0808/GlassLayer, GPL-3.0). New radial profile and animation for FxFx.
internal object FxShader {
    // 9 samples, each 9x9 vectors, 0.3s apart; no wallpaper pixels.
    // Quantized signed normalized offsets in RG (range +/-0.4 radius).
    private const val MOTION = "gICAgICAgICAgH+AgICAgICAgICAgICBfoh6jnuFf4GAgICAgICBgH6UeLFrtmadcoR+gICAgICDgY6YjLh7vWynboZ7f3+AgICIfKKJunu3foyMeX18en+AgH+GfKZ4t4iyjpeAg3N9fH9/gICBf5J2on6hgo96gHZ+f4CAgICAgIB+gXuAen57f36AgICAgICAgICAgH+Af39/gICAgICAgICAgICAgICAgH+AgICAgICAgICAgICBf4d8j32Gf4GAgICAgICBgISKh6l9tnake4d+gICAgICFf5uFpKWWvoWxfo59gH+AgICNebF0wYuupZWshIp9fX+AgH+He6psvHmmjJORf4R9fn9/gICBf45ymnSSg4CGeYB+f4CAgICAgIB+gXuAen57f36AgICAgICAgICAgH+Af39/gICAgICAgICAgICAgICAgH+AgICAgICAgICAgICBgYaAjn6Gf4GAgICAgICBgIyCmZiRr4WogIx+gICAgICGf6d4uZGor5Cyg5Z9gX+AgICOebJqwXyrooysf5V8gH+AgH+GfKBmqW2TiXiacpB7f39/gICBf4Zwh2t5e26JcoZ+f4CAgICAgIB+gXt/en57f36AgICAgICAgICAgH+Af39/gICAgICAgICAgICAgICAgH+AgICAgICAgICAgICBgoSFjICHf4GAgICAgICBgJF9ooqdoo6mgpB+gICAgICGf6d0toCmnoutfpx9gn+AgICLe6Vqqm+DkHSib5t5g3+AgH+EfY9oiGNrd1uSZJR6gH9/gICBf35xdGNlbmGDbod+f4CAgICAgIB+gXt/en57f36AgICAgICAgICAgH+Af39/gICAgICAgICAgICAgICAgH+AgICAgICAgICAgICBg4KGh4GFf4GAgICAgICBgJB9nYGZlYuigJJ+gICAgICFgJt5oHqQkXmkcp97g3+AgICIf490hWqTim2SXZp1hX+AgH+DfoBtcVpUY06BXI95gX9/gICBf3tzbF5fX2J4cIR+f4CAgICAgIB+gXt/en57f36AgICAgICAgICAgH+Af39/gICAgICAgICAgICAgICAgH+AgICAgICAgICAgICBg4KEhIGEf4GAgICAgICBgIqCjYCFinyZepJ+gICAgICEgomFf31vh2CbZJ56g3+AgICEg3+AaGxeb3WBVJN0hn+AgH+CgHp1ZldZUFJoX4R6gH9/gICBf353dV5tVW1ndn1+f4CAgICAgIB+gXt/eX57f36AgICAgICAgICAgH+Af39/gICAgICAgICAgICAgICAgH+AgICAgICAgICAgICBgYJ/gn+Df4GAgICAgICBgIOJeodviGqQco5+gICAgICDhH6Ra4hVgk2QWpd6g3+AgICDhnyKY3RRak92VYt1hX+AgH+DgIJ/d15kW1pjaHl7gH9/gICBf4Z8iGSCU3xcfHZ+f4CAgICAgIB+gXuAeX57f36AgICAgICAgICAgH+Af39/gICAgICAgICAgICAgICAgH+AgICAgICAgICAgICBgIR6g3yCf4GAgICAgICBgH+RcZNgiVyHboh+gICAgICChH+ca5VShEyEXYp6gn+AgICEhoqTfYJmaVdrY315gn+AgH+EgZWImW+KU3tSdW59f39/gICBf5CAnHGYWIhYgHB+f4CAgICAgIB+gXuAen57f36AgICAgICAgICAgH+Af39/gICAgICAgICAgICAgICAgH+AgICAgICAgICAgICBfoV3hHuCf4GAgICAgICBgICVdZ1hkFyDboJ+gICAgICDhIqhgaFmilt7Zn17gX+AgICIhaCZopGJdm5ocnB8fn+AgH+GgKiOtoOiZ4ZZfGd9fX9/gICBf5aCpnydZolef29+f4CAgICAgIB+gXuAen57f36AgICAgICAgICAgH+Af39/gICAgICA"
    private val flowBitmap by lazy {
        val raw=android.util.Base64.decode(MOTION,android.util.Base64.DEFAULT)
        require(raw.size==9*9*9*2)
        val pixels=IntArray(9*9*9){i->
            android.graphics.Color.rgb(raw[i*2].toInt() and 255,raw[i*2+1].toInt() and 255,0)
        }
        android.graphics.Bitmap.createBitmap(pixels,9,81,android.graphics.Bitmap.Config.ARGB_8888)
    }
    fun create():android.graphics.RuntimeShader {
        val shader=android.graphics.RuntimeShader(SOURCE)
        val buffer=android.graphics.BitmapShader(flowBitmap,android.graphics.Shader.TileMode.CLAMP,android.graphics.Shader.TileMode.CLAMP)
        buffer.filterMode=android.graphics.BitmapShader.FILTER_MODE_LINEAR
        shader.setInputBuffer("flowMap",buffer)
        return shader
    }
    const val SOURCE = """
        uniform shader wallpaper;
        uniform shader flowMap;
        uniform float2 center;
        uniform float radius;
        uniform float time;
        uniform float press;
        uniform float progress;
        uniform float mode;
        uniform float extent;
        half4 main(float2 p) {
            float2 q = p - center;
            float r = length(q);
            float2 n = q / max(r, 0.001);
            float a = atan(q.y, q.x + 0.00001);
            if(mode<0.5) {
                // Reference video 1.2--3.6s, registered to 6.5s wallpaper.
                // Play measured 0.3s keyframes at original sampling rate.
                // Reverse at clip ends for a continuous approximate loop.
                float R=radius*(1.0-0.045*press);
                float2 local=q/max(R,1.0);
                float u=length(local);
                if(u>=1.095)return half4(0.0);
                float mask=1.0-smoothstep(0.991,1.015,u);
                float2 normal=local/max(u,0.0001);
                float theta=atan(local.y,local.x+0.00001);
                // Separate soft luminous halo: not wallpaper replacement.
                // Two counter-travelling broad glints and a faint warm base.
                // Frequencies are chosen estimates, independent of flow atlas.
                float glowPhase=time*2.35;
                float sweep=pow(clamp(0.5+0.5*cos(theta-glowPhase),0.0,1.0),5.0);
                float sweep2=pow(clamp(0.5+0.5*cos(theta+glowPhase*0.72+2.6),0.0,1.0),6.0);
                float shine=clamp(0.18+0.82*sweep+0.60*sweep2,0.0,1.0);
                float hueGlow=theta*2.0-glowPhase*0.7;
                float3 spectrum=0.5+0.5*cos(hueGlow+float3(0.0,4.1887902,2.0943951));
                float3 haloColor=mix(float3(1.0,0.68,0.25),spectrum,0.48*shine);
                haloColor=mix(haloColor,float3(1.0,0.95,0.82),0.28*sweep);
                float gd=(u-1.012)/0.032;
                float gd2=(u-1.035)/0.050;
                float haloAlpha=(0.16+0.30*shine)*exp(-gd*gd)
                              + (0.035+0.09*shine)*exp(-gd2*gd2);
                haloAlpha*=1.0-smoothstep(1.063,1.095,u);
                haloAlpha=clamp(haloAlpha,0.0,0.60);
                // Outside the lens, composite light over the actual screen,
                // never sample the cached wallpaper into the halo.
                if(u>=1.015)return half4(half3(haloColor*haloAlpha),half(haloAlpha));
                float f=8.0-abs(mod(time/0.3,16.0)-8.0);
                float frame0=floor(f);
                float frame1=min(8.0,frame0+1.0);
                float2 grid=clamp(local*4.0+4.5,0.5,8.5);
                float2 motion0=float2(flowMap.eval(grid+float2(0.0,frame0*9.0)).rg);
                float2 motion1=float2(flowMap.eval(grid+float2(0.0,frame1*9.0)).rg);
                float2 displacement=(mix(motion0,motion1,f-frame0)-0.5)*0.8;
                // The low-confidence outer and lower sections of the
                // measured flow taper into a smooth optical shoulder.
                float phase=time*1.30899694;
                float shoulder=smoothstep(0.74,0.98,u);
                float2 tangent=float2(-normal.y,normal.x);
                float2 opticalNormal=normal+tangent*0.055*shoulder*sin(theta*2.0-phase);
                float2 samplePoint=center+R*(local+displacement+
                        opticalNormal*(0.078*shoulder-0.028*shoulder*shoulder));
                float split=R*(0.0008+0.030*shoulder*shoulder);
                // Mild 5-tap softness, scaled with radius. Camera blur
                // cannot be separated from original glass blur in the clip.
                float softness=max(0.45,R*0.0085)*(0.8+0.2*shoulder);
                float3 glass=float3(wallpaper.eval(samplePoint+opticalNormal*split).r,
                                    wallpaper.eval(samplePoint).g,
                                    wallpaper.eval(samplePoint-opticalNormal*split).b);
                float3 soft=(float3(wallpaper.eval(samplePoint+float2(softness,0.0)).rgb)
                            +float3(wallpaper.eval(samplePoint-float2(softness,0.0)).rgb)
                            +float3(wallpaper.eval(samplePoint+float2(0.0,softness)).rgb)
                            +float3(wallpaper.eval(samplePoint-float2(0.0,softness)).rgb))*0.25;
                glass=mix(glass,soft,0.24*(1.0-0.8*shoulder));
                // Keep the circular aperture, but let the optical inner
                // bevel and its narrow light caustics move independently.
                float inner=0.895+0.014*sin(theta*2.0-phase);
                float dark=smoothstep(inner-0.048,inner,u)*(1.0-smoothstep(0.95,0.98,u));
                float blue=smoothstep(0.902,0.950,u)*(1.0-smoothstep(0.975,0.993,u));
                float rim=smoothstep(0.963,0.983,u)*(1.0-smoothstep(0.997,1.013,u));
                float arc=0.5+0.5*cos(theta*2.0-phase);
                float gleam=pow(clamp(arc,0.0,1.0),5.0);
                float upper=0.55+0.45*max(0.0,-normal.y);
                glass*=1.0-dark*0.19;
                glass=mix(glass,float3(0.035,0.25,0.48),blue*(0.35+0.24*upper));
                float hue=theta*2.0-phase;
                float3 rainbow=0.5+0.5*cos(hue+float3(0.0,4.1887902,2.0943951));
                float3 light=mix(float3(0.97,0.77,0.36),rainbow,0.60*gleam);
                glass=mix(glass,light,rim*(0.40+0.30*gleam));
                glass+=rim*gleam*float3(0.12,0.13,0.15);
                // Moving, softened blue-white caustic inside the rim.
                float cd=(u-(0.970+0.006*sin(theta*2.0-glowPhase)))/0.018;
                float innerLight=exp(-cd*cd)*(0.12+0.34*shine);
                glass=mix(glass,mix(float3(0.20,0.64,1.0),float3(1.0,0.96,0.84),sweep),innerLight);
                // Composite the lens over its halo, in premultiplied form.
                float alpha=mask+haloAlpha*(1.0-mask);
                float3 rgb=clamp(glass,0.0,1.0)*mask+haloColor*haloAlpha*(1.0-mask);
                return half4(half3(rgb),half(alpha));
            }
            // Reference wave: broad curved wallpaper refraction and rainbow
            // shoulders travel out from the sensor, then fade at the edges.
            float t = clamp(progress,0.0,1.0);
            float wave = radius + extent*(0.07*t+0.93*(1.0-pow(1.0-t,1.55)));
            float band = max(radius*0.9,extent*0.145);
            float x = (r-wave)/band;
            float crest = exp(-x*x*2.0);
            float k = x+0.72;
            float tail = exp(-k*k*2.4);
            float fade = 1.0-smoothstep(0.64,1.0,t);
            float onset = smoothstep(0.0,0.075,t);
            float shift = (sin(x*2.65)*crest+0.44*tail)*radius*1.65*fade;
            float dispersion = crest*radius*0.58*fade;
            float2 s = p+n*shift;
            float3 bent = float3(wallpaper.eval(s+n*dispersion).r,
                                 wallpaper.eval(s).g,
                                 wallpaper.eval(s-n*dispersion).b);
            float coverage = clamp(crest+tail*0.54,0.0,1.0)*fade*onset;
            return half4(half3(clamp(bent,0.0,1.0)*coverage),half(coverage));
        }
    """
}
