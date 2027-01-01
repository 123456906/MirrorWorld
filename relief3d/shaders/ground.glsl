//바닥 재질. 현실의 바닥을 본떠 미리 구운 높이와 색(lay.frag)에 빛과 그늘을 입힌다
//번호: 0 없음, 1 모래, 2 풀, 3 돌, 4 눈, 5 얼음, 6 흙, 7 진흙, 8 소금, 9 이끼, 10 달아오른 돌, 11 금속판, 13 분화구
uniform sampler2D u_mat; uniform vec2 u_tile; uniform float u_fine; uniform sampler2D u_relief; uniform sampler2D u_tint; uniform vec4 u_ready; uniform float u_span; //u_ready: 구워 둔 네모, u_span: 구운 그림 한 장이 덮는 폭의 역수(그 너머는 되풀이해 쓴다)
float g_fw;
float keep(float f){ return 1.0 - smoothstep(0.22, 0.55, f * g_fw); } //화면 한 점보다 잔 무늬는 뺀다(멀리서 어른거리지 않게)
vec3 octave(vec2 p, vec2 s, float e){ vec3 n = noised(p * s); n.yz *= s * dull(e * s); return n; }
vec2 grit(vec2 p, float f, float e){ float k = keep(f); return k > 0.0 ? octave(p, vec2(f), e).yz * k : vec2(0.0); }
//재질의 잔결(기울기만). 얼룩의 모양을 가리지 않을 만큼만 준다
vec2 grain(vec2 p, int m, float e){
    if(m == 1) return grit(p, 5.5, e) * 0.012 + grit(p, 11.0, e) * 0.010;
    if(m == 2 || m == 9) return grit(p, 1.9, e) * 0.05 + grit(p, 5.0, e) * 0.022;
    if(m == 4) return grit(p, 0.7, e) * 0.10 + grit(p, 7.0, e) * 0.006;
    if(m == 5) return grit(p, 0.5, e) * 0.05;
    if(m == 8) return grit(p, 2.4, e) * 0.02 + grit(p, 8.0, e) * 0.008;
    if(m == 11) return vec2(0.0);
    if(m == 7) return grit(p, 1.1, e) * 0.02; //젖어 매끈하다
    return grit(p, 1.1, e) * 0.05 + grit(p, 2.9, e) * 0.03 + grit(p, 6.5, e) * 0.014;
}
float lum(vec3 c){ return dot(c, vec3(0.3, 0.59, 0.11)); }
vec2 warped(vec2 p){ return (vec2(noise(p * 0.22, 0.0), noise(p * 0.22 + 9.0, 0.0)) - 0.5) * 5.0; }
float highAt(vec2 uv, float l){ return (textureLod(u_relief, uv, l).r - 0.5) * 1.6; }
//t: 위에서 본 바닥 그림. slope: 지면의 기울기. 반환: 빛까지 계산한 색(감마 공간)
vec3 terrain(sampler2D t, vec3 pos, vec2 slope, vec3 sun, float s, float wet){
    vec2 p = pos.xy, uv = (p - u_area.xy) * u_area.z, dx = dFdx(p), dy = dFdy(p); vec3 shade = mix(vec3(0.52, 0.53, 0.64), vec3(1.0), s); if(u_fine < 0.1) return textureGrad(t, uv, dx * u_area.z, dy * u_area.z).rgb * shade;
    vec2 q = p * u_span, near = min(p - u_ready.xy, u_ready.zw - p); float in_ = clamp(min(near.x, near.y) / 40.0, 0.0, 1.0); vec3 c = vec3(0.0); int m = int(texture2D(u_mat, (floor((p + 4.0) / 8.0) + 0.5) * u_tile).r * 255.0 + 0.5);
    if(in_ < 1.0){ if(m == 0 || m == 11) c = textureGrad(t, uv, dx * u_area.z, dy * u_area.z).rgb; else{ vec2 o = floor((p + warped(p) + 4.0) / 8.0) * 8.0; float l = log2(4.0 * float(textureSize(t, 0).x) * u_area.z); for(int i = 0; i < 4; i++) c += textureLod(t, (o + vec2(float(i % 2) - 0.5, float(i / 2) - 0.5) * 3.6 - u_area.xy) * u_area.z, l).rgb * 0.25; } } //굽지 않은 먼 곳: 원본 한 칸의 평균색. 무늬는 되풀이가 드러나므로 쓰지 않는다
    ivec2 big = textureSize(u_relief, 0); if(in_ > 0.0) m = int(texelFetch(u_relief, clamp(ivec2(fract(q) * vec2(big)), ivec2(0), big - 1), 0).a * 255.0 + 0.5); if(m == 0) return textureGrad(t, uv, dx * u_area.z, dy * u_area.z).rgb * shade;
    g_fw = max(length(dx), length(dy)) * u_fine; float tx = float(big.x) * u_span, far = 1.0 - (1.0 - smoothstep(0.5, 2.0, g_fw)) * in_, e = max(0.055, g_fw * 0.8), cav = 0.0, sh = 0.0; vec2 g = vec2(0.0); if(in_ > 0.0) c = mix(c, textureGrad(u_tint, q, dx * u_span, dy * u_span).rgb, in_); vec3 raw = c;
    if(far < 0.995){
        vec4 r = textureGrad(u_relief, q, dx * u_span, dy * u_span); float l = max(log2(g_fw * tx), 0.0), h = (r.r - 0.5) * 1.6; g = (r.gb - 0.5) * 4.0 + grain(p, m, e) * 1.6;
        cav = h - highAt(q, max(log2(1.5 * tx), 0.0)); //둘레보다 얼마나 낮은지
        vec2 d = sun.xy / sun.z * u_span; for(int i = 1; i <= 3; i++){ float k = 0.10 * float(i) * float(i); sh = max(sh, highAt(q + d * k, l) - h - k); } //해 쪽에 솟은 것이 드리우는 그늘
        g *= 1.0 - far; cav *= 1.0 - far; sh = smoothstep(0.0, 0.16, sh) * (1.0 - far);
    }
    vec3 n = normalize(vec3(-g - slope, 1.0)), v = normalize(u_eye - pos); float nl = max(dot(n, sun), 0.0) / sun.z, a = noise(p * 0.045, 0.0) + noise(p * 0.13 + 5.0, 0.0) * 0.6 - 0.8;
    float gr = 0.0, fine = keep(6.0); if(m == 1) gr = (hash(floor(p * 9.0)) - 0.5) * 0.09 * keep(9.0); else if(m != 11 && m != 5 && fine > 0.0) gr = (noise(p * 6.0, 0.0) - 0.5) * 0.10 * fine; //멀어서 뺄 무늬는 계산하지 않는다
    if(m == 2){ float k = keep(5.0); if(k > 0.0) gr += ((noise(vec2(p.x * 5.2 + p.y * 3.0, p.y * 2.6 - p.x * 1.5) + noise(p * 0.7, 0.0) * 3.0, 0.0) - 0.5) * 0.26) * k; } else if(m == 9 && keep(3.2) > 0.0) gr += (noise(p * 3.2, 0.0) - 0.5) * 0.24 * keep(3.2); //풀과 이끼의 결
    c *= 1.0 + a * (m == 11 ? 0.03 : m == 4 || m == 8 ? 0.05 : 0.10) + gr;
    float ao = clamp(1.0 + min(cav, 0.0) * (m == 1 || m == 4 ? 1.1 : m == 11 ? 0.8 : 2.6), 0.35, 1.0); if(m == 4) c = mix(c, c * vec3(0.86, 0.93, 1.03), clamp(-cav * 5.0, 0.0, 1.0)); //눈의 파인 곳은 푸르다
    vec3 o = c * ao * mix(vec3(0.52, 0.53, 0.64) * (0.86 + 0.14 * n.z), vec3(clamp(0.36 + 0.64 * nl * (1.0 - 0.75 * sh), 0.30, 1.40)), s);
    //윤기: 얼음, 젖은 진흙, 금속, 눈의 반짝임
    float gloss = m == 5 ? 1.0 : m == 7 ? 0.95 : m == 11 ? 0.75 : wet * 0.25; float nv = max(dot(n, v), 0.03), nh = max(dot(n, normalize(sun + v)), 0.0);
    if(gloss > 0.01){ vec3 rr = reflect(-v, n); rr.z = abs(rr.z); float F = m == 11 ? 0.22 : 0.05 + 0.75 * pow(1.0 - nv, 5.0); o += (sky(rr, m == 11 ? 0.45 : 0.18) * F * (m == 11 ? c * 1.6 : vec3(1.0)) * 0.55 + vec3(1.0, 0.96, 0.88) * pow(nh, m == 11 ? 40.0 : 150.0) * s * 0.55) * gloss; }
    if(m == 1 && s > 0.0 && keep(6.5) > 0.0){ vec2 q = p * 6.5, i = floor(q); vec3 f = normalize(vec3(hash(i) - 0.5, hash(i + 7.7) - 0.5, 0.55)); o += step(0.86, hash(i + 3.1)) * pow(max(dot(f, normalize(sun + v)), 0.0), 90.0) * smoothstep(0.45, 0.10, length(q - i - 0.5)) * s * keep(6.5) * 0.45; } //알갱이마다 다른 쪽을 보는 반짝임
    if((m == 4 || m == 8) && s > 0.0 && keep(3.4) > 0.0){ vec2 q = p * 3.4; float sp = hash(floor(q)), tw = step(0.985, fract(sp * 7.0 + dot(v.xy, vec2(3.1, 2.3)) * 1.5)) * step(0.55, sp) * smoothstep(0.42, 0.05, length(fract(q) - 0.5)); o += tw * s * keep(3.4) * 0.55; }
    if(m == 10){ float hot = smoothstep(0.10, 0.32, c.r - c.b) * smoothstep(0.35, 0.60, c.r); vec2 q = p * 0.3; float f = noise(q + vec2(u_time * 0.10, -u_time * 0.07), 0.0) * 0.6 + noise(q * 2.3 - u_time * 0.08, 0.0) * 0.4; o = mix(o, raw * (0.80 + 0.55 * f), hot); }
    return o;
}
