attribute vec4 a_spot; attribute vec2 a_pic; attribute vec3 a_dir; //16바이트로 담은 정점: x y(1/16픽셀) z(1/256) 그늘(0~255), 그림 자리(1/16픽셀), 법선(127)
attribute vec4 i_a; attribute vec4 i_m; attribute vec2 i_s; attribute vec4 i_col; attribute vec4 i_mix; attribute float i_base; attribute float i_veil;
uniform mat4 u_proj; uniform mat4 u_sun; uniform vec2 u_size; uniform vec4 u_uv; uniform float u_mode; uniform vec4 u_uvn; uniform vec3 u_eye;
uniform float u_loop; uniform float u_asm; uniform vec3 u_sw; //u_asm: 부품을 조립한 모델(1 가까운 메시, 3 먼 거리 메시, 2와 4는 거기에 입히는 팀 색). u_sw: 재료 칸의 크기(그림에 대한 비율)와 한 줄의 칸 수
/* 궤도 고리 위의 한 점. h: 반길이와 반높이, s: 윗면 뒤끝에서 앞으로 잰 길이. 반환: 앞뒤, 위아래, 바깥 방향 */
float around(vec2 h){ float r = min(h.x, h.y); return 4.0 * (h.x - r) + 4.0 * (h.y - r) + 6.2831853 * r; }
vec4 onLoop(float s, vec2 h){
    float r = min(h.x, h.y), a = 2.0 * (h.x - r), b = 2.0 * (h.y - r), q = 1.5707963 * r; s = mod(s, 2.0 * (a + b) + 4.0 * q); float f = 1.0;
    if(s >= a + b + 2.0 * q){ s -= a + b + 2.0 * q; f = -1.0; } /* 아래쪽 절반은 위쪽 절반을 반 바퀴 돌린 것 */
    vec2 p, n; float g;
    if(s < a){ p = vec2(s - a * 0.5, h.y); n = vec2(0.0, 1.0); }
    else if(s < a + q){ g = (s - a) / r; n = vec2(sin(g), cos(g)); p = vec2(a * 0.5, b * 0.5) + n * r; }
    else if(s < a + q + b){ n = vec2(1.0, 0.0); p = vec2(h.x, b * 0.5 - (s - a - q)); }
    else{ g = (s - a - q - b) / r; n = vec2(cos(g), -sin(g)); p = vec2(a * 0.5, -b * 0.5) + n * r; }
    return vec4(p * f, n * f);
}
varying vec2 v_uv; varying vec3 v_n; varying float v_ao; varying vec4 v_col; varying vec4 v_mix; varying vec4 v_sun; varying vec3 v_world; varying float v_z; varying float v_flip; varying float v_veil; varying vec2 v_uv2; varying vec4 v_m; varying float v_zs; varying float v_top;
void main(){
    vec3 a_pos = a_spot.xyz * vec3(0.0625, 0.0625, 0.00390625), a_nrm = a_dir / 127.0; vec2 a_tuv = a_pic * 0.0625; float a_ao = a_spot.w / 255.0;
    vec2 l = vec2(a_pos.x - u_size.x * 0.5, u_size.y * 0.5 - a_pos.y) * 0.25;
    vec2 p = vec2(dot(i_m.xy, l), dot(i_m.zw, l)) + i_a.xy;
    float z = a_pos.z * i_a.w + i_a.z + dot(l, i_s) ;
    if(a_pos.z <= 0.001 && i_base < 1e5) z = i_base; //옆면의 아래 끝
    v_n = normalize(vec3(dot(i_m.xy, a_nrm.xy), dot(i_m.zw, a_nrm.xy), a_nrm.z / max(i_a.w, 0.05)));
    if(u_loop > 0.5){ //곧게 편 띠를 고리로 만다. i_s.x: 흘러간 길이(띠 좌표), i_s.y: 고리 높이
        vec2 dir = vec2(i_m.y, i_m.w); float len = length(dir) * u_size.y * 0.25; dir = normalize(dir); vec2 h = vec2(len, i_s.y) * 0.5;
        vec4 o = onLoop((a_pos.y + i_s.x) / u_size.y * around(h), h); vec2 side = i_m.xz * l.x;
        p = i_a.xy + side + dir * (o.x + o.z * a_pos.z); z = i_a.z + h.y + o.y + o.w * a_pos.z;
        v_n = normalize(vec3(normalize(i_m.xz) * a_nrm.x + dir * (o.w * a_nrm.y + o.z * a_nrm.z), o.w * a_nrm.z - o.z * a_nrm.y));
    }
    v_flip = sign(i_m.x * i_m.w - i_m.y * i_m.z);
    v_uv = mix(u_uv.xy, u_uv.zw, (u_mode > 0.5 && u_mode < 1.5 ? a_pos.xy : a_tuv) / u_size);
    if(u_asm > 0.5 && u_asm < 1.5 && (u_mode < 0.5 || u_mode > 1.5)){ float i = floor(a_ao * 255.0 + 0.5), row = floor((i + 0.5) / u_sw.z); v_uv = mix(u_uv.xy, u_uv.zw, vec2((i - row * u_sw.z + 0.5) * u_sw.x, 1.0 - (row + 0.5) * u_sw.y)); } //색과 금속 정도는 부품의 재료 칸에서 읽는다
    v_uv2 = mix(u_uvn.xy, u_uvn.zw, (u_asm < 0.5 && u_mode > 0.5 && u_mode < 1.5 ? a_pos.xy : a_tuv) / u_size); v_m = i_m; v_zs = i_a.w; v_top = u_loop > 0.5 || u_asm > 0.5 ? 0.0 : step(0.04, a_nrm.z);
    v_veil = i_veil; v_ao = a_ao; v_col = i_col; v_mix = i_mix;
    vec4 w = vec4(p, z, 1.0); v_world = w.xyz; v_sun = u_sun * vec4(w.xyz + v_n * 0.16, 1.0);
    gl_Position = u_proj * vec4(u_mode > 0.5 && u_mode < 1.5 ? w.xyz + (u_eye - w.xyz) * 0.003 : w.xyz, 1.0); //덧그림은 눈 쪽으로 조금 당긴다(먼 곳에서도 앞의 물체를 뚫지 않게 거리에 비례)
    v_z = gl_Position.z * 0.5 + 0.5;
}
