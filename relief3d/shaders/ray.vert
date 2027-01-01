//공격 레이저 하나를 감싸는 상자. 둘레를 비추는 빛과 옆으로 뻗는 가시까지 들도록 여유를 둔다
attribute vec3 a_pos; attribute vec4 i_a; attribute vec4 i_b; attribute vec4 i_c; attribute vec4 i_d; attribute vec4 i_out; attribute vec4 i_band; attribute vec4 i_core; uniform mat4 u_proj; uniform mat4 u_sun; uniform vec3 u_eye; uniform float u_pix; uniform float u_glow;
flat varying vec4 v_a; flat varying vec4 v_b; flat varying vec4 v_c; flat varying vec4 v_d; flat varying vec4 v_out; flat varying vec4 v_band; flat varying vec3 v_core; flat varying vec4 v_x; flat varying vec3 v_y; varying vec3 v_world; varying vec4 v_sun;
void main(){
    vec3 x = i_b.xyz - i_a.xyz; float l = length(x); x = l > 0.01 ? x / l : vec3(1.0, 0.0, 0.0); vec3 y = normalize(cross(x, vec3(0.0, 0.0, 1.0))), z = cross(x, y); float R = i_a.w, tip = i_b.w;
    float m = max(max(R * 3.7, u_glow > 0.5 ? 0.0 : R * 3.0 + 4.0), i_c.z) + u_pix * 2.0 * (distance(i_a.xyz, u_eye) + l); float s = a_pos.x < 0.0 ? -m : l + tip + m; vec3 p = i_a.xyz + x * s + (y * a_pos.y + z * a_pos.z) * m;
    v_a = i_a; v_b = i_b; v_c = i_c; v_d = i_d; v_out = i_out; v_band = i_band; v_core = i_core.rgb; v_x = vec4(x, l); v_y = y; v_world = p; v_sun = u_sun * vec4(p, 1.0); gl_Position = u_proj * vec4(p, 1.0);
}
