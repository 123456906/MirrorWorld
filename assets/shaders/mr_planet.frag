varying vec3 v_pos;
varying vec3 v_normal;
varying vec4 v_color;
varying vec4 v_emissive;

uniform vec3 u_lightdir;
uniform vec3 u_ambient;
uniform vec3 u_camlocal;
uniform float u_emissive;
uniform float u_planetRadius;
uniform float u_ringShadow;
uniform vec3 u_ringNormal;

// 木星式星环径向密度（单位：行星半径），与 mr_ring.frag 保持一致
float ringDensity(float r){
    // 光环 Halo：厚而极淡
    float halo = smoothstep(1.56, 1.72, r) * (1.0 - smoothstep(1.84, 2.00, r));
    halo *= 0.15;

    // 主环 Main：内缘柔和、外缘锐利，中间一条细暗缝
    float mainIn = smoothstep(2.00, 2.08, r);
    float mainOut = 1.0 - smoothstep(2.155, 2.185, r);
    float main = mainIn * mainOut;
    float gap = smoothstep(2.090, 2.098, r) * (1.0 - smoothstep(2.110, 2.118, r));
    main *= 1.0 - 0.60 * gap;
    main *= 0.58;

    // 阿马尔塞薄纱环：由内向外渐淡
    float amal = smoothstep(2.19, 2.24, r) * (1.0 - smoothstep(2.78, 3.03, r));
    amal *= mix(0.30, 0.055, clamp((r - 2.20) / 0.85, 0.0, 1.0));

    // 底比薄纱环：更淡更远
    float thebe = smoothstep(3.04, 3.12, r) * (1.0 - smoothstep(3.28, 3.62, r));
    thebe *= mix(0.14, 0.03, clamp((r - 3.05) / 0.57, 0.0, 1.0));

    return halo + main + amal + thebe;
}

void main(){
    // 球面法线让行星光照平滑，混入少量网格法线保留地形起伏
    vec3 sphereN = normalize(v_pos);
    vec3 flatN = normalize(v_normal);
    vec3 N = normalize(sphereN * 0.82 + flatN * 0.18);
    vec3 L = normalize(u_lightdir);
    vec3 V = normalize(u_camlocal - v_pos);

    vec3 base = v_color.rgb;
    float gloss = clamp(1.0 - v_color.a, 0.0, 1.0);
    float ndl = dot(N, L);
    float ndv = max(dot(N, V), 0.0);

    // 柔和晨昏线（大气散射使明暗交界过渡更自然）
    float diff = smoothstep(-0.16, 0.38, ndl);
    float direct = max(ndl, 0.0);
    float night = 1.0 - smoothstep(-0.30, 0.12, ndl);

    // 环境光：带一点上下半球差异的微弱天光
    vec3 hemi = u_ambient * mix(0.35, 0.72, 0.5 + 0.5 * N.y);
    vec3 col = base * (hemi * 0.18 + u_ambient * diff * 0.68 + u_ambient * direct * 0.05);

    // 镜面高光：冰盖/海洋等低粗糙度表面有宽而柔的反光
    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), mix(14.0, 110.0, gloss));
    spec *= (0.12 + 0.88 * gloss) * smoothstep(-0.06, 0.22, ndl);
    col += u_ambient * spec * 0.16;

    // 边缘大气散射（受光侧轮廓微亮）
    float fres = pow(1.0 - ndv, 3.0);
    col += u_ambient * fres * smoothstep(-0.30, 0.35, ndl) * 0.08;

    // 夜面保留极弱反光，避免死黑
    col += base * u_ambient * night * 0.018;

    // 星环在行星表面的投影（仅带环行星启用）
    if(u_ringShadow > 0.001){
        float denom = dot(L, u_ringNormal);
        if(abs(denom) > 0.0001){
            float t = -dot(v_pos, u_ringNormal) / denom;
            if(t > 0.0){
                vec3 hit = v_pos + L * t;
                float r = length(hit) / u_planetRadius;
                float dens = ringDensity(r);
                float sh = 1.0 - clamp(dens * 1.8, 0.0, 0.82) * u_ringShadow;
                col *= mix(1.0, sh, smoothstep(-0.08, 0.22, ndl));
            }
        }
    }

    // 自发光：夜面城市灯光/发光湖。不再封顶 0.79 —— 让灯光超过 bloom 阈值(0.8)，
    // 产生赛普罗同款的夜面光斑泛光（PlanetRenderer bloom threshold=0.8）
    if(u_emissive > 0.001){
        float brightness = clamp(ndl * 0.5 + 0.5, 0.0, 1.0);
        float em = v_emissive.a * u_emissive * clamp(pow(1.0 - brightness, 3.0) * 1.25, 0.0, 1.0);
        em = clamp(em, 0.0, 1.0);
        // 灯光直接叠加而不是 mix：夜面时 mix 会把灯光压进地表色里显得脏
        vec3 lightCol = v_emissive.rgb * (1.15 + 0.35 * night);
        col = mix(col, lightCol, em * (0.55 + 0.45 * night));
        // 纯夜面再加一档：让灯光能突破 0.8 触发 bloom
        col += lightCol * em * night * 0.25;
    }

    // 昼面轻微高光压缩防泛白，但夜面灯光不受压缩
    float dayMask = smoothstep(-0.12, 0.18, ndl);
    float peak = max(col.r, max(col.g, col.b));
    col = mix(col, col * (1.0 / (1.0 + peak * 0.10)), dayMask * 0.85);

    gl_FragColor = vec4(col, 1.0);
}
