attribute vec4 a_position; uniform mat4 u_projTrans; uniform vec3 u_area; varying vec2 v_world;
void main(){ v_world = u_area.xy + a_position.xy / u_area.z; gl_Position = u_projTrans * vec4(v_world, 0.0, 1.0); }
