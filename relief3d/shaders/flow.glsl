//흐름 좌표. f = (방향x, 방향y, 종류, 위상), g = (건물 중심x, 중심y, 굽은 쪽, 빛). 종류 0 고임, 1 곧은 관, 2 굽은 관, 3 웅덩이, 4 기체
//반환: 흐름 방향 좌표, 가로 좌표, 흐름 방향 벡터
vec4 flowAt(vec2 p, vec4 f, vec4 g){
    vec2 d = f.xy, q = p - g.xy; vec2 e = vec2(-d.y, d.x);
    if(f.z > 0.5 && f.z < 1.5) return vec4(dot(q, d), dot(q, e), d);
    if(f.z > 1.5 && f.z < 2.5){ //들어오는 방향 a에서 나가는 방향 d로 90도 돈다
        vec2 a = e * g.z; vec2 o = d * 4.0 - a * 4.0, r = q - o; float n = length(r); float th = atan(dot(r, a), -dot(r, d));
        vec2 t = normalize(vec2(0.0001) + mix(a, d, clamp(th / 1.5708, 0.0, 1.0)));
        return vec4(th / 1.5708 * 8.0 - 4.0, g.z < 0.0 ? 4.0 - n : n - 4.0, t);
    }
    return vec4(p, 1.0, 0.0);
}
float hash(vec2 p){ p = fract(p * vec2(0.1031, 0.1030)); p += dot(p, p.yx + 33.33); return fract((p.x + p.y) * p.x); }
//per: 흐름 방향으로 되풀이되는 주기(칸 단위, 0이면 없음). 관 한 칸과 맞물려 이음매가 생기지 않는다
float noise(vec2 p, float per){
    vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f); vec2 j = i + 1.0;
    if(per > 0.0){ i.x = mod(i.x, per); j.x = mod(j.x, per); }
    return mix(mix(hash(i), hash(vec2(j.x, i.y)), f.x), mix(hash(vec2(i.x, j.y)), hash(j), f.x), f.y);
}
//값과 두 방향 기울기를 한 번에. 조금 옮겨 두 번 더 재는 것보다 세 배 가볍다
vec3 noised(vec2 p){
    vec2 i = floor(p), f = p - i, u = f * f * (3.0 - 2.0 * f), d = 6.0 * f * (1.0 - f), j = i + 1.0; float a = hash(i), b = hash(vec2(j.x, i.y)), c = hash(vec2(i.x, j.y)), e = hash(j);
    return vec3(mix(mix(a, b, u.x), mix(c, e, u.x), u.y), d * vec2(mix(b - a, e - c, u.y), mix(c - a, e - b, u.x)));
}
//기울기를 간격 x(무늬 칸 단위)로 잰 것과 같게 하는 비율. 멀리서 잔무늬의 굴곡이 저절로 옅어진다(수치로 맞춘 식, 간격 1까지 오차 3% 안쪽)
vec2 dull(vec2 x){ return exp(-0.38 * x * x); }
float wave(vec4 fl, float ph){
    float t = u_time;
    if(abs(fl.w) < 0.0001 && fl.z > 0.999 && ph < 0.0) return (noise(fl.xy * 0.22 + vec2(t * 0.45, t * 0.31), 0.0) + noise(fl.xy * 0.31 - vec2(t * 0.38, -t * 0.27), 0.0)) - 1.0;
    float u = fl.x - t * 9.0, w = fl.x - t * 6.0;
    return noise(vec2(u * 0.25, fl.y * 0.55 + 7.0), 2.0) + noise(vec2(w * 0.5, fl.y * 0.8), 4.0) * 0.6 - 0.8;
}
