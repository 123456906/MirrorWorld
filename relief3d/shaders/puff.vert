//연기 덩어리나 불꽃 하나를 감싸는 네모. 눈을 향해 서고 덩어리의 맨 앞에 놓인다(앞에 있는 건물에 가려지는 가장자리가 깊이 비교로 매끈하게 잘린다)
attribute vec2 a_pos; attribute vec4 i_a; attribute vec4 i_b; attribute vec4 i_c; attribute vec4 i_d; attribute vec4 i_col;
uniform mat4 u_proj; uniform mat4 u_sun; uniform vec3 u_eye; uniform float u_pix; uniform sampler2DShadow u_shadow; uniform vec4 u_area; //u_pix: 거리 1에서 화면 한 점의 크기
flat varying vec4 v_a; flat varying vec4 v_b; flat varying vec4 v_c; flat varying vec4 v_d; flat varying vec4 v_col; flat varying float v_lod; varying vec3 v_world; varying vec4 v_sun; varying float v_day;
//햇빛은 네 귀퉁이에서 미리 재어 덩어리 안에서 부드럽게 이어지게 한다(연기에 칼로 자른 그림자가 지지 않는다)
float sunny(vec3 p){ vec3 q = (u_sun * vec4(p, 1.0)).xyz * 0.5 + 0.5; return q.x < 0.002 || q.y < 0.002 || q.x > 0.998 || q.y > 0.998 ? 1.0 : texture(u_shadow, q - vec3(0.0, 0.0, 0.0005)); }
void main(){
    vec3 V = u_eye - i_a.xyz; float D = length(V); V /= D; vec3 n = i_b.xyz; float a = i_a.w, h = i_b.w, c = dot(n, V), s = max(1.0 - c * c, 0.0);
    vec3 U = s > 0.0004 ? normalize(cross(n, V)) : normalize(cross(vec3(0.0, 1.0, 0.0), V)), W = cross(V, U);
    float tall = sqrt(h * h * s + a * a * c * c), front = min(sqrt(h * h * c * c + a * a * s), D * 0.7), k = sqrt((D - front) / (D + front)) * 1.03;
    vec3 p = i_a.xyz + V * front + (U * a_pos.x * a + W * a_pos.y * tall) * k; float near = smoothstep(1.05, 2.4, D / max(a, h)); //눈이 덩어리 속으로 들어가면 옅어진다
    v_a = i_a; v_b = i_b; v_c = i_c; v_d = i_d; v_col = vec4(pow(i_col.rgb, vec3(2.2)), i_col.a * near); v_world = p; v_sun = u_sun * vec4(p, 1.0); v_day = 1.0;
    if(u_area.w > 0.5 && i_d.x < 0.5){ vec3 e = (U * a_pos.x + W * a_pos.y) * a * 0.6; v_day = (sunny(i_a.xyz) + sunny(i_a.xyz + e * 0.5) + sunny(i_a.xyz + e) + sunny(i_a.xyz + vec3(0.0, 0.0, a * 0.5) + e * 0.7)) * 0.25; }
    v_lod = D * u_pix / a; //덩어리 반지름에 견준 화면 한 점의 크기
    gl_Position = u_proj * vec4(p, 1.0);
}
