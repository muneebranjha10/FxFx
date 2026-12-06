package io.fxfx

// Refraction/chromatic sampling concept adapted from GlassLayer 1.4.0
// (Mahmud0808/GlassLayer, GPL-3.0). New radial profile and animation for FxFx.
internal object FxShader {
    const val SOURCE = """
        uniform shader wallpaper;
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
            if (mode < 0.5) {
                // Refitted against close-ups at 1.2--3.3 s: nearly round
                // exterior, moving thick blue glass shoulder, curved moss
                // texture inside, a fine bright and chromatic outer glint.
                float R = radius*(1.0-0.045*press);
                float2 local = q/max(R,1.0);
                float dist = length(local);
                float theta = atan(local.y,local.x+0.00001);
                float2 normal = local/max(dist,0.0001);
                float2 tangent = float2(-normal.y,normal.x);
                float phase = time*2.35;

                // Animate the glass boundary and its optical normal. The
                // outline stays round to within ~1.6% of the sensor radius.
                float boundary = 1.0+0.010*sin(theta*2.0-phase)
                                     +0.006*cos(theta*3.0+phase*0.77);
                float u = dist/boundary;
                if(u>=1.0)return half4(0.0);
                float aa = max(0.006,0.85/max(R,1.0));
                float mask = 1.0-smoothstep(1.0-aa,1.0,u);

                // A moving inner shoulder: changes the thickness of the
                // curved glass band around the circumference, so real
                // refracted detail moves along and inward from the border.
                float edgeWidth = 0.31+0.065*sin(theta*2.0-phase*0.83)
                                      +0.022*cos(theta*3.0+phase);
                float band = clamp((u-1.0+edgeWidth)/edgeWidth,0.0,1.0);
                float edgeBend = band*band*band;
                float bevel = smoothstep(0.50,0.98,u);
                float roll = sin(theta*2.0-phase*0.95+u*5.3);
                float2 opticalNormal = normal+tangent*(0.13*roll*bevel);

                // Differential rotation and an inward-travelling curved
                // refraction front. Rotate sample coordinates, not RGB.
                // All moving texture originates from the current wallpaper.
                float core = 1.0-smoothstep(0.48,0.99,u);
                float compression = 0.45*exp(-5.0*u*u);
                float twist = core*(0.87*(1.0-u)+0.60*sin(phase-u*4.9));
                float front = theta*2.0+u*11.0+phase*1.35;
                float curl = smoothstep(0.015,0.18,u)*(1.0-smoothstep(0.78,1.0,u));
                float turn = twist+0.25*curl*sin(front);
                float cs = cos(turn), sn = sin(turn);
                float2 rotated = float2(local.x*cs-local.y*sn,local.x*sn+local.y*cs);
                float2 flowing = rotated*(1.0-compression+0.17*curl*sin(front));
                flowing += tangent*(0.11*curl*cos(front)+0.065*bevel*roll);
                // Cubic GlassLayer-style edge refraction. Pull the source
                // into a thick curved shoulder, and move its sampling direction.
                float2 samplePoint = center+R*(flowing-opticalNormal*(edgeBend*0.29));
                float dispersion = R*(0.001+0.055*edgeBend)
                                 *(0.87+0.13*cos(theta*2.0-phase));
                float2 split = opticalNormal*dispersion;
                float3 glass = float3(wallpaper.eval(samplePoint+split).r,
                                      wallpaper.eval(samplePoint).g,
                                      wallpaper.eval(samplePoint-split).b);

                // Wide transparent curved shoulder, dark inner band and
                // traveling light concentrated where the surface bends.
                float inner = 0.84+0.026*sin(theta*2.0-phase*0.83);
                float shoulder = smoothstep(inner-0.085,inner,u)
                               *(1.0-smoothstep(0.935,0.985,u));
                float blue = smoothstep(inner+0.012,0.952,u)
                           *(1.0-smoothstep(0.972,0.993,u));
                float edge = smoothstep(0.965,0.985,u)
                           *(1.0-smoothstep(0.991,1.0,u));
                float light = 0.48+0.52*max(0.0,dot(normal,normalize(float2(-0.15,-1.0))));
                float arc = pow(clamp(0.5+0.5*cos(theta-phase*0.76),0.0,1.0),5.0);
                float arc2 = pow(clamp(0.5+0.5*cos(theta+phase*0.49+2.6),0.0,1.0),7.0);
                float shine = clamp(0.20+0.75*arc+0.45*arc2,0.0,1.0);
                glass *= 1.0-shoulder*(0.28+0.09*roll);
                glass = mix(glass,float3(0.04,0.24,0.46),blue*(0.26+0.23*light));
                // Curved optical lighting, deliberately subtle in the clear
                // interior. No drawn lightning bolts or fingerprint glyphs.
                float crest = 0.5+0.5*cos(front+0.7);
                float caustic = crest*crest*crest*curl*0.09;
                glass *= 1.0+caustic;
                glass += blue*shine*float3(0.045,0.12,0.19);
                float hue = theta*2.0-phase*0.82;
                float3 rainbow = 0.5+0.5*cos(hue+float3(0.0,4.1887902,2.0943951));
                float3 glint = mix(float3(0.87,0.79,0.56),rainbow,0.67*shine);
                glass = mix(glass,glint,edge*(0.29+0.46*shine));
                glass += edge*shine*float3(0.17,0.17,0.15);
                return half4(half3(clamp(glass,0.0,1.0)*mask),half(mask));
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
