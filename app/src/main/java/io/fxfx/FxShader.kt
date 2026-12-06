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
                float wobble = 1.0 + 0.007*sin(a*3.0 + time*1.8) + 0.005*sin(a*5.0-time*1.4);
                float R = radius * wobble * (1.0 - 0.07*press);
                float u = r / max(R, 1.0);
                float mask = 1.0-smoothstep(0.975, 1.0, u);
                float edge = smoothstep(0.56,0.98,u);
                float bend = radius*(0.016*u + 0.12*edge*edge);
                float2 flow = float2(sin(q.y/radius*5.0+time*2.0),cos(q.x/radius*4.0-time*1.7))*radius*0.009;
                float2 samplePoint = p - n*bend + flow*(1.0-edge*0.4);
                float chroma = radius*(0.001+0.035*edge*edge);
                float3 glass = float3(wallpaper.eval(samplePoint+n*chroma).r,wallpaper.eval(samplePoint).g,wallpaper.eval(samplePoint-n*chroma).b);
                float rim = smoothstep(0.944,0.985,u)*(1.0-smoothstep(0.985,1.0,u));
                float light = 0.5+0.5*cos(a+1.9+0.20*sin(time));
                float3 iridescence = mix(float3(0.94,0.78,0.31),float3(0.20,0.77,1.0),0.5+0.5*sin(a*3.0+time*0.65));
                glass = mix(glass,iridescence,rim*(0.12+0.20*light));
                glass += float3(0.07*rim*light);
                float coverage = mask*(0.035 + 0.90*smoothstep(0.20,0.94,u));
                return half4(half3(clamp(glass,0.0,1.0)*coverage),half(coverage));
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
