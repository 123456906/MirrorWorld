//총알의 몸통. 게임의 두 겹 윤곽을 부풀린 것(u_mould: r 두께의 제곱, 0.25가 경계, g 앞 그림의 경계까지의 거리)을 눈에서 나간 선을 따라 찾고, 탄의 재료에 맞게 칠한다
//v_a: 중심과 두께의 절반, v_b: 앞을 보는 방향과 반길이, v_c: 그림 자리, 종류(0 몸통, 1 액체, 2 뿔, 3 막대, 4 불길. 불길은 그림 자리 대신 가장 굵은 곳과 겹의 번호), 씨앗, v_d: 달아오름, 비추는 거리, 혼자인 방울이거나 포탄인지, 반폭, v_e: 전기, 공기를 가르는 충격, 떠도는 알갱이, 신호, v_mat: 재질(Kit.java의 번호)
uniform sampler2D u_mould; uniform sampler2D u_zbuf; uniform sampler3D u_noise; uniform vec4 u_lens; uniform vec3 u_front; uniform vec3 u_toSun; uniform float u_glow; uniform float u_pix; uniform float u_dark; uniform float u_clock;
flat varying vec4 v_a; flat varying vec4 v_b; flat varying vec4 v_c; flat varying vec4 v_d; flat varying vec4 v_e; flat varying float v_mat; flat varying vec4 v_out; flat varying vec4 v_core; flat varying vec3 v_x;
vec4 over(vec4 under, vec3 c, float a){ return vec4(c * a + under.rgb * (1.0 - a), a + under.a * (1.0 - a)); }
float bell(float a){ return exp(-a * a); }
float chance(float a){ return fract(sin(a * 91.345) * 47453.5453); }
vec4 fuzz(vec3 p){ return textureLod(u_noise, p, 0.0); }
vec2 mould(vec2 p){ vec2 q = clamp(p * 0.5 + 0.5, 0.008, 0.992); vec2 t = textureLod(u_mould, (v_c.xy + q) / 8.0, 0.0).rg; return vec2((t.r - 0.25) / 0.75, t.g); }
vec3 pass(vec3 d, vec3 A, vec3 x, float L){ vec3 w = u_eye - A; float b = dot(d, x), e = dot(x, w), dd = dot(d, w), s = clamp((e - dd * b) / max(1.0 - b * b, 0.0004), 0.0, L), t = s * b - dd; return vec3(length(w + d * t - x * s), s, t); }
float f(vec3 p){ return p.z * p.z - mould(p.xy).x; }
//금속: 색이 밴 하늘 반사와 하이라이트. dull: 거친 정도
vec3 metal(vec3 base, vec3 n, vec3 d, float dull){ vec3 r = reflect(d, n), h = normalize(u_toSun - d); float nl = max(dot(n, u_toSun), 0.0), s = smoothstep(-0.25 - dull * 0.3, 0.35 + dull * 0.6, r.z), fr = pow(1.0 - clamp(dot(n, -d), 0.0, 1.0), 4.0); return base * (0.20 + 0.42 * nl + 0.62 * s) + mix(base, vec3(1.0), 0.5) * (pow(max(dot(n, h), 0.0), mix(90.0, 14.0, dull)) * mix(1.1, 0.35, dull) + fr * 0.35 * s); }
//재료마다의 겉면. w: 몸통에서의 자리(실제 크기), p: -1~1로 고른 자리, top: 앞 그림의 정도, R: 굵기. a: 비치는 정도
vec3 skin(int mat, vec3 w, vec3 p, vec3 n, vec3 d, vec3 hue, vec3 core, float top, float hot, float R, float seed, float T, inout float a){
    float nl = max(dot(n, u_toSun), 0.0), lit = 0.42 + 0.22 * (n.z * 0.5 + 0.5) + 0.52 * nl, fr = pow(1.0 - clamp(dot(n, -d), 0.0, 1.0), 3.0); vec3 u = w / R, h = normalize(u_toSun - d); vec4 g = vec4(0.5), q = vec4(0.5); if(mat == 4 || mat == 5 || mat == 7 || mat == 8 || mat == 13) g = fuzz(u * 0.11 + seed * vec3(3.1, 5.7, 7.3)); if(mat == 3 || mat == 4 || mat == 5 || mat == 8 || mat == 12) q = fuzz(u * 0.27 + seed * vec3(7.1, 2.7, 1.3)); //쓰는 재료만 읽는다
    if(mat == 1){ vec3 b = mix(hue, vec3(dot(hue, vec3(0.33))), 0.30) * (0.62 + 0.28 * smoothstep(0.35, 0.65, fuzz(vec3(u.x * 0.05, u.y * 0.5, seed)).g)); return metal(mix(b, core * 0.80, top * 0.8), n, d, 0.75); } //흑연: 결이 진 어둡고 무딘 몸
    if(mat == 2){ vec2 grid = abs(fract(vec2(atan(p.z, p.x) * 1.273, u.y * 0.9) + 0.5) - 0.5); float wire = 1.0 - smoothstep(0.05, 0.13, min(grid.x, grid.y)), run = smoothstep(0.55, 1.0, sin(u.y * 2.2 - T * 11.0 + seed * 20.0)); return metal(mix(hue * 0.62, core * 0.72, top * 0.6), n, d, 0.12) + vec3(0.45, 0.85, 1.0) * wire * (0.12 + 0.75 * run); } //규소: 매끈한 결정에 회로를 따라 신호가 앞으로 흐른다
    if(mat == 3){ float br = 0.75 + 0.25 * sin(T * 4.0 + seed * 40.0), speck = smoothstep(0.66, 0.80, q.a) * step(0.35, chance(floor(T * 14.0) + floor(q.r * 9.0) + seed)); return metal(hue * 0.62, n, d, 0.45) * (1.0 - 0.6 * top) + mix(hue, core, top) * (0.22 + 0.72 * top) * br + hue * fr * 0.7 * br + speck * 0.8; } //토륨: 속에서 숨 쉬듯 빛나고 겉이 반짝인다
    if(mat == 4){ float cr = g.g * 0.6 + q.b * 0.4 + (fuzz(vec3(u.xz * 0.2, u.y * 0.12 + T * 0.9)).g - 0.5) * 0.5, em = smoothstep(0.42, 0.62, cr + top * 0.18); return hue * vec3(0.38, 0.26, 0.24) * lit * 1.4 * (1.0 - em) + mix(vec3(1.0, 0.36, 0.06), vec3(1.0, 0.90, 0.52), smoothstep(0.55, 0.78, cr + top * 0.2)) * em * 1.15; } //파이라타이트: 검게 탄 껍질의 틈이 타오른다
    if(mat == 5){ float beat = pow(0.5 + 0.5 * sin(T * 21.0 + seed * 40.0), 3.0), vein = 1.0 - smoothstep(0.02, 0.09, abs(g.g * 0.6 + q.b * 0.4 - 0.5)); return metal(mix(hue * 0.72, core * 0.8, top * 0.5), n, d, 0.5) + mix(hue, vec3(1.0, 0.85, 0.6), 0.6) * (vein * (0.35 + 0.9 * beat) + top * beat * 0.55); } //폭발물: 금이 간 몸이 터질 듯 두근거린다
    if(mat == 6){ float an = atan(p.z, p.x), fa = (floor(an * 1.273 + 0.5)) / 1.273, seam = max(1.0 - smoothstep(0.03, 0.09, abs(fract(an * 1.273) - 0.5) * 2.0 * length(p.xz)), 1.0 - smoothstep(0.03, 0.10, abs(fract(u.y * 0.75) - 0.5))); vec3 m = normalize(mix(n, normalize(v_x * cos(fa) + cross(v_x, v_b.xyz) * sin(fa) + v_b.xyz * dot(n, v_b.xyz)), 0.7)); return metal(mix(hue * 0.85, core * 0.9, top * 0.7), m, d, 0.18) * (1.0 - 0.55 * seam) + hue * seam * 0.35; } //플라스타늄: 쪼개질 이음매가 보이는 각진 껍질
    if(mat == 7){ vec3 m = normalize(n + (floor(g.gba * 7.0) / 7.0 - 0.5) * 1.5); float s = pow(max(dot(m, h), 0.0), 40.0), f2 = pow(1.0 - clamp(dot(m, -d), 0.0, 1.0), 2.0); a *= clamp(0.52 + 0.45 * f2 + s + top * 0.30, 0.0, 1.0); return mix(hue, vec3(0.85, 0.95, 1.0), 0.5) * (0.55 + 0.5 * f2 + 0.35 * nl) + s * 1.6 + 0.10 * vec3(sin(m.x * 9.0), sin(m.x * 9.0 + 2.1), sin(m.x * 9.0 + 4.2)) * f2; } //강화 유리: 비쳐 보이고 깎인 면이 번쩍인다
    if(mat == 8){ vec3 m = normalize(n + (q.gba - 0.5) * 2.2); return metal(mix(mix(hue, vec3(0.42, 0.40, 0.40), 0.6), vec3(0.45, 0.24, 0.13), smoothstep(0.45, 0.62, g.g)) * (0.6 + 0.5 * q.r), m, d, 0.65) + core * top * 0.18; } //고철: 우그러지고 녹슨 조각
    if(mat == 9){ float vein = 1.0 - smoothstep(0.0, 0.07, abs(fuzz(u * 0.13 + vec3(seed * 5.0, T * 0.9, 0.0)).g - 0.5)); return metal(mix(hue * 0.78, core * 0.9, top * 0.6), n, d, 0.15) + mix(hue, vec3(1.0), 0.7) * vein * 0.75; } //서지 합금: 금빛 금속에 전류가 기어 다닌다
    if(mat == 10){ float nose = smoothstep(0.05, 0.95, p.y); return metal(mix(hue * 0.62, core * 0.80, top * 0.55), n, d, 0.10) + mix(vec3(1.0, 0.45, 0.16), vec3(1.0, 0.88, 0.66), nose) * nose * nose * (0.35 + 0.75 * hot) + core * top * hot * 0.55; } //철갑탄: 매끈한 몸의 앞머리가 마찰로 달아오른다
    if(mat == 11){ float s = fuzz(u * 0.10 + vec3(seed * 3.0, -T * 1.2, T * 0.3)).g; return mix(hue * (0.34 + 0.50 * s + 0.30 * lit), core, clamp(top * 1.05 + (s - 0.5) * 0.9 * (1.0 - top), 0.0, 1.0)) + hue * fr * 0.55; } //빛 덩이: 속이 하얗고 겉이 흐른다
    if(mat == 12){ return mix(hue, core, top * 0.6) * (0.55 + 0.55 * lit) * (0.72 + 0.55 * q.r); } //산화물: 부슬부슬한 가루 덩이
    if(mat == 13){ float vein = 1.0 - smoothstep(0.03, 0.12, abs(g.g - 0.5)), beat = 0.5 + 0.5 * sin(T * 6.0 - u.y * 1.6 + seed * 30.0); return mix(hue * 0.8, core, top * 0.8) * (0.22 + 0.72 * lit) + core * vein * (0.10 + 0.40 * beat) + pow(max(dot(n, h), 0.0), 60.0) * 0.9 + core * fr * 0.4; } //흡수탄: 젖은 살 같은 겉에 맥이 뛴다
    return metal(mix(hue * 0.92, core * 0.95, top * 0.85), n, d, 0.22) + core * top * hot * 0.55 + hue * hot * 0.18; //구리와 납: 반들거리는 피갑탄
}
#ifdef LAMP
void main(){ //둘레의 표면에 비치는 빛. 상자의 뒷면을 그 앞에 표면이 있는 화면 점에만 칠하므로, 빛이 닿지 않는 점은 계산하지 않는다
    vec3 d = normalize(v_world - u_eye), A = v_a.xyz, y = v_b.xyz, hue = v_out.rgb; float hot = v_d.x, reach = v_d.y, z = texture2D(u_zbuf, gl_FragCoord.xy * u_lens.zw).r, wall = u_lens.x * u_lens.y / (u_lens.y - z * (u_lens.y - u_lens.x)) / dot(d, u_front), px = u_pix * distance(A, u_eye), R0 = min(v_d.w, v_a.w), R = max(R0, px * 0.55), inner = max(v_b.w - R, 0.0); int mat = int(v_mat + 0.5);
    vec3 P = u_eye + d * wall, N = cross(dFdx(P), dFdy(P)), to = A + y * clamp(dot(P - A, y), -inner, inner) - P; float r = length(to); if(z >= 0.99999 || r >= reach) discard; N /= max(length(N), 1e-9); N *= -sign(dot(N, d) + 1e-6);
    float keep = v_out.a * min(R0 / R, 1.0) * (1.0 - smoothstep(0.72, 1.0, distance(A.xy, u_eye.xy) / u_fog.w)); if(u_dark > 0.5) keep *= 1.0 - veilAt(A.xy).a;
    gl_FragColor = vec4((mat == 4 || mat == 15 ? vec3(1.0, 0.55, 0.22) : mix(hue, v_core.rgb, 0.25)) * (0.3 + 0.7 * max(dot(N, to / max(r, 0.01)), 0.0)) * pow(1.0 - r / reach, 2.0) * 0.55 * hot * keep, 0.0);
}
#else
void main(){
    vec3 d = normalize(v_world - u_eye), A = v_a.xyz, y = v_b.xyz, x = v_x, zz = cross(x, y); float hh = v_b.w, hw = v_d.w, th = v_a.w, hot = v_d.x, seed = v_c.w, T = u_clock; int form = int(v_c.z + 0.5), mat = int(v_mat + 0.5);
    vec2 at = gl_FragCoord.xy * u_lens.zw; float z = texture2D(u_zbuf, at).r, wall = u_lens.x * u_lens.y / (u_lens.y - z * (u_lens.y - u_lens.x)) / dot(d, u_front), px = u_pix * distance(A, u_eye), R0 = min(hw, th), R = max(R0, px * 0.55), small = min(R0 / R, 1.0);
    vec3 hue = v_out.rgb, core = v_core.rgb; float inner = max(hh - R, 0.0);
    vec3 n = form == 2 || form == 4 ? pass(d, A - y * hh, y, hh * 2.0) : pass(d, A - y * inner, y, inner * 2.0); float rho = n.x, tt = n.z, see = clamp((wall - tt) / R + 0.6, 0.0, 1.0) * step(0.0, tt), shine = 0.03 + 0.13 * hot; vec4 c = vec4(0.0);
    float keep = v_out.a * small * (1.0 - smoothstep(0.72, 1.0, distance(A.xy, u_eye.xy) / u_fog.w)); if(u_dark > 0.5) keep *= 1.0 - veilAt(A.xy).a;
    if(rho > max(v_e.x > 0.0 ? hw * 1.9 : 0.0, R * (v_e.y > 0.0 ? 5.0 : v_e.x + v_e.z > 0.0 ? 3.6 : 2.9) + hw - R0) + px * 2.0) discard;
    if(form == 2){ //뿔: 밑동이 굵고 끝이 뾰족한 빛. 가운데가 하얗다
        float g = 1.0 - n.y / (hh * 2.0), w = max(hw * g, px * 0.5), e = rho / w, wisp = fuzz(vec3(seed, n.y * 0.03 - T * 1.7, T * 0.4)).g, I = 1.0 - smoothstep(0.75, 1.0 + px / w, e);
        c.rgb += hue * exp(-e * 1.4) * (1.0 - smoothstep(2.0, 3.4, e)) * 0.45 * see * g;
        if(mat == 10){ float an = dot(cross(y, d), zz) > 0.0 ? 1.0 : -1.0, edge = bell((e - 0.55) / 0.16); c = over(c, mix(hue * 0.75, core, 1.0 - smoothstep(0.0, 0.9, e)) + edge * 0.35 * hue, I * see); } //티타늄 칼날: 모서리가 서 있다
        else{ c = over(c, mix(hue, core, (1.0 - smoothstep(0.05, 0.75, e + (wisp - 0.5) * 0.7)) * (0.35 + 0.65 * g)), I * see); if(mat == 3) c.rgb += core * smoothstep(0.70, 0.82, fuzz(vec3(e * 0.2, seed * 7.0, n.y * 0.11 - T * 2.2)).a) * (1.0 - smoothstep(0.9, 2.2, e)) * see; }
        shine = 0.16;
    }else if(form == 4){ //불길 한 겹: 게임의 불꽃처럼 앞뒤가 타원이고, 가장자리가 앞으로 흐르며 찢긴다
        float g = n.y / (hh * 2.0), pan = v_c.x, k = g < pan ? 1.0 - g / max(pan, 0.001) : (g - pan) / max(1.0 - pan, 0.001), w = max(hw * sqrt(max(1.0 - k * k, 0.0)), px * 0.4), side = dot(cross(y, d), A - u_eye) > 0.0 ? 0.3 : 0.0; vec4 a = fuzz(vec3(seed + side, v_c.y * 0.21, n.y * 0.016 - T * 2.6)), b = fuzz(vec3(seed * 3.0 + side, v_c.y * 0.37 + T * 0.4, n.y * 0.040 - T * 4.4));
        float e = rho / w * (1.0 + ((a.g - 0.5) * 1.1 + (b.b - 0.5) * 0.9) * (0.25 + 0.75 * g)); c = over(c, hue * (1.02 + 0.30 * (b.r - 0.5)) + 0.10 * (1.0 - smoothstep(0.0, 0.8, e)), (1.0 - smoothstep(0.70, 1.0 + px / w, e)) * see * step(0.001, g) * step(g, 0.999)); if(v_c.y < 0.5) c.rgb += hue * bell(rho / (hw * 1.7)) * 0.35 * see * (1.0 - c.a) * (1.0 - smoothstep(0.7, 1.0, g)); shine = 0.15;
    }else if(form == 3){ //레이저탄: 하얀 심을 색 빛이 감싼 막대
        float w = max(hw, px * 0.6), e = rho / w, cap = n.y / max(inner * 2.0, 0.01), mid = smoothstep(0.0, 0.25, cap) * (1.0 - smoothstep(0.75, 1.0, cap));
        c.rgb += hue * bell(e / 1.35) * 0.80 * see; c = over(c, mix(hue * 1.1, core, (1.0 - smoothstep(0.45, 1.05, e)) * (0.25 + 0.75 * mid)), (1.0 - smoothstep(0.85, 1.0 + px / w, e)) * see); shine = 0.16;
    }else if(form == 1){ //액체 방울. 뒤로 작은 방울 둘이 따른다
        float best = 1e9, cover = 0.0; vec3 nn = vec3(0.0), at3 = vec3(0.0);
        for(int i = 0; i < 3; i++){ if(i > 0 && v_d.z > 0.5) break;
            float g = float(i), s = i == 0 ? 1.0 : 0.46 - 0.14 * g; vec3 C = i == 0 ? A : A - y * hh * (0.75 + 0.55 * g) + (x * sin(T * 9.0 + seed * 40.0 + g * 2.0) + zz * cos(T * 8.0 + seed * 30.0 + g)) * hw * 0.35, q = u_eye - C, k = vec3(hw, i == 0 ? hh : hw * 1.2, th) * s, o = vec3(dot(q, x), dot(q, y), dot(q, zz)) / k, v = vec3(dot(d, x), dot(d, y), dot(d, zz)) / k;
            float aa = dot(v, v), b = dot(o, v), D = b * b - aa * (dot(o, o) - 1.0), tn = -b / aa, cv = clamp(0.5 + (1.0 - length(o + v * tn)) * hw * s / px, 0.0, 1.0), t0 = D > 0.0 ? (-b - sqrt(D)) / aa : tn; if(cv <= 0.0 || t0 > wall) continue; if(t0 >= best){ cover = max(cover, cv); continue; }
            vec3 p = o + v * t0, m = normalize(p / k), w = (fuzz(p * 0.14 + vec3(seed * 5.0, -T * 0.9, T * 0.5)).gba - 0.5) * (mat == 16 ? 0.4 : 1.5); m = normalize(m + w * 0.55); best = t0; cover = max(cover, cv); at3 = p; nn = normalize(x * m.x + y * m.y + zz * m.z);
        }
        if(cover > 0.0){
            float nl = max(dot(nn, u_toSun), 0.0), face = clamp(dot(nn, -d), 0.0, 1.0), fr = pow(1.0 - face, 3.0), spec = pow(max(dot(nn, normalize(u_toSun - d)), 0.0), 70.0), up = max(reflect(d, nn).z, 0.0), a = 1.0; vec3 s;
            if(mat == 15){ float cr = fuzz(at3 * 0.17 + vec3(seed * 5.0, T * 0.35, T * 0.2)).g; s = mix(hue * vec3(0.42, 0.26, 0.22), hue * vec3(1.05, 0.95, 0.75), smoothstep(0.34, 0.56, cr)) + vec3(1.0, 0.75, 0.35) * smoothstep(0.55, 0.78, cr) * 0.45; } //광재: 식은 껍질 사이로 쇳물이 비친다
            else if(mat == 17){ s = hue * (0.55 + 0.6 * nl) + (0.5 + 0.5 * cos(vec3(0.0, 2.1, 4.2) + face * 9.0 + fuzz(at3 * 0.10 + seed).g * 7.0)) * fr * 0.55 + spec * 1.2 + up * fr * 0.35; } //기름: 검고 끈적하며 가장자리에 무지갯빛 막이 돈다
            else if(mat == 16){ float ice = smoothstep(0.50, 0.66, fuzz(at3 * 0.24 + seed * 9.0).r); s = mix(hue * (0.70 + 0.5 * nl), vec3(0.88, 0.97, 1.0), ice * 0.65 + fr * 0.55) + spec * (0.6 + ice); } //냉각수: 겉에 서리가 엉긴다
            else{ s = mix(hue * (0.58 + 0.55 * nl + 0.35 * max(-dot(nn, u_toSun), 0.0)), vec3(0.66, 0.76, 0.88) * (0.5 + 0.7 * up), 0.6 * fr) + spec; a = 0.58 + 0.42 * fr; } //물: 맑고 하늘이 비친다
            c = over(c, s, cover * a);
        }
        c.rgb += hue * bell(rho / (R * 1.5)) * 0.40 * hot * see; if(mat == 16) c.rgb += vec3(0.55, 0.80, 0.95) * bell(rho / (R * 1.6)) * 0.16 * see * (1.0 - c.a);
    }else{
        vec3 k = vec3(max(hw, px * 0.7), max(hh, px * 0.7), max(th, px * 0.7)), q = u_eye - A, o = vec3(dot(q, x), dot(q, y), dot(q, zz)) / k, v = vec3(dot(d, x), dot(d, y), dot(d, zz)) / k, iv = 1.0 / (v + vec3(equal(v, vec3(0.0))) * 1e-6), lo = (-1.0 - o) * iv, hi = (1.0 - o) * iv, mn = min(lo, hi), mx = max(lo, hi); float t0 = max(max(mn.x, mn.y), max(mn.z, 0.0)), t1 = min(min(mx.x, mx.y), min(mx.z, wall));
        if(t1 > t0){
            float dt = (t1 - t0) / 14.0, t = t0 + dt * 0.5, low = 1e9, tl = t; bool hit = false; for(int i = 0; i < 14; i++){ float e = f(o + v * t); if(e < low){ low = e; tl = t; } if(e < 0.0){ hit = true; break; } t += dt; }
            if(hit){ float a = max(t - dt, t0), b = t; for(int i = 0; i < 5; i++){ float m = (a + b) * 0.5; if(f(o + v * m) < 0.0) b = m; else a = m; } tl = b; }
            else if(low < 0.4) for(int i = 0; i < 3; i++){ dt *= 0.45; float e0 = f(o + v * (tl - dt)), e1 = f(o + v * (tl + dt)); if(e0 < low){ low = e0; tl -= dt; } if(e1 < low){ low = e1; tl += dt; } } //얇은 가장자리를 걸음 사이에서 놓치지 않게 좁혀 본다
            vec3 p = o + v * tl; vec2 e = vec2(0.045, 0.0); vec3 sd = cross(y, d); float sl = length(sd); vec2 M = sl > 0.05 ? mould(vec2(dot(p * k, vec3(dot(x, sd), 0.0, dot(zz, sd))) / sl / mix(k.z, k.x, abs(dot(x, sd)) / sl), p.y)) : mould(p.xy); //앞 그림은 어느 쪽에서 보아도 몸통 한가운데에 보이게 한다
            vec3 g = vec3(mould(p.xy - e.xy).x - mould(p.xy + e.xy).x, mould(p.xy - e.yx).x - mould(p.xy + e.yx).x, 0.0) / 0.09; g.z = 2.0 * p.z; g /= k; float len = max(length(g), 1e-5), cover = hit ? 1.0 : clamp(1.0 - low / (len * px), 0.0, 1.0); vec3 nn = (x * g.x + y * g.y + zz * g.z) / len; if(dot(nn, d) > 0.0) nn = normalize(nn - d * dot(nn, d) * 1.02);
            if(cover > 0.0){ float soft = mix(0.05, 0.22, clamp(hot * 1.5, 0.0, 1.0)); vec3 s = skin(mat, p * k, p, nn, d, hue, core, smoothstep(0.5 - soft, 0.5 + soft, M.y), hot, R, seed, T, cover); if(mat < 2 || mat == 5) s *= 1.0 - 0.45 * v_d.z * bell((p.y + 0.30) * hh / R / 0.14) - 0.30 * v_d.z * bell((p.y - 0.30) * hh / R / 0.05); /* 포탄의 탄대와 신관 이음매 */ c = over(c, s, cover); }
        }
        c.rgb += (mat == 4 ? vec3(1.0, 0.45, 0.12) : hue) * bell(rho / R / 1.55) * 0.48 * hot * (mat == 3 ? 0.8 + 0.4 * sin(T * 4.0 + seed * 40.0) : 1.0) * see * (1.0 - 0.85 * c.a) * (0.6 + 0.4 * smoothstep(0.5, 1.1, rho / R));
    }
    if(v_e.y > 0.0 && R0 > px * 0.8){ //빠르고 무거운 탄이 공기를 밀어, 코앞에서 뒤로 벌어지며 사라지는 얇은 막
        float len = hh * 2.0 + R * 2.2; vec3 m = pass(d, A + y * (hh + R * 0.45), -y, len); float g = m.y / len, wide = R * 0.55 * sqrt(clamp(g * 14.0, 0.0, 1.0)) + m.y * 0.40, e = (m.x - wide) / (R * mix(0.10, 0.45, g) + px), side = sqrt(max(1.0 - dot(d, y) * dot(d, y), 0.0)), torn = smoothstep(0.34, 0.62, fuzz(vec3(seed * 3.0 + sign(dot(cross(y, d), A - u_eye - d * m.z)) * 0.2, g * 0.55 - T * 2.6, T * 0.4)).g + 0.22 * (1.0 - g));
        c.rgb += mix(vec3(0.80, 0.88, 1.0), hue, 0.40) * (e > 0.0 ? bell(e) : bell(e * 0.42)) * (0.25 + 0.75 * torn) * pow(1.0 - g, 1.8) * smoothstep(0.35, 0.8, side) * 0.55 * v_e.y * clamp((wall - m.z) / R + 0.5, 0.0, 1.0) * (1.0 - 0.8 * c.a);
    }
    if(v_e.x > 0.0 && R0 > px * 0.9 && rho < hw * 1.9 + R * 0.6 + px * 3.0) for(int i = 0; i < 2; i++){ //몸에서 튀어 감기는 방전. 짧게 나타났다 다른 자리로 옮긴다
        float g = float(i), ph = floor(T * (9.0 + 4.0 * g) + seed * 17.0), from = chance(ph + g * 3.3 + seed) * 6.28, up0 = chance(ph * 1.7 + g + seed) * 2.0 - 1.0, best = 1e9, tb = 0.0, ub = 0.0; vec3 C0 = vec3(0.0); if(chance(ph * 2.3 + g * 5.1) > 0.35 + 0.6 * v_e.x) continue;
        for(int j = 0; j < 9; j++){ float u = float(j) / 8.0, an = from + (u - 0.5) * 2.6, jag = chance(ph * 3.1 + float(j) * 1.9 + g * 7.0) - 0.5; vec3 C = A + y * clamp(up0 + (u - 0.5) * 1.1 + jag * 0.5, -1.0, 1.0) * hh + (x * cos(an) * hw + zz * sin(an) * th) * (1.02 + 0.45 * sin(u * 3.1416) + jag * 0.6); if(j > 0){ vec3 w = C - C0; float l = max(length(w), 1e-4); vec3 m = pass(d, C0, w / l, l); if(m.x < best){ best = m.x; tb = m.z; ub = u - 0.125 * (1.0 - m.y / l); } } C0 = C; }
        float w = (0.35 + 1.1 * sin(ub * 3.1416)) * max(R * 0.030, px * 0.5), I = bell(best / w) + 0.28 * bell(best / (w * 4.5)); c.rgb += mix(hue, vec3(1.0), 0.65) * I * 0.95 * clamp((wall - tb) / R + 0.5, 0.0, 1.0); shine = max(shine, 0.14);
    }
    if(v_e.z > 0.0 && R0 > px * 0.7) for(int i = 0; i < 4; i++){ //떠도는 알갱이: 회복은 천천히 떠오르고, 방사능은 빠르게 튀어 나간다
        float g = float(i), ray = mat == 3 ? 1.0 : 0.0, ph = T * mix(1.1, 2.8, ray) + chance(g * 2.7 + seed) * 5.0, life = fract(ph), k = floor(ph) + g * 7.0 + seed, an = chance(k) * 6.28; vec3 C = A - y * (chance(k + 0.4) * 1.6 - 0.4) * hh - y * life * R * mix(1.2, 0.5, ray) + (x * cos(an) + zz * sin(an)) * R * mix(1.1 + 0.4 * life, 0.9 + 2.0 * life, ray) + vec3(0.0, 0.0, life * R * mix(1.2, 0.0, ray)), w = C - u_eye; float ta = dot(w, d), q = length(w - d * ta) / max(R * mix(0.16, 0.09, ray) * (1.0 - 0.5 * life), px * 0.6);
        c.rgb += mix(hue, core, 0.55) * (bell(q) + 0.25 * bell(q / 3.0)) * sin(life * 3.1416) * v_e.z * clamp((wall - ta) / R + 0.5, 0.0, 1.0);
    }
    if(v_e.w > 0.0){ //신호: 유도탄의 눈, 폭탄의 깜박이는 불
        vec3 C = A + (mat == 2 ? y * hh * 0.82 : -y * hh * 0.25 + zz * th * 0.95 * sign(zz.z)) - u_eye; float ta = dot(C, d), q = length(C - d * ta) / max(R * 0.20, px * 0.8), on = mat == 2 ? 0.65 + 0.35 * sin(T * 16.0 + seed * 30.0) : step(0.55, fract(T * 3.5 + seed)); c.rgb += (mat == 2 ? vec3(0.45, 0.90, 1.0) : vec3(1.0, 0.22, 0.12)) * (bell(q) + 0.28 * bell(q / 2.6)) * on * v_e.w * clamp((wall - ta) / R + 0.8, 0.0, 1.0);
    }
    c *= keep; if(max(max(c.r, c.g), max(c.b, c.a)) < 0.004) discard;
    gl_FragColor = u_glow > 0.5 ? vec4(min(c.rgb, vec3(1.3)) * shine, 0.0) : c;
}
#endif
