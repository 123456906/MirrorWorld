uniform sampler2DShadow u_shadow; uniform sampler2D u_veil; uniform vec4 u_area; uniform vec4 u_fog; uniform vec3 u_eye;
varying vec4 v_sun; varying vec3 v_world;
float lit(float bias){
    if(u_area.w < 0.5) return 1.0;
    vec3 p = v_sun.xyz * 0.5 + 0.5;
    if(p.x < 0.002 || p.y < 0.002 || p.x > 0.998 || p.y > 0.998) return 1.0;
    p.z -= bias * 0.35; vec2 o = vec2(1.0, -1.0) * 0.00024; //그래픽카드가 네 점씩 비교해 섞어 준다
    vec2 e = abs(p.xy - 0.5); //그림자 지도가 끝나는 곳은 줄이 가지 않게 서서히 옅어진다
    return mix((texture(u_shadow, p + vec3(o.xx, 0.0)) + texture(u_shadow, p + vec3(o.xy, 0.0)) + texture(u_shadow, p + vec3(o.yx, 0.0)) + texture(u_shadow, p + vec3(o.yy, 0.0))) * 0.25, 1.0, smoothstep(0.44, 0.498, max(e.x, e.y)));
}
//땅의 덮개(어둠, 조명, 안개). WIDE: 카메라 둘레는 촘촘한 것에서, 그 너머는 맵 전체를 담은 것에서 읽는다. u_wide.z가 0이면 지금 묶인 것만 쓴다
vec4 whole(vec4 v){ if(v.a > 0.9955) v.a = 1.0; return v; } //게임이 색을 담을 때 불투명도의 끝자리를 버려, 완전히 가린 곳도 1에 조금 못 미친다
#ifdef WIDE
uniform sampler2D u_veil2; uniform vec3 u_wide;
bool beyond(vec2 q){ vec2 e = abs(q - 0.5); return u_wide.z > 0.0 && max(e.x, e.y) > 0.499; }
vec4 veilAt(vec2 p){ vec2 q = (p - u_area.xy) * u_area.z; if(beyond(q)) return whole(texture2D(u_veil2, clamp((p - u_wide.xy) * u_wide.z, 0.001, 0.999))); return whole(texture2D(u_veil, clamp(q, 0.001, 0.999))); }
#else
vec4 veilAt(vec2 p){ return whole(texture2D(u_veil, clamp((p - u_area.xy) * u_area.z, 0.001, 0.999))); }
#endif
//어둠에 완전히 덮인 자리(깊은 벽 속 등)인지. 그렇다면 표면을 계산할 필요가 없다
bool buried(){ return veilAt(v_world.xy).a > 0.996; }
//가려진 곳 보기. u_ghost: 비친 건물을 망점으로 그릴 때 남길 비율, u_see: 지형 벽에 구멍을 낼 자리와 반지름
uniform float u_ghost; uniform vec4 u_see; uniform float u_sift; //u_sift: 표본이 하나뿐이라 구멍도 망점으로 내야 할 때 1
bool sifted(float keep){ vec2 q = mod(floor(gl_FragCoord.xy), 2.0); return ((abs(q.x - q.y) < 0.5 ? q.x : 2.0 + q.y) + 0.5) * 0.25 > keep; }
float shade(vec2 p){ return veilAt(p).a; }
float opened(){
    if(u_see.w < 0.01) return 1.0;
    vec3 a = u_see.xyz - u_eye, p = v_world - u_eye; float l = length(a); a /= l; float t = dot(p, a);
    float k = smoothstep(u_see.w, u_see.w * 0.55, length(p - a * t) * l / max(t, 1.0)) * step(t, l); if(k <= 0.0) return 1.0;
    vec2 g = u_eye.xy + p.xy * u_eye.z / max(u_eye.z - v_world.z, 0.1); //그 너머가 벽 속 깊은 곳이면 열지 않는다
    return 1.0 - 0.75 * k * (1.0 - smoothstep(0.06, 0.34, shade(g) - shade(u_see.xy)));
}
vec3 finish(vec3 c, float veiled){
    if(veiled > 0.5){ vec4 v = veilAt(v_world.xy); c = c * (1.0 - v.a) + v.rgb; }
    float d = distance(v_world.xy, u_eye.xy) / u_fog.w;
    return mix(c, u_fog.rgb, smoothstep(0.72, 1.0, d));
}
