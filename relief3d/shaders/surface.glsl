//금속 질감: 햇빛 하이라이트(GGX) + 하늘 반사 + 실제 바닥 그림 반사. 색은 모두 선형 공간에서 계산한다
uniform sampler2D u_ground; //위에서 본 바닥
#ifdef WIDE
uniform sampler2D u_ground2; //맵 전체를 담은 것
#endif
vec3 sky(vec3 r, float rough){
    float z = max(r.z, 0.0);
    vec3 c = mix(vec3(0.62, 0.65, 0.70), vec3(0.075, 0.085, 0.11), smoothstep(0.0, mix(0.55, 0.85, rough), z)); //지평선은 밝고 머리 위는 어둡다
    float s = mix(0.02, 0.22, rough);
    c += vec3(1.45, 1.40, 1.30) * smoothstep(0.80 - s, 0.86 + s, dot(r, normalize(vec3(0.62, -0.34, 0.66)))) * mix(0.8, 0.22, rough); //해 주위의 밝은 하늘
    c += vec3(0.55, 0.62, 0.74) * smoothstep(0.86 - s, 0.92 + s, dot(r, normalize(vec3(-0.70, 0.45, 0.55)))) * mix(1.0, 0.36, rough);
    c += vec3(0.42, 0.46, 0.52) * smoothstep(0.90 - s, 0.95 + s, dot(r, normalize(vec3(0.10, 0.75, 0.66)))) * mix(1.0, 0.36, rough);
    return c;
}
vec3 envmap(vec3 r, float rough, vec3 pos){
    float k = smoothstep(-0.10 - rough * 0.25, 0.04 + rough * 0.25, r.z); vec3 c = k > 0.0 ? sky(r, rough) : vec3(0.0); //비율이 0인 쪽은 계산하지 않는다
    if(k < 1.0){
        float t = max(pos.z, 0.3) / max(-r.z, 0.08); vec2 h = pos.xy + r.xy * min(t, 60.0); float e = rough * 1.2 + t * rough * 0.25;
        vec2 uv = (h - u_area.xy) * u_area.z; vec3 g;
#ifdef WIDE
        if(beyond(uv)) g = textureLod(u_ground2, clamp((h - u_wide.xy) * u_wide.z, 0.0, 1.0), 1.0).rgb; else
#endif
        g = textureLod(u_ground, clamp(uv, 0.0, 1.0), log2(max(e * u_area.z * float(textureSize(u_ground, 0).x) * 1.1, 1.0))).rgb; //흐린 만큼 줄여 둔 그림에서 한 번만 읽는다
        g = pow(g, vec3(2.2)) * 1.15;
        c = mix(g, c, k);
    }
    return c;
}
float pow5(float x){ float y = x * x; return y * y * x; }
vec3 surface(vec3 srgb, vec3 n, vec3 v, vec3 l, float rough, float metal, float ao, float shadow, vec3 pos){
    vec3 base = pow(max(srgb, 0.0), vec3(2.2)) * mix(1.0, 0.66, metal); //금속은 원본 색보다 어둡게
    float nl = max(dot(n, l), 0.0), nv = max(dot(n, v), 0.05); vec3 h = normalize(l + v); float nh = max(dot(n, h), 0.0), vh = max(dot(v, h), 0.0);
    vec3 f0 = mix(vec3(0.04), min(base * 1.25 + 0.02, vec3(0.95)), metal); vec3 fr = f0 + (1.0 - f0) * pow5(1.0 - vh);
    float a = rough * rough, a2 = a * a, d = nh * nh * (a2 - 1.0) + 1.0; float D = a2 / (3.14159 * d * d); float k = (rough + 1.0) * (rough + 1.0) / 8.0; float G = 1.0 / ((nl * (1.0 - k) + k) * (nv * (1.0 - k) + k) * 4.0);
    vec3 dif = base * mix(0.92, 0.20, metal);
    vec3 sunc = vec3(1.0, 0.95, 0.86) * 0.98;
    vec3 c = (dif + min(fr * D * G, vec3(0.7))) * sunc * nl * shadow;
    vec3 amb = mix(vec3(0.24, 0.23, 0.23), vec3(0.42, 0.44, 0.49), n.z * 0.5 + 0.5);
    c += dif * amb * ao;
    vec3 r = reflect(-v, n); vec3 fe = f0 + (max(vec3(1.0 - rough), f0) - f0) * pow5(1.0 - nv);
    c += envmap(r, rough, pos) * fe * ao * mix(0.55, 1.0, shadow) * mix(1.0, 1.35, metal);
    return pow(c, vec3(1.0 / 2.2));
}
