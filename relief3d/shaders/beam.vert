//광선 하나를 감싸는 상자. 광선을 따라 누워 있고, 광석을 캐는 광선은 튀는 불티와 둘레에 비치는 빛까지 들도록 여유를 둔다
attribute vec3 a_pos; attribute vec4 i_a; attribute vec4 i_b; attribute vec4 i_c; attribute vec4 i_col; attribute vec4 i_core; attribute vec4 i_ore; uniform mat4 u_proj; uniform mat4 u_sun; uniform vec3 u_eye; uniform float u_pix;
flat varying vec4 v_a; flat varying vec4 v_b; flat varying vec4 v_c; flat varying vec4 v_col; flat varying vec3 v_core; flat varying vec4 v_ore; flat varying vec4 v_x; flat varying vec3 v_y; varying vec3 v_world; varying vec4 v_sun;
void main(){
    vec3 x = i_b.xyz - i_a.xyz; float l = max(length(x), 0.01); x /= l; vec3 y = normalize(abs(x.z) < 0.9 ? cross(x, vec3(0.0, 0.0, 1.0)) : cross(x, vec3(1.0, 0.0, 0.0))), z = cross(x, y);
    float m = i_ore.a > 0.25 ? 14.0 : max(i_c.x, i_c.z) * 1.6 + u_pix * 2.0 * (distance(i_a.xyz, u_eye) + l); vec3 p = (i_a.xyz + i_b.xyz) * 0.5 + x * a_pos.x * (l * 0.5 + m) + (y * a_pos.y + z * a_pos.z) * m;
    v_a = i_a; v_b = i_b; v_c = i_c; v_col = i_col; v_core = i_core.rgb; v_ore = i_ore; v_x = vec4(x, l); v_y = y; v_world = p; v_sun = u_sun * vec4(p, 1.0); gl_Position = u_proj * vec4(p, 1.0);
}
