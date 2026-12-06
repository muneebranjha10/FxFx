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
                // A fixed physical aperture. Animate the optical field, not
                // the position of the sensor or a painted ring.
                float R = radius*(1.0-0.045*press);
                float u = r / max(R,1.0);
                if (u >= 1.0) return half4(0.0);
                float mask = 1.0-smoothstep(0.980,1.0,u);

                // Spiral refraction: outward-travelling radial wave crests
                // rotate the sampling direction within the curved droplet.
                // All curves come from displaced wallpaper pixels.
                float phase = u*18.0-time*4.8;
                float field = sin(phase+2.0*a)+0.32*sin(u*29.0-time*6.0-a*3.0);
                float inner = smoothstep(0.015,0.18,u)*(1.0-smoothstep(0.76,0.99,u));
                float spin = (1.18*(1.0-u)+0.36*field*inner
                             +0.26*sin(time*1.65+u*5.0)*inner);
                float cs = cos(spin);
                float sn = sin(spin);
                float2 rotated = float2(n.x*cs-n.y*sn,n.x*sn+n.y*cs);
                float bevel = smoothstep(0.42,0.99,u);
                float lens = 0.88*u - 0.37*bevel*bevel*bevel;
                float wave = 0.125*field*inner;
                float sampleRadius = max(0.0,lens+wave);
                float2 samplePoint = center + rotated*R*sampleRadius;
                float2 dispersion = n*R*(0.002+0.072*bevel*bevel);
                float3 glass = float3(
                    wallpaper.eval(samplePoint+dispersion).r,
                    wallpaper.eval(samplePoint).g,
                    wallpaper.eval(samplePoint-dispersion).b);

                // Glass bevel: layered narrow glints, not a wide coloured ring.
                float rim = smoothstep(0.940,0.981,u)*(1.0-smoothstep(0.986,1.0,u));
                float outer = smoothstep(0.977,0.992,u)*(1.0-smoothstep(0.994,1.0,u));
                float sky = 0.20+0.80*max(0.0,dot(n,normalize(float2(-0.15,-1.0))));
                float amber = max(0.0,dot(n,normalize(float2(0.8,0.45))));
                float shifting = 0.90+0.10*sin(a*3.0-time*1.7);
                glass += rim*shifting*(float3(0.11,0.34,0.67)*sky
                                  +float3(0.55,0.28,0.04)*amber)*0.46;
                glass += outer*float3(0.12,0.30,0.34)*0.45;
                glass *= 1.0-0.075*bevel*(1.0-sky);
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
