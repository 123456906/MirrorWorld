//스프라이트 보기: 게임의 기본 정점 셰이더와 같다. u_projTrans가 바닥을 보는 3D 카메라다
attribute vec4 a_position; attribute vec4 a_color; attribute vec2 a_texCoord0; attribute vec4 a_mix_color; uniform mat4 u_projTrans;
varying vec4 v_color; varying vec4 v_mix_color; EACH varying vec2 v_texCoords; varying vec2 v_world; //EACH: Sprites가 sample이나 centroid로 바꾼다. 둘 다 그림의 가장자리에서 옆 그림의 색을 읽지 않게 한다
void main(){ v_color = vec4(a_color.rgb, a_color.a * (255.0 / 254.0)); v_mix_color = vec4(a_mix_color.rgb, a_mix_color.a * (255.0 / 254.0)); v_texCoords = a_texCoord0; v_world = a_position.xy; gl_Position = u_projTrans * a_position; }
