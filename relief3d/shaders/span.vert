//빛의 다리(위상 컨베이어, 위상 파이프)와 받침의 네온 고리
//a_v: 길이를 따라 0~1, 가로 -1~1, 층(높이나 순번), 부위. 네온 고리는 고리를 감싸는 상자의 꼭짓점. 부위: 0 빛판, 1 2 난간의 빛줄, 3 4 그 밑으로 새는 빛, 5 6 두 끝의 문턱, 7 바닥에 비친 빛, 12 13 옆 빛막, 14 달리는 문틀, 20 네온 고리, 21 고리 밑의 빛막
//i_a: 시작 받침의 가운데 자리와 고리의 높이, 두 받침 사이의 길이(고리는 반지름). i_b: 방향, -, 씨앗(고리는 빛막의 밑 높이, 귀를 깎은 폭, 떠오른 정도, 씨앗). i_h: 다리의 높이를 정하는 점 열둘. i_d: 화살표가 흐른 만큼, 화살표의 주기, 전력이 들어온 정도, 맥동
attribute vec4 a_v; attribute vec4 i_a; attribute vec4 i_b; attribute vec4 i_h0; attribute vec4 i_h1; attribute vec4 i_h2; attribute vec4 i_d; attribute vec4 i_col; uniform mat4 u_proj; uniform mat4 u_sun; uniform vec3 u_eye; uniform float u_pix; uniform float u_clock;
varying vec3 v_world; varying vec4 v_sun; varying vec4 v_p; varying vec3 v_n; flat varying vec4 v_col; flat varying vec4 v_d; flat varying vec4 v_l;
float h[12];
vec2 rise(float t){ //세 번 굽는 부드러운 곡선: 높이와 기울기
    float x = clamp(t, 0.0, 1.0) * 11.0; int i = int(min(floor(x), 10.0)); float f = x - float(i), p1 = h[i], p2 = h[i + 1], p0 = i > 0 ? h[i - 1] : 2.0 * p1 - p2, p3 = i < 10 ? h[i + 2] : 2.0 * p2 - p1, f2 = f * f, f3 = f2 * f;
    return vec2(((1.0 - 3.0 * f + 3.0 * f2 - f3) * p0 + (4.0 - 6.0 * f2 + 3.0 * f3) * p1 + (1.0 + 3.0 * f + 3.0 * f2 - 3.0 * f3) * p2 + f3 * p3) / 6.0, ((-1.0 + 2.0 * f - f2) * p0 + (-4.0 * f + 3.0 * f2) * p1 + (1.0 + 2.0 * f - 3.0 * f2) * p2 + f2 * p3) * 5.5);
}
vec2 loop(float a){ vec2 d = vec2(cos(a), sin(a)), q = abs(d); return d * min(i_a.w / max(q.x, q.y), (i_a.w * 2.0 - i_b.y) / (q.x + q.y)); } //귀를 깎은 네모
void main(){
    float part = a_v.w, u = a_v.x, v = a_v.y, w = a_v.z; vec3 p, T = vec3(0.0); float R = 0.0; v_col = i_col; v_d = i_d; v_l = vec4(i_a.w, i_b.w, i_b.z, 0.0); v_n = vec3(0.0, 0.0, 1.0); bool gone = false;
    if(part > 19.5){
        if(part < 20.5) p = i_a.xyz + a_v.xyz * (vec3(i_a.w, i_a.w, 0.0) + 2.0 + u_pix * 3.0 * distance(u_eye, i_a.xyz)); else{ vec2 q = loop(u * 6.2831853); p = vec3(i_a.xy + q * 0.98, mix(i_b.x, i_a.z, w)); v_n = vec3(normalize(q), 0.0); }
        v_p = vec4(u * i_a.w * 7.0, 0.0, w, part); v_d = i_a; v_l.z = i_b.y; v_l.w = i_b.z;
    }else{
        h[0] = i_h0.x; h[1] = i_h0.y; h[2] = i_h0.z; h[3] = i_h0.w; h[4] = i_h1.x; h[5] = i_h1.y; h[6] = i_h1.z; h[7] = i_h1.w; h[8] = i_h2.x; h[9] = i_h2.y; h[10] = i_h2.z; h[11] = i_h2.w;
        float L = i_a.w, s0 = 2.5, s = mix(s0, L - s0, u), side = 0.0, up = 0.0, leg = 0.0, at = 0.0, reach = 9.0; vec2 d = i_b.xy, o = vec2(-d.y, d.x); //at reach: 빛줄의 가운데에서 잰 자리와 반길이
        if(part < 0.5){ s = mix(3.0, L - 3.0, u); side = v * 2.06; }
        else if(part < 2.5){ side = part < 1.5 ? 2.5 : -2.5; R = 2.0; s = mix(s0 - R, L - s0 + R, u); at = s - L * 0.5; reach = L * 0.5 - s0; }
        else if(part < 4.5) side = part < 3.5 ? 2.5 : -2.5;
        else if(part < 6.5){ s = part < 5.5 ? 3.5 : L - 3.5; R = 2.0; reach = 2.5; at = mix(-reach - R, reach + R, u); side = at; }
        else if(part < 7.5){ s = mix(-2.0, L + 2.0, u); side = v * 9.0; }
        else if(part < 13.5) side = part < 12.5 ? 2.5 : -2.5;
        else{ float n = max(floor((L - 8.0) / 9.0), 1.0), k = mod(w, 100.0); leg = floor(w / 100.0); gone = k > n - 0.5; s = 4.0 + mod(k * (L - 8.0) / n + u_clock * 15.0, L - 8.0); R = 1.1; reach = leg < 1.5 ? 1.3 : 2.5; at = mix(-reach - R, reach + R, u); side = leg < 0.5 ? 2.5 : leg < 1.5 ? -2.5 : at; up = leg < 1.5 ? at + 1.3 : 2.6; } //문틀: 두 기둥과 들보
        float t = (s - s0) / (L - 2.0 * s0); vec2 z = rise(t); vec3 along = normalize(vec3(d, z.y / (L - 2.0 * s0))); T = along;
        p = vec3(i_a.xy + d * s + o * side, z.x); v_n = normalize(cross(along, vec3(o, 0.0))); if(v_n.z < 0.0) v_n = -v_n;
        if(part < 0.5) p.z -= 0.12;
        else if(part > 2.5 && part < 4.5){ p.z -= w * 2.2; v_n = vec3(o, 0.0); }
        else if(part > 4.5 && part < 6.5) T = vec3(o, 0.0);
        else if(part > 6.5 && part < 7.5){ v_l.w = p.z; p.z = 0.25; v_n = vec3(0.0, 0.0, 1.0); }
        else if(part > 11.5 && part < 13.5){ p.z += w * 2.6; v_n = vec3(o, 0.0); }
        else if(part > 13.5){ p.z += up; T = leg < 1.5 ? vec3(0.0, 0.0, 1.0) : vec3(o, 0.0); }
        if(R > 0.0) v_l.w = reach; v_p = vec4(s, R > 0.0 ? 0.0 : side, R > 0.0 ? at : w, part);
    }
    if(R > 0.0){ vec3 e = u_eye - p; float far = length(e); R = max(R, u_pix * far * 3.0); p += normalize(cross(T, e)) * v * R; v_p.y = v * R; }
    v_world = p; v_sun = u_sun * vec4(p, 1.0); gl_Position = gone ? vec4(2.0, 2.0, 2.0, 1.0) : u_proj * vec4(p, 1.0);
}
