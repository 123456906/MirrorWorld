//총알 하나를 감싸는 상자. 둘레의 번짐까지 들도록 여유를 둔다. LAMP: 둘레의 표면에 비치는 빛만 그리는 판. 빛이 닿는 거리만큼 감싼다
attribute vec3 a_pos; attribute vec4 i_a; attribute vec4 i_b; attribute vec4 i_c; attribute vec4 i_d; attribute vec4 i_e; attribute vec4 i_out; attribute vec4 i_core; uniform mat4 u_proj; uniform mat4 u_sun; uniform vec3 u_eye; uniform float u_pix; uniform float u_glow;
flat varying vec4 v_a; flat varying vec4 v_b; flat varying vec4 v_c; flat varying vec4 v_d; flat varying vec4 v_e; flat varying float v_mat; flat varying vec4 v_out; flat varying vec4 v_core; flat varying vec3 v_x; varying vec3 v_world; varying vec4 v_sun;
void main(){
    float l = length(i_b.xyz), px = u_pix * distance(i_a.xyz, u_eye); vec3 y = i_b.xyz / max(l, 1e-4), x = normalize(cross(y, vec3(0.0, 0.0, 1.0))), z = cross(x, y); float R = max(min(i_b.w, i_a.w), px * 0.5), m = max(R * (i_e.y > 0.0 ? 4.6 : i_e.x + i_e.z > 0.0 ? 3.2 : i_d.x + i_e.w > 0.0 || i_c.z > 0.5 ? 2.6 : 0.0), i_e.x > 0.0 ? i_b.w * 0.9 : 0.0) + px * 2.0;
#ifdef LAMP
    vec3 p = i_a.xyz + (x * a_pos.x + z * a_pos.z) * i_d.y + y * a_pos.y * (i_d.y > 0.0 ? max(l - R, 0.0) + i_d.y : 0.0);
#else
    vec3 p = i_a.xyz + x * a_pos.x * (i_b.w + m) + y * a_pos.y * (l + m) + z * a_pos.z * (i_a.w + m);
#endif
    v_a = i_a; v_b = vec4(y, l); v_c = i_c; v_d = vec4(i_d.xyz, i_b.w); v_e = i_e; v_mat = i_d.w; v_out = i_out; v_core = i_core; v_x = x; v_world = p; v_sun = u_sun * vec4(p, 1.0); gl_Position = u_proj * vec4(p, 1.0);
}
