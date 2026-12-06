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
                // Reference: a nearly circular clear droplet with a moving
                // optical field. No flat fill, artificial fingerprint lines,
                // or thick stroke. Every interior pixel samples the wallpaper.
                float R = radius*(1.0-0.045*press);
                float2 drift = R*0.009*float2(sin(time*1.35),cos(time*1.13));
                float2 local = (q-drift)/max(R,1.0);
                float u = length(local);
                if (u >= 1.0) return half4(0.0);
                float mask = 1.0-smoothstep(0.988,1.0,u);
                float2 normal = local/max(u,0.0001);
                float2 tangent = float2(-normal.y,normal.x);
                float theta = atan(local.y,local.x+0.00001);
                // Smooth rotational flow: twist is strongest in the inner
                // half and dies out at the glass edge. A slow moving centre
                // changes the curvature without rotating the circular rim.
                float2 flowCenter = 0.07*float2(cos(time*1.3),sin(time*1.3));
                float2 v = local-flowCenter;
                float z = length(v);
                float inside = 1.0-smoothstep(0.60,0.99,u);
                float twist = (1.10+0.26*sin(time*1.7))*exp(-2.8*z*z)*inside;
                float cs = cos(twist), sn = sin(twist);
                float2 turned = float2(v.x*cs-v.y*sn,v.x*sn+v.y*cs)+flowCenter;
                // Coherent travelling crests warp texture into curved lines.
                // Taper at centre and edge to avoid discontinuities.
                float envelope = smoothstep(0.02,0.21,u)*inside;
                float phase = u*12.5-time*3.1+theta*1.5;
                turned += normal*(0.092*sin(phase)+0.029*sin(u*22.0-time*4.3-theta*2.0))*envelope;
                turned += tangent*0.082*cos(phase)*envelope;
                // Clear centre and steep curved glass shoulder.
                float bevel = smoothstep(0.65,0.985,u);
                float2 samplePoint = center+drift+R*(turned*(1.0-0.075*inside)-normal*0.23*bevel*bevel);
                float2 split = normal*R*(0.001+0.062*bevel*bevel);
                float3 glass = float3(wallpaper.eval(samplePoint+split).r,
                                      wallpaper.eval(samplePoint).g,
                                      wallpaper.eval(samplePoint-split).b);
                // Thin iridescent rim sampled from the environment, with
                // a cool inner caustic and a warm outer glint.
                float innerEdge = smoothstep(0.916,0.959,u)*(1.0-smoothstep(0.965,0.986,u));
                float outerEdge = smoothstep(0.962,0.984,u)*(1.0-smoothstep(0.990,1.0,u));
                float glint = 0.68+0.32*cos(theta*2.0-time*1.05);
                float upper = 0.55+0.45*max(0.0,-normal.y);
                float lower = 0.42+0.58*max(0.0,normal.y);
                glass = mix(glass, float3(0.12,0.65,1.0),innerEdge*upper*(0.22+0.20*glint));
                glass = mix(glass, float3(1.0,0.79,0.32),outerEdge*lower*0.46);
                glass += float3(0.10,0.12,0.12)*outerEdge*glint;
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
