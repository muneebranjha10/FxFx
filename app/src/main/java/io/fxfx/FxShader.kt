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
                // Approximate the reference's irregular, almost circular droplet.
                // Displace a shallow optical surface, not a painted outline.
                float2 drift = radius*0.012*float2(sin(time*1.55),cos(time*1.32));
                float2 local = (q-drift)/max(radius*(1.0-0.045*press),1.0);
                local.y *= 1.018;
                float theta = atan(local.y,local.x+0.00001);
                float boundary = 1.0 + 0.014*cos(theta*3.0+time*1.4)
                                     + 0.008*sin(theta*5.0-time*1.1);
                float u = length(local)/boundary;
                if (u >= 1.0) return half4(0.0);
                float mask = 1.0-smoothstep(0.984,1.0,u);
                float2 normal = local/max(length(local),0.0001);
                float2 tangent = float2(-normal.y,normal.x);
                float R = radius*(1.0-0.045*press);
                float bevel = smoothstep(0.40,0.995,u);
                float interior = smoothstep(0.0,0.22,u)*(1.0-smoothstep(0.83,1.0,u));

                // Internal curved caustics follow a gently turning liquid
                // normal. Two travelling waves bend existing wallpaper detail.
                float phase = u*15.0-time*3.8+1.6*theta;
                float wave = sin(phase)+0.30*sin(u*24.0-time*5.1-2.0*theta);
                float twist = 0.52*(1.0-u)+0.22*sin(time*1.5+u*5.4)*interior;
                float2 direction = normal*cos(twist)+tangent*sin(twist);
                float magnification = u*(0.89-0.09*u);
                float radial = max(0.0,magnification-0.30*bevel*bevel*bevel
                                  +0.105*wave*interior);
                float2 samplePoint = center+drift+R*direction*radial;
                samplePoint += tangent*R*0.07*cos(phase)*interior;
                float2 dispersion = normal*R*(0.0015+0.065*bevel*bevel);
                float3 glass = float3(wallpaper.eval(samplePoint+dispersion).r,
                                      wallpaper.eval(samplePoint).g,
                                      wallpaper.eval(samplePoint-dispersion).b);

                // Curved optical rim: inner dark bevel, thin directional
                // blue reflection and amber underside; no filled colour.
                float innerRim = smoothstep(0.860,0.948,u)*(1.0-smoothstep(0.950,0.983,u));
                float rim = smoothstep(0.937,0.978,u)*(1.0-smoothstep(0.987,1.0,u));
                float sky = 0.35+0.65*max(0.0,dot(normal,normalize(float2(-0.2,-1.0))));
                float warm = max(0.0,dot(normal,normalize(float2(0.18,1.0))));
                float glint = 0.88+0.12*sin(theta*3.0-time*1.5);
                glass *= 1.0-innerRim*0.16*(1.0-0.6*sky);
                glass += rim*glint*(float3(0.12,0.40,0.72)*sky
                                 +float3(0.62,0.36,0.055)*warm)*0.45;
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
