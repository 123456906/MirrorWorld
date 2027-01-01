//건설 광선의 네모뿔을 감싸는 상자
attribute vec3 a_pos; attribute vec4 i_a; attribute vec4 i_b; attribute vec4 i_col; uniform mat4 u_proj; uniform mat4 u_sun;
flat varying vec4 v_a; flat varying vec4 v_b; flat varying vec4 v_col; varying vec3 v_world; varying vec4 v_sun;
void main(){
    vec3 lo = min(i_a.xyz, i_b.xyz - vec3(i_a.w, i_a.w, 0.0)) - 1.6, hi = max(i_a.xyz, i_b.xyz + vec3(i_a.w, i_a.w, 0.0)) + 1.6, p = mix(lo, hi, a_pos * 0.5 + 0.5);
    v_a = i_a; v_b = i_b; v_col = i_col; v_world = p; v_sun = u_sun * vec4(p, 1.0); gl_Position = u_proj * vec4(p, 1.0);
}
