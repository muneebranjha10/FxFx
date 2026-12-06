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
                // Circular adaptation of GlassLayer 1.4.0 LiquidGlassShader:
                // signed distance, normal, cubic edge band and RGB-dependent
                // displacement. Interior flow is an FxFx extension.
                float R = radius*(1.0-0.045*press);
                float2 drift = R*0.006*float2(sin(time*1.35),cos(time*1.13));
                float2 local = (q-drift)/max(R,1.0);
                float u = length(local);
                if (u >= 1.0) return half4(0.0);
                float mask = 1.0-smoothstep(0.986,1.0,u);
                float2 normal = local/max(u,0.0001);
                float theta = atan(local.y,local.x+0.00001);
                float d = (u-1.0)*R;
                float edge = min(0.36*R,40.0);
                float band = clamp(1.0+d/max(edge,1.0),0.0,1.0);
                float bend = band*band*band;

                // Advect the wallpaper itself in a coherent rotating field.
                // A broad continuously changing phase moves the central moss
                // detail, with a steep shear toward the stationary circular rim.
                float phi = time*1.85;
                float2 pivot = 0.075*float2(cos(phi*0.71),sin(phi*0.71));
                float2 v = local-pivot;
                float z = length(v);
                float core = 1.0-smoothstep(0.43,0.91,u);
                float turn = core*(0.62*sin(phi) + 0.32*sin(z*9.5-phi*1.2) + 0.88*(1.0-clamp(z,0.0,1.0)));
                float cs = cos(turn), sn = sin(turn);
                float2 rotated = float2(v.x*cs-v.y*sn,v.x*sn+v.y*cs)+pivot;
                // Blend sample positions, not colors; no double image/blur.
                float2 flowing = mix(local,rotated, smoothstep(0.0,0.20,core));
                float2 tangent = float2(-normal.y,normal.x);
                float pulse = sin(u*13.0-phi*2.0+theta*2.0);
                float envelope = smoothstep(0.0,0.18,u)*(1.0-smoothstep(0.74,0.98,u));
                flowing += envelope*(normal*0.125*pulse+tangent*0.135*cos(u*13.0-phi*2.0+theta*2.0));
                float2 coord = center+drift+R*flowing;
                // Preserve the original GlassLayer cubic refraction profile.
                float2 offset = -normal * edge * 1.12 * bend;
                float dispersion = 0.24;
                float3 glass = float3(wallpaper.eval(coord+offset*(1.0+dispersion)).r,
                                      wallpaper.eval(coord+offset).g,
                                      wallpaper.eval(coord+offset*(1.0-dispersion)).b);

                // Dark curved shoulder and narrow blue caustic visible in
                // the supplied closeups. Broad edge is sampled texture,
                // not an opaque painted ring.
                float shoulder = smoothstep(0.81,0.945,u)*(1.0-smoothstep(0.955,0.985,u));
                float caustic = smoothstep(0.91,0.967,u)*(1.0-smoothstep(0.973,0.993,u));
                float rim = smoothstep(0.965,0.985,u)*(1.0-smoothstep(0.99,1.0,u));
                float light = clamp(dot(normal,normalize(float2(-0.5,-0.85))),0.0,1.0);
                float shade = clamp(dot(normal,normalize(float2(0.5,0.85))),0.0,1.0);
                float shimmer = 0.85+0.15*sin(theta*2.0-phi);
                glass *= 1.0-shoulder*(0.24+0.12*shade);
                glass = mix(glass,float3(0.055,0.27,0.50),caustic*(0.27+0.15*light)*shimmer);
                glass += rim*shimmer*(float3(0.20,0.51,0.79)*(0.55+0.45*light)
                                     +float3(0.59,0.30,0.04)*shade)*0.46;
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
