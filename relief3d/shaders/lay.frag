//현실의 바닥을 본뜬 높이와 색. 원본 그림에서는 색(바탕, 밝은 얼룩, 어두운 얼룩)과 얼룩이 차지하는 비율만 가져온다
//u_pass: 0 높이(rg), 색조(b), 바닥 번호(a), 1 색, 2 높이와 기울기, 재질. 조각마다 한 번만 계산한다
//u_tex: 금속판의 원본 그림, u_mark: 광석, 분출구 등 바닥에 얹힌 원본 그림(색에 불투명도가 곱해져 있다)
//u_org: 중간 그림의 왼쪽 아래가 놓인 자리, u_dot: 한 점의 폭, u_inv: 중간 그림 한 변의 역수, u_off: 그리는 화면의 점에서 중간 그림의 점으로 옮기는 만큼
uniform sampler2D u_tex; uniform sampler2D u_mat; uniform sampler2D u_pal; uniform sampler2D u_was; uniform sampler2D u_mark; uniform vec2 u_tile; uniform float u_pass; uniform vec2 u_org; uniform float u_dot; uniform float u_inv; uniform vec2 u_off; uniform float u_time;
varying vec2 v_uv;
FLOW
const float SPAN = 1.6;
vec2 pack(float h){ float v = clamp(h / SPAN + 0.5, 0.0, 1.0) * 65535.0, a = floor(v / 256.0); return vec2(a, floor(v - a * 256.0 + 0.5)) / 255.0; }
float unpack(vec2 q){ return ((floor(q.x * 255.0 + 0.5) * 256.0 + floor(q.y * 255.0 + 0.5)) / 65535.0 - 0.5) * SPAN; }
float fbm(vec2 p){ float s = 0.0, a = 0.5; for(int i = 0; i < 4; i++){ s += a * noise(p, 0.0); p = mat2(1.6, 1.2, -1.2, 1.6) * p + 7.3; a *= 0.5; } return s / 0.9375; }
vec2 warp(vec2 p, float f){ return vec2(fbm(p * f), fbm(p * f + 31.7)) - 0.5; }
//가장 가까운 점까지의 거리, 칸 경계까지의 거리, 칸의 난수. o: 가장 가까운 점으로 가는 벡터
vec3 cell(vec2 p, out vec2 o){
    vec2 c = floor(p), f = p - c, k = vec2(0.0); float d = 9.0, e = 9.0; o = vec2(0.0);
    for(int i = 0; i < 9; i++){ vec2 g = vec2(float(i % 3 - 1), float(i / 3 - 1)), v = g + 0.08 + 0.84 * vec2(hash(c + g + 1.3), hash((c + g) * 1.7 + 8.1)) - f; float q = dot(v, v); if(q < d){ d = q; o = v; k = g; } }
    for(int i = 0; i < 25; i++){ vec2 g = k + vec2(float(i % 5 - 2), float(i / 5 - 2)), v = g + 0.08 + 0.84 * vec2(hash(c + g + 1.3), hash((c + g) * 1.7 + 8.1)) - f, w = v - o; if(dot(w, w) > 0.0001) e = min(e, dot(0.5 * (v + o), normalize(w))); }
    return vec3(sqrt(d), e, hash(c + k + 5.9));
}
//박힌 돌 한 겹. s: 촘촘함, n: 돌이 있는 칸의 비율. 반환: 높이(0~1), 돌의 난수
vec2 pebbles(vec2 p, float s, float n){
    vec2 q = p * s + warp(p, s * 1.3) * 0.35, o; vec3 c = cell(q, o); if(c.z > n) return vec2(0.0); float r = 0.24 + 0.22 * fract(c.z * 37.0), a = c.z * 40.0; vec2 v = mat2(cos(a), sin(a), -sin(a), cos(a)) * o; v.y *= 1.0 + 0.6 * fract(c.z * 91.0);
    float d = length(v) / r; d = max(d, dot(v, vec2(0.8, 0.6)) / r * 1.15); d = max(d, dot(v, vec2(-0.5, 0.86)) / r * 1.2); if(d >= 1.0) return vec2(0.0); //두 면을 깎는다
    return vec2(min(sqrt(1.0 - d * d), 0.78 + 0.5 * dot(v, vec2(cos(a * 3.0), sin(a * 3.0)))), fract(c.z * 13.0));
}
//바람 물결 한 겹. 받는 쪽은 길고 완만하고 등진 쪽은 짧고 가파르다
float ripple(float x){ x = fract(x); float a = x < 0.66 ? x / 0.66 : (1.0 - x) / 0.34; return a * a * (3.0 - 2.0 * a); }
//재질의 높이(x)와 색조(y: 1 밝은 얼룩색, -1 어두운 얼룩색). light, dark: 원본에서 얼룩이 차지하는 비율, style: 돌의 생김새(1 기둥, 2 얇은 판, 3 자갈밭, 4 띠무늬)
float patch_(vec2 p, float f, float share){ return share <= 0.0 ? 0.0 : smoothstep(0.06, -0.02, fbm(p * f + warp(p, f * 2.0) * 1.6 + 61.0) - 0.30 - share * 0.42); } //넓은 얼룩. 비율이 클수록 넓다
vec2 form(int m, vec2 p, float light, float dark, float style){
    vec2 o; float big = fbm(p * 0.045) - 0.5, rough = fbm(p * 1.1 + 3.0) - 0.5;
    if(m == 1){ //모래: 원본 줄무늬와 나란한 물결. 간격과 방향이 조금 다른 두 겹이 자리를 바꾸며 갈라지고 합쳐진다
        vec2 w = p + warp(p, 0.055) * 9.0 + warp(p, 0.30) * 0.9; float a = ripple(dot(w, vec2(0.48, 0.877)) / 2.3), b = ripple(dot(w, vec2(0.36, 0.933)) / 2.9 + 0.3), k = smoothstep(0.42, 0.58, fbm(p * 0.075 + 9.0)), r = mix(a, b, k), am = 0.30 + 0.70 * smoothstep(0.30, 0.62, fbm(p * 0.05 + 21.0));
        return vec2(big * 0.30 + (r - 0.5) * 0.17 * am + rough * 0.03, (r - 0.42) * 0.85 * am + big * 0.7);
    }
    if(m == 2){ float t = fbm(p * 0.5 + warp(p, 0.4) * 2.0) - 0.5, f = fbm(p * vec2(2.6, 1.8)) - 0.5; return vec2(big * 0.25 + t * 0.42 + f * 0.14, t * 1.5 + f * 0.9 + big * 0.8 + light * 0.5); }
    if(m == 4){ //눈: 넓은 쏠림 위에 군데군데 눈결. 어두운 얼룩색이 많으면 드러난 얼음이다
        vec2 w = p + warp(p, 0.09) * 6.0, q = vec2(dot(w, vec2(0.94, 0.34)), dot(w, vec2(-0.34, 0.94))); float d = fbm(q * vec2(0.075, 0.24)), s = 1.0 - abs(noise(q * vec2(0.12, 0.33) + 5.0, 0.0) * 2.0 - 1.0), k = smoothstep(0.45, 0.65, fbm(p * 0.07 + 17.0)); s *= s * k; vec2 f = vec2((d - 0.5) * 0.50 + s * 0.08 + rough * 0.02, (d - 0.5) * 1.4 + s * 0.5);
        float ice = patch_(p, 0.12, dark); return mix(f, vec2(-0.16 + rough * 0.02, -0.55 + rough * 0.6), ice);
    }
    if(m == 5){ vec2 w = p + warp(p, 0.12) * 5.0; vec3 c = cell(w * 0.085, o), e = cell(w * 0.24 + 4.0, o); float a = exp(-c.y * 75.0), b = exp(-e.y * 48.0) * smoothstep(0.46, 0.62, fbm(p * 0.06 + 2.0)), f = smoothstep(0.40, 0.80, fbm(p * 0.13 + warp(p, 0.2) * 1.5) + rough * 0.10); return vec2(big * 0.12 - a * 0.07 - b * 0.04 + f * 0.03 + (c.z - 0.5) * 0.04, max(max(a, b * 0.7), f * 0.6)); }
    if(m == 8){ vec2 w = p + warp(p, 0.22) * 2.6; vec3 c = cell(w * 0.165, o); float r = exp(-c.y * c.y * 420.0), k = r * (0.55 + 0.9 * noise(p * 0.9, 0.0)), rim = smoothstep(0.02, 0.07, c.y) * (1.0 - smoothstep(0.07, 0.22, c.y)); return vec2(big * 0.10 + k * 0.17 + (fbm(p * 2.2) - 0.5) * 0.06 * (1.0 + r) - 0.05, -rim * 0.75 - 0.10 + rough * 0.3 + k * 0.2); }
    if(m == 9){ //이끼: 크고 작은 방석. 밝은 얼룩색은 그 위에 돋은 포자
        vec2 w = p + warp(p, 0.5) * 1.4, v; vec3 a = cell(w * 0.42, o), b = cell(w * 0.95 + 7.0, v), c = cell(p * 0.62 + warp(p, 0.9) * 0.5 + 3.0, v); float f = fbm(p * 3.1) - 0.5, h = max((1.0 - a.x * a.x * 1.5) * (0.45 + 0.55 * a.z), (1.0 - b.x * b.x * 1.7) * 0.55), d = c.x / (0.20 + 0.24 * fract(c.z * 7.0)), cap = c.z < light * 2.4 && d < 1.0 ? sqrt(1.0 - d * d) : 0.0;
        return vec2(big * 0.2 + h * 0.27 + rough * 0.20 + f * 0.10 - 0.16 + cap * 0.20, cap > 0.0 ? 0.35 + 0.8 * cap : clamp((h - 0.45) * 0.9 + rough + f * 0.6, -0.7, 0.35));
    }
    if(m == 7){ float d = fbm(p * 0.16 + warp(p, 0.1) * 2.0), up = smoothstep(0.46, 0.56, d); return vec2(max(d - 0.47, 0.0) * 0.75 - 0.12 + rough * 0.13 * up, mix(-0.55, 0.35 + rough * 1.2, up)); }
    if(m == 6){ vec2 a = pebbles(p, 0.42, min(light * 2.2, 0.5)), b = pebbles(p + 19.0, 0.95, min(light * 2.0, 0.42)); float clod = fbm(p * 0.75 + warp(p, 0.5) * 1.5) - 0.5, h = big * 0.25 + clod * 0.42 + rough * 0.13 - 0.06; float s = max(a.x * 0.36, b.x * 0.17); return vec2(h + s, s > 0.02 ? 0.55 + 0.6 * a.y : clod * 0.8 + big + 0.05); }
    if(m == 10){ //식어 굳은 껍질 사이로 비치는 속. 붉은 점이 적으면 군데군데만 벌어지고, 많으면 웅덩이가 생긴다
        vec2 w = p + warp(p, 0.35) * 2.4; vec3 c = cell(w * 0.23, o); float n = fbm(p * 0.13 + warp(p, 0.2) + 23.0), wide = -0.03 + light * 0.10 + (n - 0.42) * (0.25 + light * 1.1), g = 1.0 - smoothstep(wide, wide + 0.06 + u_dot * 0.25, c.y), core = clamp((wide - c.y) / 0.10, 0.0, 1.0);
        return vec2(mix(0.10 + (c.z - 0.5) * 0.20 + dot(o, vec2(c.z - 0.5, fract(c.z * 7.0) - 0.5)) * 0.35 + rough * 0.16 + big * 0.1, -0.22, g), mix(-0.2 + rough * 0.5, 0.45 + 0.75 * core, g));
    }
    if(m == 13){ vec2 w = p + warp(p, 0.4) * 1.0; vec3 c = cell(w * 0.155, o); float r = max(c.z - 0.30, 0.02) * 0.62, d = c.x / r, b = d < 1.0 ? d * d * 1.0 - 0.75 : 0.25 * exp(-(d - 1.0) * 5.0); return vec2(b * 0.36 * (0.6 + r) + rough * 0.16 + big * 0.2, d < 0.75 ? -0.9 : b * 2.4 + rough * 0.6); }
    float burnt = patch_(p, 0.20, dark), lift = light * 0.35;
    if(abs(style - 1.0) < 0.5){ vec3 c = cell(p * 0.27 + warp(p, 0.25) * 0.5, o); float gap = 1.0 - smoothstep(0.0, 0.085, c.y), wear = smoothstep(0.40, 0.66, fbm(p * 0.08 + 5.0)); vec2 j = pebbles(p + 11.0, 1.1, 0.10 + 0.35 * wear); return vec2((floor(c.z * 4.0) / 4.0 - 0.4) * 0.30 * (1.0 - 0.6 * wear) - gap * 0.22 * (1.0 - 0.7 * wear) - c.x * c.x * 0.16 + rough * 0.10 + big * 0.2 + j.x * 0.12, j.x > 0.02 ? 0.4 + 0.6 * j.y : (c.z - 0.5) * 0.9 + rough * 0.8 + lift - gap * 1.2); } //주상절리: 다각형 기둥의 머리
    if(abs(style - 2.0) < 0.5){ vec2 w = p + warp(p, 0.14) * 5.0; w = vec2(dot(w, vec2(0.86, 0.51)), dot(w, vec2(-0.51, 0.86)) * 2.1); vec3 c = cell(w * 0.11, o), e = cell(w * 0.27 + 9.0, o); float lay = fbm(vec2(w.x * 0.05, w.y * 0.16) + 3.0) * 5.0, st = floor(lay) + smoothstep(0.80, 1.0, fract(lay)); return vec2(st * 0.14 - 0.36 + (c.z - 0.5) * 0.10 + (e.z - 0.5) * 0.07 - (1.0 - smoothstep(0.0, 0.05, c.y)) * 0.08 + rough * 0.07, (e.z - 0.5) * 1.1 + (c.z - 0.5) * 0.7 + rough * 0.6 + lift - burnt - (1.0 - smoothstep(0.0, 0.05, c.y)) * 0.8); } //셰일: 켜켜이 벗겨진 얇은 판
    if(abs(style - 3.0) < 0.5){ vec2 a = pebbles(p, 0.36, 0.30 + light), b = pebbles(p + 7.0, 0.70, 0.55), c = pebbles(p + 29.0, 1.35, 0.6); float s = max(max(a.x * 0.40, b.x * 0.24), c.x * 0.12); return vec2(s - 0.16 + rough * 0.14 + big * 0.25, s > 0.02 ? (a.x * 0.40 >= s ? 0.55 + 0.6 * a.y : b.y * 0.9 - 0.25) : -0.5 + rough); } //자갈밭
    //돌바닥: 기울기와 높이가 저마다 다른 암반 조각, 군데군데 메워진 틈, 낮은 곳에 모인 자갈
    vec2 w = p + warp(p, 0.16) * 4.2 + warp(p, 0.7) * 0.7, q; vec3 c = cell(w * 0.105, q), e = cell(w * 0.29 + 3.0, o); float open = smoothstep(0.34, 0.60, fbm(p * 0.07 + 13.0)), fine = smoothstep(0.50, 0.66, fbm(p * 0.09 + 41.0)), vein = 0.0;
    if(abs(style - 4.0) < 0.5){ float x = dot(p + warp(p, 0.10) * 13.0 + warp(p, 0.35) * 2.6, vec2(0.62, 0.785)) / 3.6; x = abs(fract(x) - 0.5) * 2.0; vein = smoothstep(1.0 - light * 1.15 - 0.12, 1.0 - light * 1.15 + 0.12, x); } //띠무늬: 원본의 줄이 차지하는 만큼
    float slab = (c.z - 0.5) * 0.24 + dot(q, vec2(fract(c.z * 7.0) - 0.5, fract(c.z * 17.0) - 0.5)) * 0.32, pits = 1.0 - abs(fbm(p * 0.62 + warp(p, 0.8)) * 2.0 - 1.0), gap = (1.0 - smoothstep(0.0, 0.055, c.y)) * open, thin = (1.0 - smoothstep(0.0, 0.075, e.y)) * fine * 0.55;
    float h = slab * smoothstep(0.0, 0.10, c.y) + big * 0.20 - pits * pits * 0.10 + rough * 0.13 - gap * 0.26 - thin * 0.12 + vein * 0.05, low = smoothstep(0.05, -0.16, h); vec2 g = pebbles(p, 0.62, style > 3.5 ? 0.05 : 0.10 + low * 0.42 + light * 0.5), j = pebbles(p + 11.0, 1.25, 0.08 + low * 0.55); float s = max(g.x * 0.26, j.x * 0.12);
    return vec2(h + s - burnt * 0.05, s > 0.02 ? 0.45 + 0.7 * g.y : clamp((c.z - 0.5) * 0.7 + rough * 1.1 + big * 0.8 + lift, -0.6, 0.6) + vein * 0.9 - max(gap, thin) * 1.3 - burnt * 1.2);
}
vec4 tileAt(vec2 t){ return texture2D(u_mat, (t + 0.5) * u_tile); }
float seg(vec3 c, vec3 b, vec4 l, float f, inout float e){ if(l.a <= 0.0) return 0.0; vec3 w = l.rgb * f - b, o = c - b; float s = clamp(dot(o, w) / dot(w, w), 0.0, 1.2), r = length(o - w * s); if(r < e){ e = r; return s; } return 0.0; }
void main(){
    ivec2 px = ivec2(gl_FragCoord.xy + u_off);
    if(u_pass < 0.5){
        vec2 uv = gl_FragCoord.xy * u_inv, p = u_org + gl_FragCoord.xy * u_dot, t = floor((p + 4.0) / 8.0); vec4 own = tileAt(t); int m = int(own.r * 255.0 + 0.5), id = int(own.g * 255.0 + 0.5);
        if(m == 0 && own.b > 0.5){ //물가: 가까운 땅의 재질을 이어 깐다. 물 밖으로 드러난 자리에서 타일의 모서리가 보이지 않게 한다
            float near = 99.0; for(int i = 0; i < 9; i++){ vec2 k = t + vec2(float(i % 3 - 1), float(i / 3 - 1)); vec4 q = tileAt(k); if(q.r < 0.001 || abs(q.r * 255.0 - 11.0) < 0.5) continue; float d = length(max(abs(p - k * 8.0) - 4.0, 0.0)); if(d < near){ near = d; own = q; } } own.b = 0.0; m = int(own.r * 255.0 + 0.5);
        }
        if(m == 0){ gl_FragColor = vec4(pack(0.36), 0.5, 0.0); return; }
        if(m == 11){ float s = 0.0; for(int i = 0; i < 9; i++){ vec2 o = vec2(float(i % 3 - 1), float(i / 3 - 1)) * 0.22 * u_inv / u_dot; vec3 c = textureLod(u_tex, uv + o, 0.0).rgb; vec4 b = texelFetch(u_pal, ivec2(id, 0), 0); float e = length(c - b.rgb), k = seg(c, b.rgb, texelFetch(u_pal, ivec2(id, 1), 0), 1.0, e), d = seg(c, b.rgb, texelFetch(u_pal, ivec2(id, 2), 0), 1.0, e); s += d > 0.0 ? -d : k; } gl_FragColor = vec4(pack(s / 9.0 * 0.12 + 0.1), 0.5, float(id) / 255.0); return; }
        //경계: 둘레 아홉 칸에서 재질마다 차지하는 몫을 부드럽게 더해 큰 쪽을 고르므로 네모 모서리가 둥글어진다. 몫이 비슷하면 더 높이 솟은 쪽이 남는다
        vec2 z = p + warp(p, 0.13) * 6.0 + warp(p, 0.9) * 1.6; float w1 = 0.0, w2 = 0.0; vec4 a = own, b = own, n[9]; float g_[9];
        for(int i = 0; i < 9; i++){ vec2 k = t + vec2(float(i % 3 - 1), float(i / 3 - 1)), d = z - k * 8.0; n[i] = tileAt(k); int kind = int(n[i].r * 255.0 + 0.5); g_[i] = kind == 0 || kind == 11 ? 0.0 : exp(-dot(d, d) / 22.0); }
        for(int i = 0; i < 9; i++){ if(g_[i] <= 0.0) continue; float w = 0.0; for(int j = 0; j < 9; j++) if(n[j].g == n[i].g) w += g_[j]; if(w > w1){ if(n[i].g != a.g){ w2 = w1; b = a; } a = n[i]; w1 = w; }else if(n[i].g != a.g && w > w2){ w2 = w; b = n[i]; } }
        int ia = int(a.g * 255.0 + 0.5), ib = int(b.g * 255.0 + 0.5); vec2 f = form(int(a.r * 255.0 + 0.5), p, texelFetch(u_pal, ivec2(ia, 1), 0).a, texelFetch(u_pal, ivec2(ia, 2), 0).a, texelFetch(u_pal, ivec2(ia, 3), 0).g * 255.0); id = ia; float lead = w2 > 0.0 ? log(w1 / w2) : 9.0;
        if(ib != ia && lead < 1.6){ vec2 g = form(int(b.r * 255.0 + 0.5), p, texelFetch(u_pal, ivec2(ib, 1), 0).a, texelFetch(u_pal, ivec2(ib, 2), 0).a, texelFetch(u_pal, ivec2(ib, 3), 0).g * 255.0); float k = lead * 0.7 + (f.x - g.x) * 2.0 + 3.0 * smoothstep(0.8, 1.6, lead); f.x = mix(g.x, f.x, smoothstep(-0.35, 0.35, k)); if(k + (hash(floor(p * 5.0)) - 0.5) * 0.35 < 0.0){ f.y = g.y; id = ib; } }
        vec4 mark = textureLod(u_mark, uv, 0.0); if(mark.a > 0.02){ //덧그림: 광석은 솟은 덩이, 그 밖의 것(분출구, 자갈 등)은 밝기만큼 얕게
            if(texture2D(u_mat, (t + 0.5) * u_tile).b > 0.5){ float s = 0.0; for(int i = 0; i < 13; i++){ float r = i == 0 ? 0.0 : i < 7 ? 0.30 : 0.60, w = float(i) * 1.0472 + (i < 7 ? 0.0 : 0.52); s += smoothstep(0.45, 0.75, textureLod(u_mark, uv + vec2(cos(w), sin(w)) * r * u_inv / u_dot, 0.0).a); } float on = smoothstep(0.45, 0.80, mark.a); f.x = mix(f.x, max(f.x * 0.4, 0.0) + 0.34 * sqrt(smoothstep(0.25, 1.0, s / 13.0)) * (0.75 + 0.5 * noise(p * 0.9, 0.0)), on); }
            else f.x = mix(f.x, (dot(mark.rgb / mark.a, vec3(0.3, 0.59, 0.11)) - dot(texelFetch(u_pal, ivec2(id, 0), 0).rgb, vec3(0.3, 0.59, 0.11))) * 0.9, mark.a);
        }
        gl_FragColor = vec4(pack(f.x), clamp(f.y * 0.4 + 0.5, 0.0, 1.0), float(id) / 255.0); return;
    }
    vec4 q = texelFetch(u_was, px, 0); int id = int(q.a * 255.0 + 0.5); vec4 b = texelFetch(u_pal, ivec2(id, 0), 0); float kind = texelFetch(u_pal, ivec2(id, 3), 0).r * 255.0;
    if(u_pass < 1.5){
        vec2 uv = (gl_FragCoord.xy + u_off) * u_inv; vec3 c = textureLod(u_tex, uv, 0.0).rgb; vec4 mark = textureLod(u_mark, uv, 0.0); if(kind < 0.5 || kind > 10.5 && kind < 11.5){ gl_FragColor = vec4(c, 1.0); return; }
        float t = (q.b - 0.5) * 2.5; vec4 l = texelFetch(u_pal, ivec2(id, 1), 0), d = texelFetch(u_pal, ivec2(id, 2), 0); vec3 up = l.a > 0.0 ? l.rgb : b.rgb * 1.10, down = d.a > 0.0 ? d.rgb : b.rgb * 0.72;
        c = t > 0.0 ? mix(b.rgb, up, min(t, 1.15)) : mix(b.rgb, down, min(-t, 1.0)); if(kind > 9.5 && kind < 10.5 && t > 0.0) c = mix(b.rgb, mix(l.rgb * vec3(0.72, 0.34, 0.25), min(l.rgb * vec3(1.05, 1.30, 1.15), 1.0), smoothstep(0.45, 1.15, t)), smoothstep(0.0, 0.40, t)); //식은 가장자리는 검붉고 속은 노랗다
        gl_FragColor = vec4(clamp(c * (1.0 - mark.a) + mark.rgb, 0.0, 1.0), 1.0); return;
    }
    vec2 g = vec2(unpack(texelFetch(u_was, px + ivec2(1, 0), 0).rg) - unpack(texelFetch(u_was, px - ivec2(1, 0), 0).rg), unpack(texelFetch(u_was, px + ivec2(0, 1), 0).rg) - unpack(texelFetch(u_was, px - ivec2(0, 1), 0).rg)) / (2.0 * u_dot);
    gl_FragColor = vec4(clamp(unpack(q.rg) / 1.6 + 0.5, 0.0, 1.0), clamp(g * 0.25 + 0.5, 0.0, 1.0), kind / 255.0);
}
