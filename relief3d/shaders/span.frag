//빛의 다리. 재료는 빛뿐이다: 하얀 심과 색 띠와 번짐으로 된 네온 줄, 비치는 빛판, 그 위를 흐르는 화살표와 데이터 조각과 주사선
//색과 화살표의 모양, 자리, 깜박이는 때는 게임의 그림과 계산을 따른다. v_p: 길이를 따라 간 거리, 줄의 축에서 벗어난 거리(빛판은 가운데에서의 거리), 층, 부위
uniform sampler2D u_zbuf; uniform sampler3D u_noise; uniform vec4 u_lens; uniform vec3 u_front; uniform float u_glow; uniform float u_pix; uniform float u_dark; uniform float u_clock;
varying vec4 v_p; varying vec3 v_n; flat varying vec4 v_col; flat varying vec4 v_d; flat varying vec4 v_l;
float chance(float a){ return fract(sin(a * 91.345) * 47453.5453); }
float bell(float a){ return exp(-a * a); }
//가는 줄무늬. x가 1 늘 때마다 한 줄, soft: 화면 한 점이 덮는 폭
float rule(float x, float wide, float soft){ float g = abs(fract(x) - 0.5), k = clamp(soft, 0.001, 1.0); return mix(1.0 - smoothstep(wide, wide + k, g), wide * 2.0, smoothstep(0.35, 0.8, k)); }
vec4 tube(float r, float px, vec3 body, float core, float band, float halo, float heat){ //네온 줄: 심, 띠, 번짐. heat: 심이 하얗게 달아오른 정도(전력이 없으면 색만 남는다)
    float w1 = max(core, px * 0.55), w2 = max(band, px * 0.85), a = bell(r / w1) * min(core / (px * 0.55 + 1e-4), 1.0), b = bell(r / w2) * min(band / (px * 0.85 + 1e-4), 1.0), g = exp(-r * 2.1) * (1.0 - smoothstep(halo * 0.6, halo, r)); vec3 deep = body * body;
    return vec4(mix(body, vec3(1.0), 0.86 * heat) * a + mix(deep, body, 0.65) * 1.05 * b * (1.0 - a) + deep * g * 0.42, clamp(a + b * 0.85, 0.0, 1.0));
}
//눈에서 나간 선이 선분에 가장 가까이 지나는 거리(x)와 눈까지의 거리(y)
vec2 pass(vec3 d, vec3 A, vec3 B){ vec3 x = B - A, w = u_eye - A; float l = length(x); x /= l; float b = dot(d, x), e = dot(x, w), dd = dot(d, w), s = clamp((e - dd * b) / max(1.0 - b * b, 0.0004), 0.0, l), t = s * b - dd; return vec2(length(w + d * t - x * s), t); }
void main(){
    float part = v_p.w, s = v_p.x, r = length(vec2(max(abs(v_p.z) - v_l.w, 0.0), v_p.y)), T = u_clock, L = v_l.x, seed = v_l.y; vec3 to = v_world - u_eye; float t = length(to); vec3 d = to / t; float px = u_pix * t;
    float z = texture2D(u_zbuf, gl_FragCoord.xy * u_lens.zw).r, wall = u_lens.x * u_lens.y / (u_lens.y - z * (u_lens.y - u_lens.x)) / dot(d, u_front); vec3 body = v_col.rgb, deep = body * body; vec4 c = vec4(0.0);
    float on_ = part < 19.5 ? v_d.z : 1.0, beat = on_ * bell((fract(s / 38.0 - T * 0.75 + seed) - 0.5) * 38.0 / 2.6), hum = 0.94 + 0.06 * sin(T * 9.0 + seed * 20.0); //흐르는 맥동과 네온의 떨림
    if(part < 0.5){ //빛판
        float y = v_p.y, grazing = pow(1.0 - abs(dot(normalize(v_n), d)), 3.0), fs = max(length(vec2(dFdx(s), dFdy(s))), 1e-4);
        vec4 n = textureLod(u_noise, vec3(s * 0.031 - T * 0.55, y * 0.21 + seed, T * 0.07), 0.0); float a = 0.20 + 0.16 * smoothstep(0.8, 2.06, abs(y)) + 0.30 * grazing, glow = 0.0;
        a += 0.10 * smoothstep(0.50, 0.72, n.g); a += 0.07 * rule(s * 1.6 - T * 2.4, 0.14, fs * 1.6); a += 0.14 * beat;
        float lane = floor((y + 2.0) * 1.75), in_ = abs(fract((y + 2.0) * 1.75) - 0.5), speed = 9.0 + 9.0 * chance(lane + seed * 7.0), len = 1.2 + 2.4 * chance(lane * 3.1 + seed), at = (s - T * speed) / len + chance(lane * 1.7) * 9.0, on = step(0.66, chance(floor(at) + lane * 17.0 + floor(seed * 50.0))); //데이터 조각: 줄마다 빠르기와 길이가 다르다
        glow += v_d.z * on * (1.0 - smoothstep(0.16, 0.16 + clamp(px * 1.75, 0.02, 0.4), in_)) * smoothstep(0.0, 0.08, fract(at)) * (1.0 - smoothstep(0.80, 0.90, fract(at))) * 0.55 * (1.0 - smoothstep(0.10, 0.35, px));
        vec2 lift = d.xy / min(d.z, -0.22) * 0.45; float k = floor((s - 4.0) / 4.0), x = s - 6.0 - 4.0 * k; //화살표: 게임과 같은 자리와 깜박임
        float e = max(max(abs(x) - 1.0, abs(y) - 2.0), (x + abs(y) - 1.75) * 0.7071), many = floor((L - 8.0) / 4.0 + 0.01), show = (sin((k - v_d.x) / v_d.y) * 0.5 + 0.5) * v_d.z * step(0.0, k) * step(k, many - 0.5), soft = clamp(px, 0.03, 0.6);
        float fill = 1.0 - smoothstep(-soft, soft, e), rim = bell((e + 0.12) / max(0.13, px * 0.8)); glow += show * (fill * (0.52 + 0.16 * rule(s * 3.0, 0.25, fs * 3.0)) + rim * 0.60);
        vec3 col = mix(deep, body, 0.55); c = vec4(col * a + mix(body, vec3(1.0), 0.35) * glow, clamp(a * 0.55 + glow * 0.7, 0.0, 1.0)); c *= smoothstep(0.0, 0.5, s - 3.0) * smoothstep(0.0, 0.5, L - 3.0 - s);
    }
    else if(part < 2.5) c = tube(r, px, body, 0.15, 0.46, 2.0, v_d.z) * (0.90 + 0.75 * beat) * hum;
    else if(part < 4.5){ float w = v_p.z, a = (1.0 - w) * (1.0 - w) * (0.26 + 0.20 * beat) * (0.72 + 0.28 * rule(s * 1.1 + 0.3, 0.2, px * 1.1)) * smoothstep(3.0, 4.8, s) * smoothstep(3.0, 4.8, L - s); c = vec4(mix(deep, body, 0.3) * a, a * 0.25); }
    else if(part < 6.5) c = tube(r, px, body, 0.17, 0.48, 2.0, v_d.z) * 1.15 * hum;
    else if(part < 7.5){ float h = v_l.w, a = bell(v_p.y / (2.6 + h * 0.35)) * 0.30 / (1.0 + h * h * 0.012) * (0.8 + 0.5 * beat) * smoothstep(0.0, 4.0, s + 2.0) * smoothstep(0.0, 4.0, L + 2.0 - s); c = vec4(deep * a, 0.0); }
    else if(part < 13.5){ float w = v_p.z, a = (1.0 - w * 0.75) * (0.15 + 0.10 * beat) * (0.65 + 0.35 * rule(v_world.z * 2.2 - T * 1.5, 0.22, px * 2.2)) + bell((1.0 - w) * 2.6 / max(0.10, px * 0.8)) * 0.55; a *= smoothstep(3.0, 4.8, s) * smoothstep(3.0, 4.8, L - s); c = vec4(mix(deep, body, 0.5) * a, a * 0.35); }
    else if(part < 14.5) c = tube(r, px, body, 0.09, 0.26, 1.1, 1.0) * v_d.z * smoothstep(0.0, 3.0, s - 4.0) * smoothstep(0.0, 3.0, L - 4.0 - s);
    else if(part < 20.5){ //귀를 깎은 네모 고리. 여덟 변 가운데 가장 가까운 것
        vec2 n = vec2(1e6, 0.0); float h = v_d.w, k = h - v_l.z; for(int i = 0; i < 4; i++){ vec2 u = i == 0 ? vec2(1.0, 0.0) : i == 1 ? vec2(0.0, 1.0) : i == 2 ? vec2(-1.0, 0.0) : vec2(0.0, -1.0), v = vec2(-u.y, u.x); vec3 A = v_d.xyz + vec3(u * h - v * k, 0.0), B = v_d.xyz + vec3(u * h + v * k, 0.0), C = v_d.xyz + vec3(v * h + u * k, 0.0); vec2 m = pass(d, A, B), o = pass(d, B, C); if(m.x < n.x) n = m; if(o.x < n.x) n = o; }
        t = n.y; px = u_pix * max(t, 1.0); c = tube(n.x, px, body, 0.13, 0.40, 2.0, 1.0) * hum * step(0.0, t);
    }
    else{ float w = v_p.z, a = (0.20 + 0.34 * pow(abs(w * 2.0 - 1.0), 2.0)) * (0.70 + 0.30 * rule(w * 4.0 - T * 1.2, 0.24, px * 4.0)) * (0.75 + 0.25 * rule(s * 0.9 + T * 0.4, 0.3, px * 0.9)) * smoothstep(0.05, 0.6, v_l.w); c = vec4(mix(deep, body, 0.35) * a * 1.25, a * 0.10); }
    float soft = part < 0.5 ? 0.10 : part > 6.5 && part < 7.5 ? 0.6 : max(0.45, px); c *= clamp((wall - t) / soft + (part > 19.5 && part < 20.5 ? 2.0 : 0.5), 0.0, 1.0);
    float keep = v_col.a * (1.0 - smoothstep(0.72, 1.0, distance(v_world.xy, u_eye.xy) / u_fog.w)); if(u_dark > 0.5) keep *= 1.0 - 0.5 * veilAt(v_world.xy).a; c *= keep;
    if(max(max(c.r, c.g), max(c.b, c.a)) < 0.003) discard;
    if(u_glow > 0.5){ gl_FragColor = vec4(c.rgb * (part < 0.5 ? 0.10 : part > 6.5 && part < 7.5 ? 0.0 : 0.26), 0.0); return; }
    gl_FragColor = c;
}
