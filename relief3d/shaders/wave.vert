//고리 효과 하나를 감싸는 상자
attribute vec3 a_pos; attribute vec4 i_a; attribute vec4 i_b; attribute vec4 i_c; attribute vec4 i_col; uniform mat4 u_proj; uniform mat4 u_sun;
flat varying vec4 v_a; flat varying vec4 v_b; flat varying vec4 v_c; flat varying vec4 v_col; varying vec3 v_world; varying vec4 v_sun;
void main(){
    vec3 h = vec3(i_a.w, i_a.w, i_b.y), p = i_a.xyz + a_pos * h * 1.02;
    v_a = i_a; v_b = i_b; v_c = i_c; v_col = vec4(pow(i_col.rgb, vec3(2.2)), i_col.a); v_world = p; v_sun = u_sun * vec4(p, 1.0); gl_Position = u_proj * vec4(p, 1.0);
}
