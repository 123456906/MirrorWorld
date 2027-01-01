//풀잎. 칸마다 같은 다발을 돌려 심고, 뿌리 자리의 바닥색을 이어받는다
attribute vec4 a_root; attribute vec3 a_blade; attribute vec4 i_t; uniform mat4 u_proj; uniform mat4 u_sun; uniform sampler2D u_tex; uniform vec4 u_cover; uniform float u_time; uniform float u_reach; uniform vec4 u_sunk; //u_sunk: 땅이 솟고 꺼진 네모의 가운데, 반폭, 세기

varying vec3 v_world; varying vec4 v_sun; varying vec3 v_col; varying float v_t;
uniform sampler2D u_mat; uniform vec2 u_tile;
FLOW
void main(){
    float a = i_t.z * 6.2832, c = cos(a), s = sin(a); vec2 r = vec2(c * a_root.x - s * a_root.y, s * a_root.x + c * a_root.y); r = clamp(r, -4.6, 4.6) + i_t.xy; float t = a_root.w, ph = a_blade.z + i_t.z * 9.0;
    vec2 q = r + (vec2(noise(r * 0.9, 0.0), noise(r * 0.9 + 9.0, 0.0)) - 0.5) * 2.2; float grass = texture2D(u_mat, (floor((q + 4.0) / 8.0) + 0.5) * u_tile).r * 255.0; float on = abs(grass - 2.0) < 0.5 ? 1.0 : 0.0;
    float len = a_blade.y * (0.75 + 0.6 * noise(r * 0.22, 0.0)) * on * (1.0 - smoothstep(u_reach * 0.62, u_reach, i_t.w)), g = a_blade.x + a, gust = noise(r * 0.045 - vec2(u_time * 0.55, u_time * 0.32), 0.0);
    vec2 d = vec2(cos(g), sin(g)), lean = d.yx * vec2(-1.0, 1.0) * 0.38 + vec2(0.85, 0.5) * (gust - 0.35) * 0.75 + vec2(sin(u_time * 2.1 + ph), cos(u_time * 1.7 + ph)) * 0.07;
    vec3 w = vec3(r + d * a_root.z * (0.3 + 0.7 * min(len, 1.0)) * on + lean * t * t * len, t * len * 0.92 - 0.03 - 0.27 * u_sunk.w * (1.0 - smoothstep(0.65, 0.96, max(abs(r.x - u_sunk.x), abs(r.y - u_sunk.y)) / u_sunk.z)));
    vec3 base = texture2D(u_tex, (r - u_cover.xy) * u_cover.z).rgb; v_col = base * mix(0.80, 1.16 + 0.14 * sin(ph * 3.0), t) * vec3(1.0 + 0.10 * t, 1.0 + 0.05 * t, 1.0 - 0.10 * t); v_t = t;
    v_world = w; v_sun = u_sun * vec4(w + vec3(0.0, 0.0, 0.25), 1.0); gl_Position = u_proj * vec4(w, 1.0);
}
