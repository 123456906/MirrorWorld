//바위 표면. 종류: 0 바위, 1 모래·흙, 2 눈, 3 얼음, 4 포자·이끼, 5 소금, 6 덤불, 7 바늘잎
float hash3(vec3 p){ p = fract(p * 0.1031); p += dot(p, p.zyx + 31.32); return fract((p.x + p.y) * p.z); }
float rockNoise(vec3 p){
    vec3 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f); vec2 o = vec2(0.0, 1.0);
    return mix(mix(mix(hash3(i), hash3(i + o.yxx), f.x), mix(hash3(i + o.xyx), hash3(i + o.yyx), f.x), f.y), mix(mix(hash3(i + o.xxy), hash3(i + o.yxy), f.x), mix(hash3(i + o.xyy), hash3(i + o.yyy), f.x), f.y), f.z);
}
//값과 세 방향 기울기를 한 번에. 조금 옮겨 두 번 더 재는 것보다 가볍다
vec4 noised3(vec3 p){
    vec3 i = floor(p), f = fract(p), u = f * f * (3.0 - 2.0 * f), d = 6.0 * f * (1.0 - f); vec2 o = vec2(0.0, 1.0);
    vec4 a = vec4(hash3(i), hash3(i + o.xyx), hash3(i + o.xxy), hash3(i + o.xyy)), b = vec4(hash3(i + o.yxx), hash3(i + o.yyx), hash3(i + o.yxy), hash3(i + o.yyy)), c = mix(a, b, u.x), g = b - a; vec2 y = mix(c.xz, c.yw, u.y), h = mix(g.xz, g.yw, u.y), k = c.yw - c.xz;
    return vec4(mix(y.x, y.y, u.z), d * vec3(mix(h.x, h.y, u.z), mix(k.x, k.y, u.z), y.y - y.x));
}
//무늬 한 겹. s: 촘촘함, e: 기울기를 재는 간격. 뒤의 비율은 그 간격으로 두 번 재어 뺀 것과 같은 세기로 맞춘다
vec4 layer(vec3 p, vec3 o, vec3 s, float e){ vec4 n = noised3(p * s + o); n.yzw *= s * exp(-0.38 * e * e * s * s); return n; }
vec4 fold(vec4 n, float e){ float d = n.x - 0.5; return vec4(abs(d), n.yzw * clamp(d / (length(n.yzw) * e * 0.5 + 0.0001), -1.0, 1.0)); } //abs(n - 0.5). 접힌 자리는 간격 e만큼 부드럽게 넘어간다
//바위의 굴곡. 반환: 높이와 기울기. k, f: 화면 한 점보다 잔 무늬의 비율. 0이면 그 무늬는 재지 않는다
vec4 craggy(vec3 p, float kind, float side, float fw, float e){
    const vec3 z = vec3(0.0); float k = 1.0 - smoothstep(0.25, 0.6, fw * 2.5), f = 1.0 - smoothstep(0.22, 0.55, fw * 6.0);
    if(kind > 6.5) return layer(p, z, vec3(1.1), e) * 0.22 + layer(p, z, vec3(3.4, 3.4, 0.8), e) * 0.40 + (k > 0.0 ? layer(p, z, vec3(7.5, 7.5, 1.7), e) * 0.24 * k : vec4(0.0)); //바늘잎: 아래로 흐르는 결
    if(kind > 5.5) return layer(p, z, vec3(1.5), e) * 0.55 + (k > 0.0 ? layer(p, z, vec3(3.4), e) * 0.42 * k : vec4(0.0)) + (f > 0.0 ? layer(p, z, vec3(7.0), e) * 0.16 * f : vec4(0.0)); //덤불
    vec4 a = layer(p, z, vec3(0.42), e), b = layer(p, vec3(3.7), vec3(1.05), e);
    if(kind > 2.5 && kind < 3.5) return fold(a, e) * 0.9 + fold(b, e) * 0.35;
    vec4 c = k > 0.0 ? layer(p, vec3(9.1), vec3(2.5), e) * k : vec4(0.0); if(kind > 1.5 && kind < 2.5) return a * 0.55 + b * 0.16 + c * 0.05;
    vec4 d = f > 0.0 ? layer(p, z, vec3(6.0), e) * f : vec4(0.0); if(kind > 3.5 && kind < 4.5) return a * 0.45 + b * 0.36 + c * 0.22 + d * 0.08;
    vec4 strata = vec4(0.0); if(side > 0.0){ strata = layer(p, vec3(0.0, 0.0, a.x * 1.4), vec3(0.16, 0.16, 2.1), e); strata.yzw += a.yzw * strata.w * 0.667; strata *= side; } //a가 흔든 지층
    if(kind > 0.5 && kind < 1.5) return a * 0.40 + strata * 0.42 + b * 0.18 + c * 0.10 + d * 0.05;
    vec4 r = fold(layer(p, vec3(5.0), vec3(0.62, 0.62, 0.16), e), e); float h = exp(-r.x * 26.0); vec3 g = r.yzw * 26.0; float t = length(g) * e; if(t > 0.02) g *= (1.0 - exp(-t)) / t;
    return a * 0.55 + fold(b, e) * 0.62 + strata * 0.38 - vec4(h, -g * h) * 0.34 * mix(0.55, 1.0, side) + c * 0.18 + d * 0.07;
}
