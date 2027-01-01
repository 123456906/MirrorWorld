//건설 광선: 유닛의 앞머리에서 짓는 자리까지 퍼지는 네모뿔 모양의 빛. 색, 짙기, 흐르는 줄무늬는 게임의 건설 광선 셰이더(buildbeam)에서 가져왔다
//v_a: 꼭대기와 밑면 한 변의 절반, v_b: 밑면의 가운데와 씨앗
uniform sampler2D u_zbuf; uniform vec4 u_lens; uniform vec3 u_front; uniform float u_glow; uniform float u_pix; uniform float u_dark; uniform float u_tick;
flat varying vec4 v_a; flat varying vec4 v_b; flat varying vec4 v_col;
//눈에서 나간 선이 선분에 가장 가까이 지나는 거리(x), 선분에서의 자리(y), 눈까지의 거리(z)
vec3 pass(vec3 d, vec3 A, vec3 x, float L){ vec3 w = u_eye - A; float b = dot(d, x), e = dot(x, w), dd = dot(d, w), s = clamp((e - dd * b) / max(1.0 - b * b, 0.0004), 0.0, L), t = s * b - dd; return vec3(length(w + d * t - x * s), s, t); }
//유닛에서 짓는 자리로 흐르는 줄: 열에 셋이 밝다. soft: 화면 한 점이 덮는 폭
float flow(float h, float soft){ float g = fract(h / 2.4 - u_tick / 36.0), w = clamp(soft / 2.4, 0.02, 0.5); return mix(smoothstep(0.0, w, g) * (1.0 - smoothstep(0.3, 0.3 + w, g)), 0.3, smoothstep(0.25, 0.5, w)); }
void main(){
    vec3 d = normalize(v_world - u_eye), A = v_a.xyz, B = v_b.xyz, x = B - A; float s = v_a.w, L = max(length(x), 0.01), z = texture2D(u_zbuf, gl_FragCoord.xy * u_lens.zw).r, wall = u_lens.x * u_lens.y / (u_lens.y - z * (u_lens.y - u_lens.x)) / dot(d, u_front); x /= L;
    float t0 = -1e6, t1 = 1e6, near = 1e6; vec3 n0 = vec3(0.0), n1 = vec3(0.0), P = u_eye + d * wall; //t0 t1: 뿔에 들어가고 나오는 자리, near: 뒤의 표면에서 뿔의 옆면까지의 거리(안쪽이면 양수)
    for(int i = 0; i < 4; i++){
        vec2 e = i == 0 ? vec2(1.0, 0.0) : i == 1 ? vec2(0.0, 1.0) : i == 2 ? vec2(-1.0, 0.0) : vec2(0.0, -1.0); vec3 a = B + vec3(e * s - e.yx * s, 0.0) - A, b = B + vec3(e * s + e.yx * s, 0.0) - A, N = cross(a, b); N /= max(length(N), 1e-6); if(dot(N, B - A) > 0.0) N = -N;
        float den = dot(N, d), t = dot(N, A - u_eye) / (abs(den) < 1e-6 ? 1e-6 : den); if(den < 0.0){ if(t > t0){ t0 = t; n0 = N; } }else if(t < t1){ t1 = t; n1 = N; } near = min(near, -dot(N, P - A));
    }
    float down = (B.z - u_eye.z) / (abs(d.z) < 1e-6 ? -1e-6 : d.z); bool lid = false; if(d.z > 0.0){ if(down > t0){ t0 = down; lid = true; } }else t1 = min(t1, down + 0.4);
    vec3 col = v_col.rgb; float a = 0.0, hot = 0.0, beat = 0.37 + abs(sin(u_tick / 15.0)) * 0.05; bool in_ = t1 > t0;
    if(in_){
        float px = u_pix * max(t0, 1.0);
        if(t0 > 0.0 && t0 < wall && !lid){ float h = dot(u_eye + d * t0 - A, x); a += (beat * 0.50 + 0.16 * flow(h, px)) * (0.75 + 0.6 * pow(1.0 - abs(dot(n0, d)), 2.0)); }
        if(t1 > 0.0 && t1 < wall){ float h = dot(u_eye + d * t1 - A, x); a += (beat * 0.32 + 0.10 * flow(h, px)) * (0.75 + 0.6 * pow(1.0 - abs(dot(n1, d)), 2.0)); }
    }
    if(z < 0.99999 && near > 0.0 && P.z > B.z - 0.5 && P.z < A.z){ float h = dot(P - A, x); a += 0.10 + 0.14 * flow(h, u_pix * wall); } //뿔 안에 든 땅과 건물에 비치는 빛
    if(z < 0.99999 && P.z > B.z - 0.5 && P.z < A.z){ float w = max(0.22, u_pix * wall), line = 1.0 - smoothstep(w * 0.5, w * 1.3, abs(near)); a = max(a, line * 0.55); hot = max(hot, line * 0.4); }
    for(int i = 0; i < 4; i++){ vec3 c = B + vec3(i < 2 ? s : -s, i == 0 || i == 3 ? s : -s, 0.0) - A; float l = length(c); vec3 q = pass(d, A, c / l, l); float w = max(0.20, u_pix * max(q.z, 0.0) * 0.8), g = q.x / w, k = exp(-g * g) * step(0.0, q.z) * clamp((wall - q.z) / 0.4 + 0.6, 0.0, 1.0); a = max(a, k * 0.85); hot = max(hot, k * 0.5); }
    vec3 w = A - u_eye; float t = dot(w, d), q = length(w - d * t), k = clamp((wall - t) / 0.9 + 0.9, 0.0, 1.0) * step(0.0, t), size = 0.75 + 0.35 * abs(sin(u_tick / 2.2)); a = max(a, max((1.0 - smoothstep(size * 0.7, size, q)), exp(-q * q / (size * size * 2.0)) * 0.6) * k); hot = max(hot, (1.0 - smoothstep(size * 0.3, size * 0.9, q)) * k);
    a *= v_col.a * (1.0 - smoothstep(0.72, 1.0, distance(B.xy, u_eye.xy) / u_fog.w)); if(a < 0.004) discard; a = min(a, 1.0);
    vec3 c = pow(mix(col, vec3(1.0), hot * 0.6), vec3(1.0 / 1.5));
    if(u_glow > 0.5){ gl_FragColor = vec4(c * a * (0.10 + hot * 0.35), 0.0); return; }
    if(u_dark > 0.5){ vec4 v = veilAt(B.xy); c = c * (1.0 - v.a) + v.rgb; }
    gl_FragColor = vec4(c * a, a * 0.55);
}
