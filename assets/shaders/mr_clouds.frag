varying vec3 v_pos;
varying vec3 v_normal;
varying vec4 v_color;

uniform vec3 u_lightdir;
uniform vec3 u_ambient;
uniform vec3 u_camlocal;
uniform float u_alpha;
uniform float u_planetRadius;
uniform float u_ringShadow;
uniform vec3 u_ringNormal;

// 木星式星环径向密度（单位：行星半径），与 mr_ring.frag 保持一致
float ringDensity(float r){
    float halo = smoothstep(1.56, 1.72, r) * (1.0 - smoothstep(1.84, 2.00, r));
    halo *= 0.15;

    float mainIn = smoothstep(2.00, 2.08, r);
    float mainOut = 1.0 - smoothstep(2.155, 2.185, r);
    float main = mainIn * mainOut;
    float gap = smoothstep(2.090, 2.098, r) * (1.0 - smoothstep(2.110, 2.118, r));
    main *= 1.0 - 0.60 * gap;
    main *= 0.58;

    float amal = smoothstep(2.19, 2.24, r) * (1.0 - smoothstep(2.78, 3.03, r));
    amal *= mix(0.30, 0.055, clamp((r - 2.20) / 0.85, 0.0, 1.0));

    float thebe = smoothstep(3.04, 3.12, r) * (1.0 - smoothstep(3.28, 3.62, r));
    thebe *= mix(0.14, 0.03, clamp((r - 3.05) / 0.57, 0.0, 1.0));

    return halo + main + amal + thebe;
}

void main(){
    // 平滑球面法线，云层不再出现六边形块面感
    vec3 N = normalize(v_pos);
    vec3 L = normalize(u_lightdir);
    vec3 V = normalize(u_camlocal - v_pos);
    float ndl = dot(N, L);
    float ndv = max(dot(N, V), 0.0);

    // 柔和晨昏线 + 云层散射包络
    float diff = smoothstep(-0.22, 0.42, ndl);
    float wrap = clamp((ndl + 0.30) / 1.30, 0.0, 1.0);
    float fwd = pow(max(dot(-V, L), 0.0), 4.0);
    float rim = pow(1.0 - ndv, 2.5);

    vec3 light = u_ambient * (0.04 + diff * 0.86 + wrap * 0.14);
    // 逆光银边
    light += u_ambient * fwd * 0.24 * smoothstep(-0.20, 0.30, ndl);
    // 边缘散射
    light += u_ambient * rim * 0.12 * smoothstep(-0.25, 0.35, ndl);

    vec3 col = v_color.rgb * light;

    // 星环投影到云层
    if(u_ringShadow > 0.001){
        float denom = dot(L, u_ringNormal);
        if(abs(denom) > 0.0001){
            float t = -dot(v_pos, u_ringNormal) / denom;
            if(t > 0.0){
                vec3 hit = v_pos + L * t;
                float r = length(hit) / u_planetRadius;
                float dens = ringDensity(r);
                float sh = 1.0 - clamp(dens * 1.8, 0.0, 0.82) * u_ringShadow;
                col *= mix(1.0, sh, smoothstep(-0.08, 0.25, ndl));
            }
        }
    }

    // 与行星表面一致：昼面轻微压缩防过曝，但不再硬性封顶，
    // 让受光云顶能到 0.8+ 参与 bloom，云层更有层次
    float peak = max(col.r, max(col.g, col.b));
    col *= 1.0 / (1.0 + peak * 0.08);

    gl_FragColor = vec4(col, v_color.a * u_alpha);
}
