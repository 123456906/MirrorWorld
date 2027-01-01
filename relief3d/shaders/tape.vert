//총알의 꼬리와 번개. 폭이 눈을 향하는 띠로, 가로 자리는 굵기를 단위로 3까지다. 종류: 0 빛, 1 불, 2 연기와 김, 3 번개
attribute vec3 a_pos; attribute vec2 a_at; attribute vec4 a_col; attribute vec3 a_more; uniform mat4 u_proj; uniform mat4 u_sun; varying vec2 v_at; varying vec4 v_col; varying float v_wide; flat varying float v_seed; flat varying float v_kind; varying vec3 v_world; varying vec4 v_sun;
void main(){ v_at = vec2(a_at.x * a_more.y, a_at.y); v_col = a_col; v_seed = a_more.x; v_kind = a_more.z; v_wide = a_more.y; v_world = a_pos; v_sun = u_sun * vec4(a_pos, 1.0); gl_Position = u_proj * vec4(a_pos, 1.0); }
