varying vec3 v_pos;
varying vec3 v_normal;

uniform vec3 u_lightdir;
uniform vec3 u_ambient;
uniform vec3 u_camlocal;
uniform float u_planetRadius;
uniform float u_fade;

// 木星式星环径向密度（单位：行星半径），与 mr_planet.frag / mr_clouds.frag 保持一致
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

vec3 ringColor(float r){
    float halo = smoothstep(1.56, 1.72, r) * (1.0 - smoothstep(1.84, 2.00, r)) * 0.15;
    float main = smoothstep(2.00, 2.08, r) * (1.0 - smoothstep(2.155, 2.185, r)) * 0.58;
    float amal = smoothstep(2.19, 2.24, r) * (1.0 - smoothstep(2.78, 3.03, r));
    float thebe = smoothstep(3.04, 3.12, r) * (1.0 - smoothstep(3.28, 3.62, r));

    vec3 cHalo = vec3(0.82, 0.78, 0.74);
    vec3 cMain = vec3(1.05, 0.86, 0.70);
    vec3 cAmal = vec3(0.95, 0.76, 0.62);
    vec3 cThebe = vec3(0.85, 0.70, 0.58);

    vec3 col = cHalo * halo + cMain * main + cAmal * (amal * 0.22) + cThebe * (thebe * 0.10);
    float sum = halo + main + amal * 0.22 + thebe * 0.10 + 0.0001;
    return col / sum;
}

void main(){
    float r = length(v_pos) / u_planetRadius;
    float dens = ringDensity(r);
    if(dens < 0.0015) discard;

    // 极轻微的径向/圆周尘埃纹理
    float ang = atan(v_pos.z, v_pos.x);
    float grain = 0.84 + 0.16 * sin(r * 52.0 + sin(ang * 3.0) * 1.6) * sin(ang * 23.0 + r * 11.0);
    dens *= grain;

    vec3 N = normalize(v_normal);
    vec3 L = normalize(u_lightdir);
    vec3 V = normalize(u_camlocal - v_pos);

    // 行星在环上的阴影（圆柱投影 + 半影）
    float sh = 1.0;
    float d = dot(v_pos, L);
    if(d < 0.0){
        float perp = length(v_pos - L * d) / u_planetRadius;
        sh = 0.08 + 0.92 * smoothstep(0.94, 1.06, perp);
    }

    // 尘埃散射：环面受光 + 逆光前向散射
    float tiltLit = 0.55 + 0.45 * abs(dot(N, L));
    float fwd = pow(max(dot(-V, L), 0.0), 3.0);
    vec3 dust = ringColor(r);
    vec3 col = dust * (u_ambient * (0.72 + 0.50 * tiltLit + 0.55 * fwd));
    col *= sh;

    // 内外缘柔和淡出
    float edge = smoothstep(1.55, 1.72, r) * (1.0 - smoothstep(3.44, 3.63, r));
    float alpha = clamp(dens * 1.75, 0.0, 0.85) * u_fade * edge;

    gl_FragColor = vec4(col, alpha);
}
