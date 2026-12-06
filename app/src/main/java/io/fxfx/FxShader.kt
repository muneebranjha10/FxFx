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
                // Refitted against the user reference, Dec 2026.
                // Registered the original video frames (1.0--3.4 s) to
                // the later unobstructed wallpaper region at 6.5 s, then
                // estimated radial source radius and angle by polar correlation.
                // The exact original renderer is unknown. This is a fit,
                // not copied reference pixels or an exact shader extraction.
                float R = radius*(1.0-0.045*press);
                float2 local = q/max(R,1.0);
                float u = length(local);
                if (u >= 1.0) return half4(0.0);
                float mask = 1.0-smoothstep(0.989,1.0,u);
                float2 normal = local/max(u,0.0001);
                float theta = atan(local.y,local.x+0.00001);
                // Observed source radii at normalized destination radius:
                // .15 -> .10-.13, .25 -> .17-.20, .35 -> .28,
                // .45 -> .27-.44, .55 -> .43-.52, .65 -> .60-.61,
                // .75 -> .71-.73, .85 -> .85, .90 -> .93.
                // Smooth fit to magnified centre and outward glass shoulder.
                float phase = time*2.08;
                float compression = 0.47*exp(-5.2*u*u);
                float k = (u-0.40)/0.18;
                float squeeze = 0.056*exp(-k*k)
                              *(0.5+0.5*cos(phase+u*1.6));
                float shoulder = smoothstep(0.82,0.98,u);
                float radial = max(0.0,u*(1.0-compression)-squeeze+0.085*shoulder);
                // Most rotation in the central area, with little to none
                // at the shoulder. Approximately 14 deg at radius .45
                // and 9 deg at .55 in the 2.2 s source frame.
                // Central estimates are noisy; keep movement bounded.
                float twist = 1.80*exp(-4.45*u)
                            *(1.0-smoothstep(0.65,0.92,u))
                            *sin(phase-1.7*u);
                float bend = 0.20*exp(-7.0*u*u)*sin(phase-3.5*u+theta)
                            *smoothstep(0.0,0.18,u);
                float rot = twist+bend+0.38*(1.0-smoothstep(0.0,0.82,u))*sin(phase*1.35-u*9.0);
                float cs = cos(rot), sn = sin(rot);
                float2 dir = float2(normal.x*cs-normal.y*sn,normal.x*sn+normal.y*cs);
                // Modest rotating centre shift. Do not wobble the aperture.
                float core = 1.0-smoothstep(0.10,0.65,u);
                float2 drift = 0.020*core*float2(cos(phase),sin(phase));
                float2 tangent = float2(-normal.y,normal.x);
                float travel = sin(u*14.0-phase*2.15+theta*2.0);
                float flow = smoothstep(0.04,0.22,u)*(1.0-smoothstep(0.70,0.95,u));
                float2 samplePoint = center+R*(dir*radial+drift+flow*(0.050*normal*travel+0.070*tangent*cos(u*14.0-phase*2.15+theta*2.0)));
                // Narrow chromatic caustic. The reference rim is only a few
                // percent of lens radius, not a wide animated rainbow band.
                float rgb = 0.0015+0.037*shoulder*shoulder;
                rgb *= 0.82+0.18*cos(theta*2.0-phase);
                float2 split = normal*R*rgb;
                float3 glass = float3(wallpaper.eval(samplePoint+split).r,
                                      wallpaper.eval(samplePoint).g,
                                      wallpaper.eval(samplePoint-split).b);
                // Reference has a cool curved inner shoulder and a thin warm
                // outer glint. Keep the centre untinted and sharp.
                float darkBevel = smoothstep(0.866,0.936,u)
                                *(1.0-smoothstep(0.945,0.980,u));
                float blue = smoothstep(0.927,0.964,u)
                           *(1.0-smoothstep(0.975,0.989,u));
                float outer = smoothstep(0.974,0.988,u)
                            *(1.0-smoothstep(0.994,1.0,u));
                float light = 0.40+0.60*max(0.0,-normal.y);
                glass *= 1.0-darkBevel*0.25;
                glass = mix(glass,float3(0.045,0.27,0.53),blue*(0.30+0.20*light));
                // Iridescence sweeps in a narrow arc without replacing the
                // base blue shoulder or painting the whole lens.
                float hue = theta*2.0-phase*0.85;
                float3 rainbow = 0.5+0.5*cos(hue+float3(0.0,4.1887902,2.0943951));
                float arc = pow(0.5+0.5*cos(theta-phase*0.72),4.0);
                float3 glint = mix(float3(0.97,0.77,0.37),rainbow,0.78*arc);
                glass = mix(glass,glint,outer*(0.36+0.27*arc));
                glass += blue*float3(0.035,0.08,0.13)*light;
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
