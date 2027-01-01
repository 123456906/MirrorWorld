//유체 표면 격자. 물결 높이는 여기서, 잔물결은 조각 셰이더에서 만든다
attribute vec2 a_pos;
attribute vec4 i_a; attribute vec4 i_m; attribute vec4 i_uv; attribute vec4 i_f; attribute vec4 i_g; attribute vec4 i_col;
uniform mat4 u_proj; uniform mat4 u_sun; uniform float u_time;
varying vec4 v_sun; varying vec3 v_world; varying vec2 v_uv; varying vec4 v_col; varying vec4 v_f; varying vec4 v_g; varying vec2 v_l; varying float v_wall;
FLOW
void main(){
    vec2 l = a_pos - 0.5; vec2 p = i_a.xy + vec2(dot(i_m.xy, l), dot(i_m.zw, l));
    vec4 fl = flowAt(p, i_f, i_g); float z = i_a.z + wave(fl, i_f.w) * i_a.w;
    v_l = l; v_uv = vec2(mix(i_uv.x, i_uv.z, a_pos.x), mix(i_uv.w, i_uv.y, a_pos.y)); v_col = i_col; v_f = i_f; v_g = i_g; v_world = vec3(p, z); v_sun = u_sun * vec4(v_world, 1.0); v_wall = i_a.w;
    gl_Position = u_proj * vec4(v_world, 1.0);
}
