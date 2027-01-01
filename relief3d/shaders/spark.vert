//불티와 알갱이: 꼬리에서 머리까지 이은 띠. 폭이 눈을 향한다. v_q: 굵기를 단위로 잰 자리(가로, 꼬리에서 잰 세로), v_len: 굵기를 단위로 잰 길이
attribute vec2 a_quad; attribute vec4 i_a; attribute vec4 i_b; attribute vec4 i_col; uniform mat4 u_proj; uniform vec3 u_eye; uniform float u_pix;
varying vec2 v_q; flat varying vec4 v_col; flat varying float v_lit; flat varying float v_len;
void main(){
    vec3 way = i_b.xyz - i_a.xyz; float l = max(length(way), 1e-4); way /= l; vec3 d = (i_a.xyz + i_b.xyz) * 0.5 - u_eye; float t = length(d), w = max(i_a.w, u_pix * t * 0.8), y = mix(-3.0 * w, l + 3.0 * w, a_quad.y); vec3 side = cross(way, d); side /= max(length(side), 1e-4);
    v_q = vec2(a_quad.x * 3.0, y / w); v_len = l / w; v_col = i_col; v_lit = i_b.w * min(i_a.w / (u_pix * t * 0.8), 1.0); gl_Position = u_proj * vec4(i_a.xyz + way * y + side * a_quad.x * 3.0 * w - d / t * 0.15, 1.0);
}
