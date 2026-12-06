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

                // Differential rotation makes wallpaper lines curl around the
                // centre, rather than translating or spinning the whole lens.
                float phi = time*2.15;
                float core = 1.0-smoothstep(0.52,0.98,u);
                float phase = u*15.0-phi*1.65;
                float twist = core*(2.45*(1.0-u)+0.68*sin(phi-u*5.5)
                                  +0.34*sin(phase+2.0*theta));
                float cs = cos(twist), sn = sin(twist);
                float2 turned = float2(local.x*cs-local.y*sn,local.x*sn+local.y*cs);
                // Radial crests propagate from centre toward glass shoulder;
                // radial coordinate stays positive and continuous at centre.
                float envelope = smoothstep(0.0,0.16,u)*(1.0-smoothstep(0.72,0.98,u));
                float radial = 1.0+envelope*(0.15*sin(phase+theta*1.5)
                             +0.055*sin(u*25.0-phi*2.3-theta*2.0));
                float2 flowing = turned*radial;
                float2 tangent = float2(-normal.y,normal.x);
                flowing += tangent*0.055*envelope*cos(phase+theta*2.0);
                float2 coord = center+drift+R*flowing;

                // GlassLayer-style cubic refraction. Animate the RGB split
                // along the rim as the optical crest passes, not the aperture.
                float chromaPhase = theta*3.0-phi*1.25;
                float dispersion = 0.22+0.12*(0.5+0.5*cos(chromaPhase));
                float2 offset = -normal*edge*1.12*bend;
                float3 glass = float3(wallpaper.eval(coord+offset*(1.0+dispersion)).r,
                                      wallpaper.eval(coord+offset).g,
                                      wallpaper.eval(coord+offset*(1.0-dispersion)).b);
                float shoulder = smoothstep(0.81,0.945,u)*(1.0-smoothstep(0.955,0.985,u));
                float caustic = smoothstep(0.91,0.967,u)*(1.0-smoothstep(0.973,0.993,u));
                float rim = smoothstep(0.963,0.985,u)*(1.0-smoothstep(0.991,1.0,u));
                float light = clamp(dot(normal,normalize(float2(-0.5,-0.85))),0.0,1.0);
                float shade = clamp(dot(normal,normalize(float2(0.5,0.85))),0.0,1.0);
                glass *= 1.0-shoulder*(0.24+0.12*shade);
                glass = mix(glass,float3(0.055,0.27,0.50),caustic*(0.25+0.15*light));
                // Thin iridescent arc travelling around the circumference.
                // Continuous spectrum, no visible seam at atan's wrap point.
                float hue = theta*2.0-phi*1.20+0.45*sin(theta*3.0+phi);
                float3 spectrum = 0.5+0.5*cos(hue+float3(0.0,4.1887902,2.0943951));
                float arc = pow(0.5+0.5*cos(theta-phi*0.75),5.0);
                float secondary = pow(0.5+0.5*cos(theta+phi*0.54+2.2),7.0);
                float shine = clamp(0.20+0.72*arc+0.45*secondary,0.0,1.0);
                glass += rim*(float3(0.14,0.42,0.69)*(0.55+0.45*light))*0.37;
                glass = mix(glass,spectrum,rim*shine*0.68);
                glass += rim*shine*float3(0.12,0.12,0.12);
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
