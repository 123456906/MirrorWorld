attribute vec3 a_position;
attribute vec3 a_normal;

uniform mat4 u_proj;
uniform mat4 u_trans;

varying vec3 v_pos;
varying vec3 v_normal;

void main(){
    v_pos = a_position;
    v_normal = a_normal;
    gl_Position = u_proj * u_trans * vec4(a_position, 1.0);
}
