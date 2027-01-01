//보호막 하나를 감싸는 상자. 막 둘레의 바닥에 비치는 빛까지 들도록 여유를 둔다
attribute vec3 a_pos; uniform mat4 u_proj; uniform mat4 u_sun; uniform vec3 u_c; uniform vec4 u_r; uniform float u_box; varying vec3 v_world; varying vec4 v_sun;
void main(){ vec3 p = u_c + a_pos * (vec3(u_r.x, u_r.x, u_r.y) * 1.02 + vec3(vec2(u_box > 0.5 ? 1.0 : 21.0), 0.0)); v_world = p; v_sun = u_sun * vec4(p, 1.0); gl_Position = u_proj * vec4(p, 1.0); }
