attribute vec2 a_pos; attribute vec4 i_t; uniform mat4 u_proj; uniform mat4 u_sun; uniform float u_bed; uniform vec3 u_eye;
varying vec3 v_world; varying vec4 v_sun; varying vec2 v_kind;
POOL
//i_t: 자리, 종류 + 한 변의 칸 수 * 8, 빛나는 정도
void main(){
    float side = floor(i_t.z / 8.0), kind = i_t.z - side * 8.0; vec2 p = i_t.xy + (a_pos - 0.5) * 8.0 * max(side, 1.0); float b = bedAt(p), visc = kind > 0.5 && kind < 2.5 || kind > 3.5 ? 1.0 : 0.0;
    float z = u_bed > 0.5 ? b - 0.35 * smoothstep(0.0, 0.25, LEVEL - b) : LEVEL + swell(p, visc).x * smoothstep(0.70, 1.0, cover(p));
    v_kind = vec2(kind, i_t.w); v_world = vec3(p, z); v_sun = u_sun * vec4(v_world, 1.0); gl_Position = u_proj * vec4(u_bed < 0.5 ? v_world + (u_eye - v_world) * 0.002 : v_world, 1.0);
}
