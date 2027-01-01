attribute vec4 a_position;
attribute vec3 a_normal;
attribute vec4 a_color;

uniform mat4 u_projView;

varying vec3 v_normal;
varying vec4 v_color;
varying float v_depth;

void main(){
    v_normal = a_normal;
    v_color = a_color;
    v_depth = -a_position.z;
    gl_Position = u_projView * a_position;
}
