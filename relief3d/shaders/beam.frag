//광선. 눈에서 나간 선이 광선의 축에 가장 가까이 지나는 거리를 재므로 어느 쪽에서 보아도 둥글다
//구성: 하얀 심, 흐르는 잡음으로 일렁이는 색 띠, 둘레의 번짐, 시작점의 섬광. 광석을 캐는 광선은 닿은 자리의 그을음과 녹은 빛, 별 모양 섬광, 둘레에 비치는 빛을 더하고, 강화되면 감기는 줄과 퍼지는 고리를 더한다. 불티와 알갱이는 spark.frag가 그린다
//v_a: 시작점과 색 띠의 반지름, v_b: 끝점과 흰 심의 반지름, v_c: 옅은 테두리의 반지름과 투명도, 끝 공의 반지름, 씨앗, v_ore: 광석의 색과 종류(0 전력선과 수리 광선, 0.5 채광, 1 강화된 채광), v_x v_y: 광선의 방향과 길이, 그에 수직인 방향
uniform sampler2D u_zbuf; uniform sampler2D u_back; uniform sampler3D u_noise; uniform vec4 u_lens; uniform vec3 u_front; uniform float u_glow; uniform float u_pix; uniform float u_dark; uniform float u_clock; uniform float u_bend;
flat varying vec4 v_a; flat varying vec4 v_b; flat varying vec4 v_c; flat varying vec4 v_col; flat varying vec3 v_core; flat varying vec4 v_ore; flat varying vec4 v_x; flat varying vec3 v_y;
float chance(float a){ return fract(sin(a * 91.345) * 47453.5453); }
vec4 fuzz(vec3 p){ return textureLod(u_noise, p, 0.0); }
vec4 over(vec4 under, vec3 c, float a){ return vec4(c * a + under.rgb * (1.0 - a), a + under.a * (1.0 - a)); }
float bell(float a){ return exp(-a * a); }
//눈에서 나간 선이 선분 A(방향 x, 길이 L)에 가장 가까이 지나는 곳. x: 거리, y: 선분에서의 자리, z: 눈까지의 거리. q: 가장 가까운 두 점의 차이
vec3 pass(vec3 d, vec3 A, vec3 x, float L, out vec3 q){ vec3 w = u_eye - A; float b = dot(d, x), e = dot(x, w), dd = dot(d, w), s = clamp((e - dd * b) / max(1.0 - b * b, 0.0004), 0.0, L), t = s * b - dd; q = w + d * t - x * s; return vec3(length(q), s, t); }
//세기를 색으로: 옅은 곳은 짙은 띠 색, 셀수록 띠 색을 지나 하얗게 달아오른다
vec3 heat(float I, vec3 band, vec3 core){ return mix(mix(pow(band, vec3(2.0)) * 0.9, band, smoothstep(0.0, 0.55, I)), core, smoothstep(0.70, 1.22, I)); }
//달군 쇠의 색: 검붉은 색에서 주황, 노랑을 지나 하얗게
vec3 molten(float T){ return mix(mix(mix(vec3(0.45, 0.05, 0.01), vec3(1.0, 0.38, 0.05), smoothstep(0.08, 0.42, T)), vec3(1.0, 0.85, 0.42), smoothstep(0.38, 0.78, T)), vec3(1.0, 1.0, 0.97), smoothstep(0.74, 1.05, T)); }
void main(){
    vec3 d = normalize(v_world - u_eye), A = v_a.xyz, B = v_b.xyz, x = v_x.xyz, y = v_y, zz = cross(x, y); float L = v_x.w, r2 = v_a.w, r1 = v_b.w, r3 = v_c.x, cap = v_c.z, seed = v_c.w, T = u_clock; bool hot = v_ore.a > 0.25, strong = v_ore.a > 0.75; float amp = hot ? 1.0 : 0.55;
    vec2 at = gl_FragCoord.xy * u_lens.zw; float z = texture2D(u_zbuf, at).r, wall = u_lens.x * u_lens.y / (u_lens.y - z * (u_lens.y - u_lens.x)) / dot(d, u_front); vec3 band = v_col.rgb, core = v_core, ore = v_ore.rgb, q; vec3 n = pass(d, A, x, L, q);
    float rho = n.x, s = n.y, t = n.z, px = u_pix * max(t, 0.0), sn = sqrt(max(1.0 - dot(d, x) * dot(d, x), 0.0)), thick = min(1.0 / max(sn, 0.3), 2.0), seen = clamp((wall - t) / max(r2, px) + 0.5, 0.0, 1.0) * step(0.0, t), flick = hot ? 0.84 + 0.32 * chance(floor(T * 26.0) + seed * 13.0) : 1.0; vec4 c = vec4(0.0);
    vec3 wb = B - u_eye; float tb = dot(wb, d), qb = length(wb - d * tb), nearB = clamp((wall - tb) / cap + 0.9, 0.0, 1.0) * step(0.0, tb);
    if(u_bend > 0.5){ //열로 흔들리는 뒤쪽 풍경만 먼저 그린다
        if(!hot) discard; float warm = (bell(rho / (r3 * 1.3)) * 0.40 * seen * smoothstep(0.0, 6.0, s) + exp(-qb * 0.24) * nearB) * v_col.a; float least = clamp(px * 0.44, 0.03, 0.4); if(warm < least) discard; warm -= least; /* 0.3점도 흔들리지 않는 곳은 건너뛴다 */ vec4 w = fuzz((u_eye + d * min(t, wall)) * 0.13 - vec3(0.0, 0.0, T * 0.9)); gl_FragColor = vec4(texture2D(u_back, at + (w.gb - 0.5) * warm * 1.7 / max(px, 0.02) * u_lens.zw).rgb, 1.0); return;
    }
    vec3 wa = A - u_eye; float ta = dot(wa, d), qa = length(wa - d * ta); bool close = rho < max(max(r3 * (hot ? 2.6 : 1.5), r2 * 3.2), px * 2.6), start = qa < cap * 2.4; if(!hot && !close && !start && qb > cap * 2.4) discard; //광선에서 먼 화면 점은 잡음을 읽기 전에 끝낸다
    vec3 back = hot && u_glow < 0.5 ? min(texture2D(u_back, at).rgb, vec3(1.0)) : vec3(0.0); //광선 뒤의 그림
    if(hot && z < 0.99999){ //닿은 자리와 둘레의 표면
        vec3 P = u_eye + d * wall, N = cross(dFdx(P), dFdy(P)); N /= max(length(N), 1e-9); N *= -sign(dot(N, d) + 1e-6); float g = distance(P, B), k = strong ? 1.3 : 1.0;
        if(g < 11.0){
            vec4 m = fuzz(P * 0.16 + vec3(0.0, 0.0, T * 0.06)), e = fuzz(P * 0.31 + vec3(seed, 0.0, T * 0.21)); float crack = pow(clamp(1.0 - abs(m.b - 0.5) * 5.2, 0.0, 1.0), 2.0);
            float burn = bell(g / (3.7 * k) * (0.75 + 0.5 * m.r)) * (1.0 - smoothstep(6.0, 10.5, g)), hotness = bell(g / (1.75 * k)) * (0.86 + 0.9 * (e.g - 0.5)) + crack * bell(g / (3.3 * k)) * (0.62 + 0.8 * (e.b - 0.5)); hotness *= 0.90 + 0.10 * flick;
            c = over(c, vec3(0.030, 0.022, 0.016), burn * 0.72); c = over(c, mix(molten(hotness), ore, 0.34 * (1.0 - smoothstep(0.45, 0.9, hotness))), smoothstep(0.10, 0.46, hotness));
            if(strong) for(int i = 0; i < 2; i++){ float ph = fract(T * 0.95 + seed + float(i) * 0.5), w = (g + (m.g - 0.5) * 2.4 - ph * 8.0) / 0.42; c.rgb += mix(band, vec3(1.0), 0.35) * bell(w) * (1.0 - ph) * (1.0 - ph) * 0.60; }
        }
        if(u_glow < 0.5){ //광선과 녹은 자리가 비추는 빛. 표면의 색에 곱하고, 이미 밝은 곳에는 덜 더해 하얗게 날아가지 않게 한다
            vec3 to = A + x * clamp(dot(P - A, x), 0.0, L) + N * 1.2 - P, lb = B + N * 1.6 - x * 1.5 - P; float r = length(to), rb = length(lb), lam = max(dot(N, to / max(r, 1e-3)), 0.0), lam2 = max(dot(N, lb / max(rb, 1e-3)), 0.0);
            vec3 light = band * exp(-r * 0.20) * (0.45 + 0.55 * lam) * (1.0 - smoothstep(8.0, 13.5, r)) + mix(ore, vec3(1.0, 0.70, 0.38), 0.60) * exp(-rb * 0.20) * (0.40 + 0.60 * lam2) * (1.0 - smoothstep(8.0, 13.5, rb)) * 1.6; c.rgb += (1.0 - back) * (1.0 - exp(-light * (0.06 + 1.7 * back) * flick));
        }
    }
    vec4 front = vec4(0.0);
    if(strong){ //감겨 오르는 줄. 뒤로 도는 것은 광선 밑에, 앞으로 도는 것은 위에 그린다
        vec3 side = normalize(cross(x, d)); float across = dot(q, side), al = atan(dot(side, zz), dot(side, y)), ends = smoothstep(0.0, 4.0, s) * smoothstep(0.0, 3.0, L - s);
        if(abs(across) < r2 * 3.2) for(int i = 0; i < 3; i++){
            float f = float(i), turn = i < 2 ? 0.40 : -0.62, R = r2 * (i < 2 ? 1.75 : 1.35), a = s * turn + T * (i < 2 ? 9.0 : -13.0) + f * 3.14159265 + seed * 6.0 - al; vec4 w = fuzz(vec3(s * 0.035 + T * 0.55, f * 0.37 + seed, T * 0.20)); R *= 1.0 + (w.g - 0.5) * 1.1; a += (w.b - 0.5) * 2.2;
            float slope = R * turn * sin(a) / max(sn, 0.35), dist = abs(across - R * cos(a)) / sqrt(1.0 + slope * slope), wide = max(r1 * (i < 2 ? 0.30 : 0.20), px * 0.7), lit = smoothstep(0.34, 0.58, w.a) * ends * seen, I = bell(dist / wide) * lit, haze = bell(dist / (wide * 3.6)) * lit * 0.30; vec3 h = mix(band, vec3(1.0), 0.70 * I) * I + band * haze; float near = smoothstep(-0.45, 0.45, sin(a)); front += vec4(h, I * 0.8) * near; c = c * (1.0 - I * 0.5 * (1.0 - near)) + vec4(h * 0.60, I * 0.3) * (1.0 - near);
        }
    }
    //몸통: 앞쪽 겉면의 자리에서 잡음을 읽어, 무늬가 광선을 감싸고 흐른다
    if(close){
        float fine = smoothstep(0.7, 1.4, r2 / px); vec4 n1 = vec4(0.5), n2 = vec4(0.5); //띠가 화면 한 점보다 가늘면 무늬가 보이지 않으므로 읽지 않는다
        if(fine > 0.0){ float speed = hot ? 21.0 : 7.0, deep = sqrt(max(r2 * r2 - rho * rho, 0.0)) / max(sn, 0.35); vec3 f = u_eye + d * (t - deep) - A; vec2 o = vec2(dot(f, y), dot(f, zz)) / r2; float sf = dot(f, x); n1 = mix(n1, fuzz(vec3(o * 0.11 + seed * 3.7, (sf - T * speed) * 0.052)), fine); n2 = mix(n2, fuzz(vec3(o * 0.19 + seed * 1.3 + 0.5, (sf - T * speed * 1.7) * 0.105)), fine); }
        float throb = 1.0 + amp * (0.05 * sin(T * 11.0 + seed * 40.0) + 0.07 * (chance(floor(T * 30.0) + seed * 9.0) - 0.5)), w1 = max(r1 * 0.95 * throb * (1.0 + (n1.b - 0.5) * 0.8 * amp), px * 0.7), w2 = max(r2 * 0.90 * throb * (1.0 + (n1.g - 0.5) * 1.5 * amp), px);
        float I = bell(rho / w1) * 1.05 * min(r1 / (px * 0.6 + 1e-4), 1.0) + bell(rho / w2) * ((strong ? 0.50 : 0.56) + 1.2 * amp * (n2.g - 0.5)) * min(r2 / (px * 0.7 + 1e-4), 1.0) + smoothstep(0.55, 0.85, n2.b) * bell(rho / (r2 * 1.5)) * 0.34 * amp; I *= mix(1.0, thick, 0.25) * seen;
        c.rgb += band * (exp(-rho / (r3 * 0.42)) * 0.34 + v_c.y * 0.5 * bell(rho / (r3 * 0.8))) * (1.0 - smoothstep(r3 * 0.7, r3 * (hot ? 2.6 : 1.5), rho)) * thick * seen; c = over(c, heat(I, band, core), clamp(I * 1.35, 0.0, 1.0));
    }
    c = vec4(front.rgb + c.rgb * (1.0 - clamp(front.a, 0.0, 1.0)), max(c.a, front.a));
    //시작점의 섬광: 잡음으로 갉아 낸 둥근 빛
    if(start){ float na = fuzz((u_eye + d * ta - A) * (0.16 / cap) + vec3(0.0, 0.0, T * 0.8 + seed)).g, Ia = (bell(qa / (cap * (strong ? 0.34 : 0.42))) * 1.10 + bell(qa / (cap * 0.85)) * (0.30 + 2.4 * amp * (na - 0.5))) * clamp((wall - ta) / cap + 0.9, 0.0, 1.0) * step(0.0, ta); c = over(c, heat(Ia, band, core), clamp(Ia * 1.2, 0.0, 1.0)); }
    if(!hot){ float Ib = (bell(qb / (cap * 0.62)) * 1.1 + bell(qb / (cap * 0.95)) * 0.30) * nearB; c = over(c, heat(Ib, band, core), clamp(Ib * 1.2, 0.0, 1.0)); }
    else if(qb < 13.5){
        vec3 e = u_eye + d * tb - B, u = normalize(cross(d, vec3(0.0, 0.0, 1.0)) + vec3(1e-5)), v = cross(u, d); vec2 dir = vec2(dot(e, u), dot(e, v)) / max(qb, 1e-3); //별 모양 섬광: 살마다 길이가 다르고 쉼 없이 바뀐다
        float ray = pow(clamp((fuzz(vec3(dir * 0.62 + seed, floor(T * 22.0) * 0.137)).g - 0.42) * 2.6, 0.0, 1.0), 2.0), reach = cap * (0.42 + (strong ? 2.6 : 1.9) * ray), star = exp(-qb / reach * 1.9) * (1.0 - smoothstep(7.0, 13.0, qb)) * flick * nearB, Ib = star * 0.7 + bell(qb / (cap * 0.50 * flick)) * 1.2 * nearB; vec3 hue = mix(band, vec3(1.0, 0.80, 0.50), 0.4); c.rgb += mix(hue, vec3(1.0), 0.35) * star * 0.85 * (1.0 - 0.6 * back); c = over(c, heat(Ib, hue, vec3(1.0)), smoothstep(0.35, 0.95, Ib));
    }
    float keep = v_col.a * (1.0 - smoothstep(0.72, 1.0, distance((A + x * s).xy, u_eye.xy) / u_fog.w)); if(u_dark > 0.5) keep *= 1.0 - veilAt((A + x * s).xy).a; c *= keep;
    if(u_glow > 0.5){ if(max(max(c.r, c.g), c.b) < 0.004) discard; gl_FragColor = vec4(min(c.rgb, vec3(1.4)) * (strong ? 0.13 : 0.20), 0.0); return; }
    if(max(max(c.r, c.g), max(c.b, c.a)) < 0.004) discard; gl_FragColor = c;
}
