attribute vec4 a_position;
attribute vec3 a_normal;
attribute vec4 a_color;
attribute vec4 a_emissive;

uniform mat4 u_proj;
uniform mat4 u_trans;

varying vec3 v_pos;
varying vec3 v_normal;
varying vec4 v_color;
varying vec4 v_emissive;

void main(){
    v_pos = a_position.xyz;
    v_normal = a_normal;
    v_color = a_color;
    v_emissive = a_emissive;
    gl_Position = u_proj * u_trans * vec4(a_position.xyz, 1.0);
}
