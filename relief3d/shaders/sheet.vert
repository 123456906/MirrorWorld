attribute vec4 a_position; attribute vec4 a_color; attribute vec2 a_texCoord0; attribute vec4 a_mix_color; uniform mat4 u_proj; uniform mat4 u_sun;
varying vec2 v_uv; varying vec4 v_col; varying vec4 v_mix; varying vec4 v_sun; varying vec3 v_world;
void main(){ v_uv = a_texCoord0; v_col = a_color; v_mix = a_mix_color; v_world = a_position.xyz; v_sun = u_sun * a_position; gl_Position = u_proj * a_position; }
