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
                // A fixed sensor centre and a moving optical normal, rather than
                // a moving painted ring. The lens interior must actually replace
                // the corresponding wallpaper pixels with displaced samples.
                float ripple = sin(a*3.0+time*1.65)*0.004
                             + sin(a*5.0-time*1.25)*0.003;
                float R = radius*(1.0+ripple)*(1.0-0.045*press);
                float u = r / max(R,1.0);
                if (u >= 1.01) return half4(0.0);
                float mask = 1.0-smoothstep(0.975,1.0,u);

                // Convex magnification throughout the lens and a steep bevel.
                // Keep the displacement continuous at the centre.
                float bevel = smoothstep(0.34,0.98,u);
                float bulge = 0.24*u*(1.0-0.32*u);
                float edgeBend = 0.29*bevel*bevel*bevel;
                float localWave = 0.025*sin(u*8.0-time*2.15+a*2.0)*u;
                float2 tangent = float2(-n.y,n.x);
                float shear = 0.045*sin(a*2.0+u*5.0-time*1.9)
                            * sin(clamp(u,0.0,1.0)*3.14159265);
                float2 samplePoint = p - n*R*(bulge+edgeBend+localWave)
                                      + tangent*R*shear;
                float dispersion = R*(0.003+0.070*bevel*bevel);
                float3 glass = float3(
                    wallpaper.eval(samplePoint+n*dispersion).r,
                    wallpaper.eval(samplePoint).g,
                    wallpaper.eval(samplePoint-n*dispersion).b);

                // Narrow blue/cyan and amber specular highlights, not an
                // opaque coloured stroke. Screen y grows downward.
                float rim = smoothstep(0.935,0.983,u)
                          *(1.0-smoothstep(0.986,1.0,u));
                float light = clamp(dot(n,normalize(float2(-0.45,-1.0))),0.0,1.0);
                float warm = clamp(dot(n,normalize(float2(0.7,1.0))),0.0,1.0);
                float shimmer = 0.78+0.22*sin(a*4.0-time*1.5);
                float3 coolSpec = float3(0.30,0.66,1.0)*light;
                float3 warmSpec = float3(1.0,0.74,0.30)*warm;
                glass += (coolSpec+warmSpec)*rim*0.42*shimmer;
                glass *= 1.0-0.045*bevel*(1.0-light);
                // Full alpha is essential here: optical transparency is the
                // sampled wallpaper, not a nearly transparent overlay.
                return half4(half3(clamp(glass,0.0,1.0)*mask),half(mask));
            }
            float t = clamp(progress,0.0,1.0);
            float wave = radius + extent*(1.0-pow(1.0-t,1.65));
            float band = max(radius*0.7,extent*0.12);
            float x = (r-wave)/band;
            float envelope = exp(-x*x*2.2);
            float tail = exp(-pow((r-wave+band*0.9)/band,2.0)*2.6)*0.45;
            float fade = 1.0-smoothstep(0.45,1.0,t);
            float displacement = (sin(x*2.8)*envelope+tail)*radius*1.30*fade;
            float chroma = envelope*radius*0.37*fade;
            float2 s = p+n*displacement;
            float3 bent = float3(wallpaper.eval(s+n*chroma).r,wallpaper.eval(s).g,wallpaper.eval(s-n*chroma).b);
            float coverage = clamp((envelope+tail)*fade,0.0,1.0)*smoothstep(0.0,0.07,t);
            return half4(half3(clamp(bent,0.0,1.0)*coverage),half(coverage));
        }
    """
}
