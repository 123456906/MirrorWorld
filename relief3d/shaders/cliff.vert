attribute vec3 a_pos; attribute vec3 a_nrm; attribute vec4 a_col; attribute vec3 a_info; uniform mat4 u_proj; uniform mat4 u_sun; uniform float u_high;
varying vec3 v_world; varying vec4 v_sun; varying vec3 v_n; varying vec4 v_col; varying vec3 v_info; varying float v_z;
void main(){ vec3 p = vec3(a_pos.xy, a_pos.z * (a_pos.z > 0.0 ? u_high : 1.0)); v_world = p; v_n = a_nrm; v_col = a_col; v_info = a_info; v_sun = u_sun * vec4(p + a_nrm * 0.20, 1.0); gl_Position = u_proj * vec4(p, 1.0); v_z = gl_Position.z * 0.5 + 0.5; }
