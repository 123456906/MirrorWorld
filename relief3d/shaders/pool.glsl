//지형 유체의 바닥 모양과 물결. 정점 셰이더와 조각 셰이더가 같은 식을 쓴다
uniform sampler2D u_shore; uniform sampler2D u_tone; uniform vec4 u_cover; uniform vec2 u_world; uniform float u_time;
const float LEVEL = -0.35; //잔잔한 수면 높이
float cover(vec2 p){ return texture2D(u_shore, (p - u_cover.xy) * u_cover.z).r; }
vec4 toneAt(vec2 p){ return texture2D(u_tone, (p + 4.0) * u_world); } //rgb 유체 색, a 깊이 / 8
float bedAt(vec2 p){ float m = cover(p); return LEVEL * smoothstep(0.10, 0.50, m) - toneAt(p).a * 8.0 * smoothstep(0.50, 0.97, m); }
float g_px = 0.0; //화면 한 점이 덮는 폭. 한 점보다 잔 물결은 지워 멀리서 격자처럼 어른거리지 않게 한다
float calmed(float k){ k *= g_px; return exp(-k * k * 0.30); }
//반환: 높이, 기울기 x, 기울기 y. visc가 클수록 느리고 완만하다
vec3 swell(vec2 p, float visc){
    float t = u_time * mix(1.0, 0.22, visc), s = mix(1.0, 0.62, visc); vec3 o = vec3(0.0); vec2 d; float k, a, f;
    d = vec2(0.80, 0.60); k = 0.42 * s; a = 0.070 * calmed(k); f = k * dot(p, d) - 1.55 * t; o += vec3(a * sin(f), a * k * cos(f) * d);
    d = vec2(-0.45, 0.89); k = 0.67 * s; a = 0.045 * calmed(k); f = k * dot(p, d) - 1.95 * t + 1.3; o += vec3(a * sin(f), a * k * cos(f) * d);
    d = vec2(0.96, -0.28); k = 1.05 * s; a = 0.028 * calmed(k); f = k * dot(p, d) - 2.45 * t + 4.1; o += vec3(a * sin(f), a * k * cos(f) * d);
    d = vec2(-0.71, -0.70); k = 1.62 * s; a = 0.016 * calmed(k); f = k * dot(p, d) - 3.10 * t + 2.2; o += vec3(a * sin(f), a * k * cos(f) * d);
    return o * mix(1.0, 1.5, visc);
}
