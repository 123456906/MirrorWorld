//공격 레이저. 눈에서 나간 선이 광선의 축에 가장 가까이 지나는 거리를 재므로 어느 쪽에서 보아도 둥글다
//쏘고 사라지는 광선: 하얀 심, 흐르는 색 띠, 감기는 전기 줄기, 퍼지는 고리, 시작점의 가시와 빛 덩이. 이어지는 광선: 앞으로 쏟아지는 흐름(pour)과 튀어 나가는 방울. 둘 다 둘레의 표면을 비춘다
//FLOW: 이어지는 광선용. 한 셰이더에 함께 두면 짧은 광선까지 느려져서 둘로 나눈다(Rays.java)
//v_a: 시작점과 바깥 반지름 R, v_b: 끝점과 뾰족한 끝의 길이, v_c: 심과 색 띠의 비율, 가시의 길이와 반폭, v_d: 뒤쪽 길이, 씨앗, 지난 정도(이어지는 광선은 -1), 가시 각도의 cos, v_x v_y: 광선의 방향과 길이, 그에 수직인 수평 방향
uniform sampler2D u_zbuf; uniform sampler3D u_noise; uniform vec4 u_lens; uniform vec3 u_front; uniform float u_glow; uniform float u_pix; uniform float u_dark; uniform float u_clock;
flat varying vec4 v_a; flat varying vec4 v_b; flat varying vec4 v_c; flat varying vec4 v_d; flat varying vec4 v_out; flat varying vec4 v_band; flat varying vec3 v_core; flat varying vec4 v_x; flat varying vec3 v_y;
float chance(float a){ return fract(sin(a * 91.345) * 47453.5453); }
vec4 fuzz(vec3 p){ return textureLod(u_noise, p, 0.0); }
vec4 over(vec4 under, vec3 c, float a){ return vec4(c * a + under.rgb * (1.0 - a), a + under.a * (1.0 - a)); }
float bell(float a){ return exp(-a * a); }
//눈에서 나간 선이 선분 A(방향 x, 길이 L)에 가장 가까이 지나는 곳. x: 거리, y: 선분에서의 자리, z: 눈까지의 거리
vec3 pass(vec3 d, vec3 A, vec3 x, float L, out vec3 q){ vec3 w = u_eye - A; float b = dot(d, x), e = dot(x, w), dd = dot(d, w), s = clamp((e - dd * b) / max(1.0 - b * b, 0.0004), 0.0, L), t = s * b - dd; q = w + d * t - x * s; return vec3(length(q), s, t); }
//s 자리의 굵기(1이 몸통). 쏘고 사라지는 광선은 끝이 곧게 뾰족하고, 이어지는 광선은 앞뒤가 타원이다
float girth(float s, float L, float tip, float back){
    float e = clamp((s - L) / max(tip, 0.01), 0.0, 1.0);
#ifdef FLOW
    return s < 0.0 ? sqrt(max(1.0 - s * s / (back * back + 0.001), 0.0)) : sqrt(1.0 - e * e);
#else
    return s < 0.0 ? 0.0 : 1.0 - e;
#endif
}
float spike(vec3 d, vec3 A, vec3 u, float l, float w, float px, out float t){ vec3 q; vec3 n = pass(d, A, u, l, q); t = n.z; float k = w * (1.0 - n.y / l); return 1.0 - smoothstep(k * 0.55, k * 1.15 + px, n.x); }
#ifdef FLOW
//이어지는 광선(멜트다운 등): 앞으로 쏟아지는 흐름. 속도가 다른 세 겹의 무늬를 서로 어긋나게 흘려 같은 모양이 돌아오지 않게 한다. s: 광선에서의 자리, u: 바깥 반지름에 대한 거리
float surge(float s, float seed, float T){ return (fuzz(vec3(seed, T * 0.11, (s - T * 210.0) * 0.0052)).g - 0.5) * 1.7 + (fuzz(vec3(seed + 0.4, T * 0.17, (s - T * 330.0) * 0.0127)).b - 0.5) * 1.1; }
vec4 pour(vec3 f, vec3 x, vec3 y, vec3 zz, float s, float all, float rho, float R, float rb, float rc, float k, float px, float seed, float T, vec3 hue, vec3 band, vec3 core, float seen){
    vec2 o = vec2(dot(f, y), dot(f, zz)) / R; float sf = dot(f, x), far = clamp(s / all, 0.0, 1.0), sw = surge(s, seed, T), lump = max(1.0 + 0.55 * sw, 0.5), ro = max(R * k * lump * mix(0.92, 1.12, far), px * 0.6), u = rho / ro;
    vec4 a = fuzz(vec3(o * 0.20 + seed * 3.7 + vec2(T * 0.23, T * -0.15), (sf - T * 240.0) * 0.0085)), b = fuzz(vec3(o * 0.46 + seed * 1.3 + vec2(T * -0.19, T * 0.31), (sf - T * 410.0) * 0.0120)), e = fuzz(vec3(o * 0.95 + seed * 5.1, (sf - T * 520.0) * 0.0170)); vec4 c = vec4(0.0);
    float body = a.g * 0.65 + b.b * 0.45, edge = mix(0.20, 0.80, smoothstep(0.25, 1.75, u)) + 0.16 * far * far, flame = smoothstep(edge, edge + 0.16, body) * (1.0 - smoothstep(1.35, 1.80, u)); //바깥으로 갈수록 찢겨 나가는 불길
    c = over(c, mix(hue * 0.80, band, smoothstep(edge + 0.05, edge + 0.30, body)), flame * (0.80 - 0.25 * far) * (1.0 - smoothstep(0.84, 1.0, far)) * seen);
    float fray = smoothstep(0.80, 1.0, far), hold = 1.0 - smoothstep(0.0, 0.22, fray * 0.95 - (body - 0.18)); float hot = 1.0 - 0.42 * far + 0.45 * sw, rm = max(rb * pow(k, 0.7) * lump * (1.0 + (b.g - 0.5) * 1.3), px * 0.6), ri = max(rc * pow(k, 0.6) * (0.75 + 0.55 * hot) * (1.0 + (e.b - 0.5) * 0.9), px * 0.5);
    float I = bell(rho / rm) * (0.72 + 1.9 * (b.b - 0.5)) + bell(rho / ri) * (0.55 + 0.65 * hot); c = over(c, mix(band * (0.85 + 0.35 * b.r), core, smoothstep(0.60, 1.15, I)), clamp(I * 1.25, 0.0, 1.0) * hold * (1.0 - smoothstep(0.93, 1.0, far)) * seen);
    float jet = smoothstep(0.58, 0.76, e.g * 0.6 + b.a * 0.45) * (1.0 - smoothstep(0.55, 1.25, u)); c = over(c, mix(band, core, 0.70), jet * 0.75 * (1.0 - smoothstep(0.84, 0.98, far)) * seen); //앞질러 나가는 가는 물줄기
    c.rgb += band * exp(-rho / (R * 0.55)) * (1.0 - smoothstep(R * 1.1, R * 1.9, rho)) * 0.30 * k * lump * seen; return c;
}
#endif
void main(){
    vec3 d = normalize(v_world - u_eye), A = v_a.xyz, x = v_x.xyz, y = v_y, zz = cross(x, y), q; float L = v_x.w, R = v_a.w, tip = v_b.w, back = v_d.x, seed = v_d.y, age = v_d.z, T = u_clock, rc = R * v_c.x, rb = R * v_c.y; float fin = max(age, 0.0);
    vec2 at = gl_FragCoord.xy * u_lens.zw; float z = texture2D(u_zbuf, at).r, wall = u_lens.x * u_lens.y / (u_lens.y - z * (u_lens.y - u_lens.x)) / dot(d, u_front); vec3 hue = v_out.rgb, band = v_band.rgb, core = v_core;
    float lead = back, all = L + tip; vec3 n = pass(d, A - x * lead, x, all + lead, q); float rho = n.x, s = n.y - lead, t = n.z, px = u_pix * max(t, 0.0), sn = sqrt(max(1.0 - dot(d, x) * dot(d, x), 0.0));
    float ball = R * 2.0; vec3 wa = A - u_eye; float ta = dot(wa, d), qa = length(wa - d * ta); bool near = rho < R * 1.9 + px * 2.0, start = qa < ball * 1.5 + px; float side = v_c.z; bool star = side > 0.5 && qa < side; float reach = R * 3.0 + 4.0, body = R * 3.7 + px;
    vec3 P = u_eye + d * wall, to = A + x * clamp(dot(P - A, x), 0.0, L + tip * 0.5) - P; float r = length(to); bool shine = u_glow < 0.5 && z < 0.99999 && r < reach, far = rho >= body && !start && !star;
    vec3 N = cross(dFdx(P), dFdy(P)); if(far && !shine) discard; //광선에서 먼 화면 점은 무늬를 읽기 전에 끝낸다
    vec2 on = (A + x * clamp(s, 0.0, all)).xy; float keep = v_band.a * (1.0 - smoothstep(0.72, 1.0, distance(on, u_eye.xy) / u_fog.w)); if(u_dark > 0.5) keep *= 1.0 - veilAt(on).a;
    float seen = clamp((wall - t) / max(rb, px) + 0.5, 0.0, 1.0) * step(0.0, t), seenA = clamp((wall - ta) / ball + 0.7, 0.0, 1.0) * step(0.0, ta); vec4 c = vec4(0.0); vec3 light = vec3(0.0);
    if(shine){ //둘레의 표면을 비추는 빛
        N /= max(length(N), 1e-9); N *= -sign(dot(N, d) + 1e-6); float lam = 0.35 + 0.65 * max(dot(N, to / max(r, 0.001)), 0.0); light = band * lam * exp(-r / (R * 1.1 + 3.0)) * (1.0 - smoothstep(reach * 0.5, reach, r)) * 0.55 * (1.0 - fin * 0.7);
#ifdef FLOW
        light *= clamp(1.0 + 0.9 * surge(clamp(dot(P - A, x), 0.0, L), seed, T), 0.35, 1.8); //덩어리를 따라 일렁인다
#endif
        if(far){ gl_FragColor = vec4(light * keep, 0.0); return; }
    }
    float k = girth(s, L, tip, back);
#ifdef FLOW
    if(near && k > 0.001){ float deep = sqrt(max(R * R - rho * rho, 0.0)) / max(sn, 0.35); c = pour(u_eye + d * (t - deep) - A, x, y, zz, s, all, rho, R, rb, rc, k, px, seed, T, hue, band, core, seen); }
    if(rho < R * 3.2 + px) for(int i = 0; i < 7; i++){ //튀어 나가는 방울: 저마다 다른 때에 다른 쪽으로 나가 다시 같은 길을 지나지 않는다
        float f = float(i), rate = 1.5 + 0.5 * chance(f + seed), ph = T * rate + chance(f * 3.1 + seed) * 7.0, id = floor(ph) * 1.37 + f * 5.3 + seed, life = fract(ph), an = chance(id) * 6.2831853, from = chance(id + 0.3) * all * 0.45, go = from + life * (130.0 + 110.0 * chance(id + 0.6)), out0 = R * (0.55 + (0.9 + 1.5 * chance(id + 0.8)) * life);
        vec3 side = y * cos(an) + zz * sin(an), at0 = A + x * go + side * out0 - vec3(0.0, 0.0, 5.0 * life * life), qq; vec3 m = pass(d, at0, normalize(x + side * 0.12), R * (1.1 - 0.5 * life), qq); float w = max(R * 0.11 * (1.0 - life) * (0.15 + 0.85 * m.y / (R * (1.1 - 0.5 * life))), px * 0.7), v = smoothstep(0.0, 0.08, life) * (1.0 - life) * clamp((wall - m.z) / R + 0.5, 0.0, 1.0) * step(0.0, m.z) * step(go, all * 1.15);
        c.rgb += band * bell(m.x / (w * 3.0)) * 0.30 * v; c = over(c, mix(band, core, 0.6 * (1.0 - life)), bell(m.x / w) * v);
    }
    { //포구에서 앞으로 뿜는 빛
        vec3 qm; vec3 m = pass(d, A, x, R * 5.0, qm); float g = m.y / (R * 5.0), b0 = fuzz(vec3(seed + T * 0.4, T * 0.6, g * 0.5 - T * 1.9)).g, w = mix(R * 0.62, rb * 0.9, smoothstep(0.0, 0.8, g)) * (1.0 + (b0 - 0.5) * 1.2), fade = (1.0 - smoothstep(0.15, 0.95, g)) * clamp((wall - m.z) / R + 0.7, 0.0, 1.0) * step(0.0, m.z), I = bell(m.x / w) * 1.25 * fade;
        c.rgb += (mix(band, core, 0.35) * bell(m.x / (w * 2.1)) * 0.55 * fade) * (1.0 - 0.7 * c.a); c = over(c, mix(band, core, smoothstep(0.35, 0.95, I)), smoothstep(0.25, 0.95, I) * fade);
    }
#else
    float fine = smoothstep(0.7, 1.6, R / px); vec4 n1 = vec4(0.5), n2 = vec4(0.5);
    if(near && fine > 0.0){ //앞쪽 겉면의 자리에서 읽어, 무늬가 광선을 감싸고 흐른다
        float deep = sqrt(max(R * R - rho * rho, 0.0)) / max(sn, 0.35), speed = 150.0; vec3 f = u_eye + d * (t - deep) - A; vec2 o = vec2(dot(f, y), dot(f, zz)) / R; float sf = dot(f, x), g = 0.55 / (R * 0.35 + 3.0);
        n1 = mix(n1, fuzz(vec3(o * 0.16 + seed * 3.7, (sf - T * speed) * 0.045 * g)), fine); n2 = mix(n2, fuzz(vec3(o * 0.30 + seed * 1.3 + 0.5, (sf - T * speed * 1.7) * 0.11 * g)), fine);
    }
    if(near && k > 0.001){
        float throb = 1.0 + 0.06 * sin(T * 34.0 + seed * 40.0) + 0.10 * (chance(floor(T * 30.0) + seed * 9.0) - 0.5), ro = max(R * k, px * 0.6), rm = max(rb * pow(k, 0.8) * throb, px * 0.6), ri = max(rc * pow(k, 0.7) * throb, px * 0.5), u = rho / ro;
        float gnaw = (n1.g - 0.5) * 1.1, wisp = smoothstep(0.42, 0.75, n1.b * 0.6 + n2.g * 0.55 - 0.06), edge = 1.0 - smoothstep(0.45, 1.12, u * (1.0 + gnaw * 0.9)), fade = 1.0 - smoothstep(0.35, 1.0, fin);
        float haze = edge * (0.30 + 0.95 * wisp) * (0.45 + 0.55 * fade); c = over(c, hue * (0.75 + 0.5 * wisp), clamp(haze * (0.55 + v_out.a), 0.0, 0.92) * seen);
        float I = bell(rho / (rm * (1.0 + (n1.b - 0.5) * 1.1))) * (0.95 + 1.5 * (n2.g - 0.5)) + bell(rho / (ri * (1.0 + (n2.b - 0.5) * 0.7))) * 1.15; c = over(c, mix(band * (0.85 + 0.3 * n2.r), core, smoothstep(0.62, 1.15, I)), clamp(I * 1.25, 0.0, 1.0) * seen);
        c.rgb += band * exp(-rho / (R * 0.55)) * (1.0 - smoothstep(R * 1.1, R * 1.9, rho)) * 0.32 * k * seen;
    }
    {
        vec3 sd = normalize(cross(x, d) + vec3(1e-5)); float across = dot(q, sd), al = atan(dot(sd, zz), dot(sd, y)), ends = smoothstep(0.0, R * 2.0, s) * smoothstep(0.0, R * 2.0, all - s) * (1.0 - fin);
        if(rho < R * 1.9 && ends > 0.0) for(int i = 0; i < 3; i++){ //감기는 줄: 길이마다 굵기와 밝기가 달라 끊어졌다 이어진다
            float f = float(i), turn = (i == 2 ? -0.42 : 0.55) / (R * 0.9 + 1.2); vec4 w = fuzz(vec3(s * 0.05 / (R * 0.3 + 1.5) - T * 0.9, f * 0.37 + seed, T * 0.25)); float lit = smoothstep(0.40, 0.62, w.a), rr = R * (0.95 + 0.7 * fin) * (1.0 + (w.g - 0.5) * 1.3), a = s * turn - T * (i == 2 ? -9.0 : 13.0) + f * 2.4 + seed * 6.0 - al + (w.b - 0.5) * 2.0, sl = rr * turn * sin(a) / max(sn, 0.35), dist = abs(across - rr * cos(a)) / sqrt(1.0 + sl * sl), wd = max(R * 0.09 * (0.4 + lit), px * 0.8), v = ends * seen * lit * (0.30 + 0.70 * smoothstep(-0.4, 0.4, sin(a)));
            c.rgb += band * bell(dist / (wd * 3.2)) * 0.35 * v * (1.0 - 0.6 * c.a); c = over(c, mix(band, core, 0.75), clamp(bell(dist / wd) * v, 0.0, 1.0));
        }
        float dx = dot(d, x); if(abs(dx) > 0.02) for(int i = 0; i < 3; i++){ //광선을 두르고 나아가는 고리
            float f = float(i), go = clamp(0.12 + 0.30 * f + fin * 0.22, 0.0, 1.0), sk = go * L, tk = (dot(A - u_eye, x) + sk) / dx, rr = R * (1.1 + 2.4 * sqrt(fin)), wd = max(R * 0.13, px * 0.8), off = length(u_eye + d * tk - A - x * sk) - rr, I = tk < 0.0 ? 0.0 : (bell(off / wd) + 0.35 * bell(off / (wd * 3.0)) * step(off, 0.0)) * (1.0 - fin) * (1.0 - fin) * clamp((wall - tk) / R + 0.5, 0.0, 1.0);
            c = over(c, mix(band, core, 0.45), clamp(I * 0.85, 0.0, 1.0));
        }
    }
    if(star) for(int i = 0; i < 2; i++){ //시작점 양옆의 가시
        float tt, sg = i == 0 ? 1.0 : -1.0, si = sqrt(max(1.0 - v_d.w * v_d.w, 0.0)), w = v_c.w; vec3 u = x * v_d.w + y * si * sg; float a = spike(d, A, u, side, w, px, tt), see = clamp((wall - tt) / max(w, px) + 0.5, 0.0, 1.0) * step(0.0, tt);
        c = over(c, hue, a * v_out.a * see); float b = spike(d, A, u, side * 0.5, w * v_c.y, px, tt); c = over(c, mix(band, core, 0.45), b * see);
    }
    if(start){ //시작점의 빛 덩이
        float e0 = qa / ball, g = fuzz((u_eye + d * ta - A) * (0.11 / ball) + vec3(seed, T * 0.7, 0.0)).g, e = e0 * (1.0 + (g - 0.5) * 0.9 * smoothstep(0.1, 0.7, e0)), I = bell(e / 0.30) * 1.35 + bell(e / 0.78) * 0.42; I *= 1.0 - smoothstep(0.9, 1.45, e0); c = over(c, mix(mix(hue, band, 0.5), core, smoothstep(0.50, 1.15, I)), clamp(I * 1.05, 0.0, 1.0) * seenA);
    }
#endif
    if(u_glow < 0.5) c.rgb += light * (1.0 - c.a);
    c *= keep;
    if(max(max(c.r, c.g), max(c.b, c.a)) < 0.004) discard;
    gl_FragColor = u_glow > 0.5 ? vec4(min(c.rgb, vec3(1.4)) * 0.21, 0.0) : c;
}
