//보호막: 눈에서 나간 선이 지붕 모양의 막을 지나는 두 자리를 구해 그 자리마다 빛을 계산한다
//u_box: 벽 한 칸을 감싸는 상자 모양이면 1, u_look: 흐르는 에너지, 육각 칸, u_arc: 부채꼴 막의 가운데 방향과 펼친 각도의 절반(0이면 한 바퀴)
//u_c: 가운데, u_r: 꼭짓점까지의 거리, 높이, 변의 수(0이면 원), 첫 꼭짓점의 각도, u_k: 공중에 떠 있으면 1, 면의 투명도, 켜진 정도, 깨지고 지난 비율, u_hit: 맞은 자리와 지난 비율
uniform sampler2D u_zbuf; uniform sampler2D u_back; uniform sampler3D u_noise; uniform mat4 u_proj; uniform vec4 u_lens; uniform vec3 u_front; uniform float u_glow; uniform float u_pix; uniform float u_dark; uniform float u_clock; uniform vec2 u_look; uniform float u_bend;
uniform vec3 u_c; uniform vec4 u_r; uniform vec4 u_k; uniform vec4 u_col; uniform float u_flash; uniform vec2 u_arc; uniform float u_box; uniform float u_n; uniform vec4 u_hit[8];
uniform float u_m; uniform vec4 u_o[16]; uniform vec4 u_q[16]; //겹쳐 있는 같은 편의 막들. o: 이 막의 가운데에서 잰 자리, 반지름, 높이, q: 변의 수, 첫 꼭짓점의 각도
//다른 막의 속에 든 자리인지. 원본처럼 겹친 막은 바깥 겉면만 남겨 하나로 이어 보이게 한다
bool within(vec3 p){
    for(int i = 0; i < 16; i++){
        if(float(i) >= u_m) break; vec4 q = u_o[i]; vec2 d = p.xy - q.xy, k = u_q[i].xy; float z = p.z / q.w, m = length(d) / q.z;
        if(k.x > 0.5){ float w = 6.2831853 / k.x, g = k.y + w * (floor(mod(atan(d.y, d.x) - k.y, 6.2831853) / w) + 0.5); m = dot(d, vec2(cos(g), sin(g))) / (q.z * cos(w * 0.5)); }
        if(m * m + z * z < 0.996) return true;
    }
    return false;
}
const float CELL = 8.5; //육각 칸의 폭(8이 한 타일)
float away(vec2 uv){ return u_lens.x * u_lens.y / (u_lens.y - texture2D(u_zbuf, uv).r * (u_lens.y - u_lens.x)); }
float chance(vec2 p){ return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
vec2 roof(vec3 o, vec3 d){
    if(u_box > 0.5){ vec3 h = vec3(u_r.x, u_r.x, u_r.y), i = 1.0 / (d + vec3(1e-7)), a = (-h - o) * i, b = (h - o) * i, lo = min(a, b), hi = max(a, b); return vec2(max(lo.x, max(lo.y, lo.z)), min(hi.x, min(hi.y, hi.z))); }
    float R = u_r.x, H = u_r.y, k = u_r.z; if(k < 0.5){ vec3 q = o / vec3(R, R, H), e = d / vec3(R, R, H); float A = dot(e, e), B = dot(q, e), D = B * B - A * (dot(q, q) - 1.0); if(D <= 0.0) return vec2(1.0, -1.0); D = sqrt(D); return vec2(-B - D, -B + D) / A; }
    float lo = -1e6, hi = 1e6, w = 6.2831853 / k, a = R * cos(w * 0.5); for(int i = 0; i < 5; i++){ if(float(i) >= k * 0.5) break; float g = u_r.w + w * (float(i) + 0.5); vec2 n = vec2(cos(g), sin(g)), q = vec2(dot(o.xy, n) / a, o.z / H), e = vec2(dot(d.xy, n) / a, d.z / H); float A = max(dot(e, e), 1e-9), B = dot(q, e), D = B * B - A * (dot(q, q) - 1.0); if(D <= 0.0) return vec2(1.0, -1.0); D = sqrt(D); lo = max(lo, (-B - D) / A); hi = min(hi, (-B + D) / A); }
    return vec2(lo, hi);
}
//육각 칸. x: 칸 가장자리까지의 거리, yz: 칸의 가운데
vec3 hexa(vec2 p){ vec2 s = vec2(1.0, 1.7320508), h = s * 0.5, a = mod(p, s) - h, b = mod(p - h, s) - h, g = dot(a, a) < dot(b, b) ? a : b; vec2 q = abs(g); return vec3(0.5 - max(q.x, dot(q, vec2(0.5, 0.8660254))), p - g); }
vec2 shove; //맞은 물결이 뒤 풍경을 미는 만큼
float fan(vec2 p, float soft){ if(u_arc.y <= 0.0) return 1.0; float g = mod(atan(p.y, p.x) - u_arc.x + 3.14159265, 6.2831853) - 3.14159265; return smoothstep(0.0, soft, (u_arc.y - abs(g)) * length(p)); } //부채꼴 밖이면 0
//막의 한 자리에서 나오는 빛(rgb)과 뒤를 가리는 정도(a). p: 가운데에서 잰 자리, t: 눈까지의 거리, gap: 뒤에 있는 물체까지 남은 거리
vec4 film(vec3 p, vec3 d, float t, float gap){
    float R = u_r.x, H = u_r.y, k = u_r.z, w = k < 0.5 ? 0.0 : 6.2831853 / k, a, u, hor; vec3 n; vec2 m;
    if(k < 0.5){ a = R; m = normalize(p.xy + 1e-5); hor = length(p.xy); u = 0.0; n = p / vec3(R * R, R * R, H * H); }
    else{ float g = u_r.w + w * (floor(mod(atan(p.y, p.x) - u_r.w, 6.2831853) / w) + 0.5); a = R * cos(w * 0.5); m = vec2(cos(g), sin(g)); hor = dot(p.xy, m); u = dot(p.xy, vec2(-m.y, m.x)); n = vec3(m * hor / (a * a), p.z / (H * H)); }
    if(u_box > 0.5){ vec3 q = abs(p) / vec3(R, R, H), e = step(vec3(0.997), q); n = e.z > 0.5 ? vec3(0.0, 0.0, 1.0) : e.x > 0.5 ? vec3(sign(p.x), 0.0, 0.0) : vec3(0.0, sign(p.y), 0.0); }
    n = normalize(n); float phi = atan(abs(p.z) / H, max(hor / a, 0.0)), s = H * phi + (a - H) * (1.0 - cos(phi)), S = H * 1.5707963 + a - H - s, up = abs(p.z) / H, v = 1.0 - abs(dot(n, d)), rim = v * v * v, px = u_pix * t / CELL;
    float cs = cos(-u_r.w), sn = sin(-u_r.w); vec2 Q = k < 0.5 ? m * S : m * S + vec2(-m.y, m.x) * u; Q = vec2(cs * Q.x - sn * Q.y, sn * Q.x + cs * Q.y); //꼭대기를 가운데로 펼친 자리. 육각 칸은 30도마다 거울 대칭이라 면이 만나는 모서리에서도 이어진다
    if(u_box > 0.5){ Q = (n.z > 0.5 ? p.xy : n.x != 0.0 ? vec2(p.y, p.z) : vec2(p.x, p.z)) * 2.2; s = p.z; up = 0.45; }
    vec3 c = hexa(Q / CELL + vec2(0.5, 0.8660254)); float id = chance(floor(vec2(c.y * 2.0 + 0.5, c.z / 0.8660254 + 0.5))), blur = clamp(1.0 - px * 5.0, 0.0, 1.0); //blur: 멀어서 칸이 점보다 작아지면 무늬를 지운다
    float edge = (1.0 - smoothstep(0.035, 0.035 + max(px * 1.6, 0.05), c.x)) * blur, sweep = pow(0.5 + 0.5 * sin(s * 0.13 - u_clock * 2.4 + id * 0.9), 5.0), blink = smoothstep(0.90, 1.0, sin(u_clock * (0.7 + id * 0.8) + id * 61.0)) * blur;
    vec4 f = textureLod(u_noise, vec3(p.xy, p.z) * 0.013 + vec3(0.0, 0.0, -u_clock * 0.045), 0.0), g = textureLod(u_noise, vec3(p.xy, p.z) * 0.031 + vec3(u_clock * 0.02, 0.0, -u_clock * 0.10), 0.0); float vein = pow(1.0 - min(abs((f.g * 0.65 + g.b * 0.35) * 2.0 - 1.0) * 1.6, 1.0), 7.0);
    float curtain = exp(-up * 6.5) * (0.35 + 1.5 * max(g.r - 0.25, 0.0)), touch = u_box > 0.5 ? 0.0 : exp(-max(gap, 0.0) * 0.55), hit = 0.0, cellhit = 0.0;
    for(int i = 0; i < 8; i++){ if(float(i) >= u_n) break; vec4 q = u_hit[i]; float r = distance(p, q.xyz), o = 1.0 - q.w, b = (r - q.w * 46.0) / (1.6 + q.w * 3.0), ring = exp(-b * b) * o * o; hit += ring * 0.42 + exp(-r * r / 34.0) * o * o * o * 0.8; cellhit += exp(-r * r / 520.0) * o * o; shove += normalize((u_proj * vec4(p - q.xyz, 0.0)).xy + 1e-4) * ring * 0.010; }
    float light = u_k.y * 0.6 + rim * 0.30 + curtain * 0.42 + touch * 0.42 + hit;
    light += u_look.x * (vein * ((0.34 - 0.2 * up) * clamp(95.0 / R, 0.55, 1.0) + 0.9 * min(cellhit, 1.0)) + 0.03 * f.r + min(cellhit, 1.0) * 0.10); light += u_look.y * (edge * ((0.05 + 0.34 * sweep) * clamp(110.0 / R, 0.35, 1.0) + 0.20 * exp(-up * 4.0) + 1.3 * min(cellhit, 1.0)) + blink * 0.07 + min(cellhit, 1.0) * 0.22 * (0.4 + id));
    light *= 1.0 + 1.6 * (1.0 - u_k.z) + u_flash * 0.22; float hot = clamp(edge * sweep * u_look.y * 0.5 + vein * 0.55 * u_look.x + curtain * 0.5 + touch * 0.6 + hit * 0.8 + (1.0 - u_k.z) * 0.4, 0.0, 1.0);
    if(u_k.w > 0.0){ float th = mix(clamp((g.r - 0.22) * 1.6, 0.0, 1.0), id, u_look.y) * 0.75 + up * 0.15, keep = 1.0 - smoothstep(th - 0.02, th + 0.10, u_k.w * 1.05), burn = smoothstep(th - 0.16, th, u_k.w * 1.05) * keep; light = (light * 0.8 + edge * 0.55 * u_look.y + burn * 0.38) * keep * (1.0 - u_k.w * 0.5); hot = max(hot, burn * 0.7); } //깨질 때: 칸마다 차례로 타 없어진다
    if(u_arc.y > 0.0){ float g = fan(p.xy, 3.0), side = g - fan(p.xy, 6.0); light = (light + max(side, 0.0) * 0.6) * g * (1.0 - smoothstep(0.55, 0.9, up)); } //부채꼴 막은 양 끝이 밝고 위로 갈수록 옅다
    vec3 base = pow(u_col.rgb, vec3(2.2)), rgb = mix(base, base + (1.0 - base) * 0.62, hot); return vec4(rgb * light, clamp(light * 0.35, 0.0, 0.6));
}
void main(){
    vec3 d = normalize(v_world - u_eye), o = u_eye - u_c; vec2 uv = gl_FragCoord.xy * u_lens.zw; float wall = away(uv) / dot(d, u_front); vec2 e = roof(o, d); bool any = e.y > max(e.x, 0.0), air = u_k.x > 0.5; shove = vec2(0.0);
    vec4 q = vec4(0.0); bool front = any && e.x > 0.0 && e.x < wall && (air || o.z + d.z * e.x > -0.2), back = any && u_box < 0.5 && e.y < wall && (air || o.z + d.z * e.y > -0.2);
    if(u_m > 0.5){ front = front && !within(o + d * e.x); back = back && !within(o + d * e.y); }
    if(back) q = film(o + d * e.y, d, e.y, wall - e.y) * vec4(vec3(0.6), 0.6); if(front){ vec4 s = film(o + d * e.x, d, e.x, wall - e.x); q = vec4(s.rgb + q.rgb * (1.0 - s.a * 0.5), s.a + q.a * (1.0 - s.a)); }
    //바닥과 건물에 막이 닿는 선과 그 둘레에 비치는 빛
    vec3 P = o + d * wall; float hh = 1.0 - P.z * P.z / (u_r.y * u_r.y), k = u_r.z; if(u_box < 0.5 && hh > 0.02 && wall < u_lens.y * 0.9 && !(u_m > 0.5 && within(P))){
        hh = sqrt(hh); float w = 6.2831853 / max(k, 1.0), far = k < 0.5 ? length(P.xy) : length(P.xy) * cos(mod(atan(P.y, P.x) - u_r.w, w) - w * 0.5) / cos(w * 0.5), off = far - u_r.x * hh, px = u_pix * wall; vec3 N = cross(dFdx(P), dFdy(P)); N /= max(length(N), 1e-9); float c = dot(normalize(vec3(P.xy / (u_r.x * u_r.x), P.z / (u_r.y * u_r.y))), N);
        float line = fan(P.xy, 1.0) * clamp(0.5 - (abs(off) - 0.75) / max(px * 1.5, 0.27), 0.0, 1.0) * smoothstep(0.35, 0.75, sqrt(max(1.0 - c * c, 0.0))) * mix(1.0, 0.45, smoothstep(0.6, 2.0, P.z + u_c.z)) * (1.0 - u_k.w), edge = fan(P.xy, 12.0), halo = edge * exp(-abs(off) * 0.22) * (1.0 - smoothstep(8.0, 20.0, abs(off))) * 0.34 * (0.8 + 0.4 * textureLod(u_noise, P * 0.04 + vec3(0.0, 0.0, -u_clock * 0.15), 0.0).r) * (1.0 - u_k.w); vec3 b = pow(u_col.rgb, vec3(2.2));
        q.rgb += b * halo + (b + (1.0 - b) * 0.6) * line; q.a = max(q.a, line * 0.6);
    }
    q *= u_col.a * (1.0 - smoothstep(0.72, 1.0, distance(u_c.xy + clamp(P.xy, -u_r.x, u_r.x), u_eye.xy) / u_fog.w)); if(max(max(q.r, q.g), max(q.b, q.a)) < (u_bend > 0.5 ? 0.00002 : 0.002)) discard; //굴절시킬 때는 검은 배경에서 작은 값도 눈에 띈다
    if(u_dark > 0.5) q.rgb *= 1.0 - veilAt(u_c.xy).a;
    if(u_glow > 0.5){ float m = max(q.r, max(q.g, q.b)); gl_FragColor = vec4(pow(q.rgb, vec3(1.0 / 2.2)) * min(m, 1.0) * 0.6, 0.0); return; }
    if(u_bend > 0.5){ //막 뒤의 풍경을 조금 굴절시키고 그 위에 빛을 더한다
        vec2 at = uv; if(front || back){ vec3 n = normalize((o + d * (front ? e.x : e.y)) / vec3(u_r.x * u_r.x, u_r.x * u_r.x, u_r.y * u_r.y)); float v = 1.0 - abs(dot(n, d)); at = clamp(uv - (u_proj * vec4(n, 0.0)).xy * 0.0022 * (0.4 + 5.0 * v * v * v) * (1.0 - u_k.w) + shove, vec2(0.001), vec2(0.999)); if(away(at) / dot(d, u_front) < (front ? e.x : e.y)) at = uv; }
        gl_FragColor = vec4(pow(pow(texture2D(u_back, at).rgb, vec3(2.2)) * (1.0 - q.a) + q.rgb, vec3(1.0 / 2.2)), 1.0); return;
    }
    gl_FragColor = vec4(pow(q.rgb + 0.047, vec3(1.0 / 2.2)) - 0.249, q.a);
}
