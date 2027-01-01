//스프라이트 보기의 그림에 땅과 같은 덮개(어둠, 조명, 안개)와 먼 곳의 흐려짐을 맞춘다
//u_cover.x: 1 덮개를 씌운다, 0 씌우지 않는다, -1 바닥이 아닌 곳(로직 디스플레이의 속)에 그리는 중이다. u_cover.y: 덮개의 색을 얹을지(빛을 더하는 그림이면 0)
uniform sampler2D u_veil; uniform vec3 u_area; uniform vec3 u_from; uniform vec2 u_cover; //u_from: 눈의 자리와 완전히 흐려지는 거리
vec4 covered(vec4 c, vec2 p){
    if(u_cover.x < 0.0) return c;
    if(u_cover.x > 0.5){ vec4 v = texture2D(u_veil, clamp((p - u_area.xy) * u_area.z, 0.001, 0.999)); c.rgb = c.rgb * (1.0 - v.a) + v.rgb * u_cover.y; }
    return vec4(c.rgb, c.a * (1.0 - smoothstep(0.72, 1.0, distance(p, u_from.xy) / u_from.z)));
}
