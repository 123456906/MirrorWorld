//다른 화면에 모아 그린 것을 바닥에 얹는다. u_kind: 0 보호막, 1 건설 광선(게임의 shield.frag, buildbeam.frag와 같은 식), 2 짓는 중인 건물, 3 번진 총알과 효과
//화면이 기울어도 테두리와 무늬가 바닥에 맞도록 화면 좌표 대신 바닥 좌표로 잰다
uniform sampler2D u_texture; uniform mat4 u_projTrans; uniform float u_time; uniform float u_dp; uniform float u_kind; varying vec2 v_world;
vec4 at(vec2 p){ vec4 c = u_projTrans * vec4(p, 0.0, 1.0); return texture2D(u_texture, c.xy / c.w * 0.5 + 0.5); }
void main(){
    vec2 p = v_world; vec4 c;
    if(u_kind > 1.5){ c = at(p); float a = u_kind > 2.5 ? max(c.r, max(c.g, c.b)) : c.a; c = vec4(c.rgb / max(a, 0.0001), a); }
    else if(u_kind > 0.5){ c = at(p); c.a *= 0.37 + abs(sin(u_time / 15.0)) * 0.05 + 0.2 * step(mod(p.x / u_dp + p.y / u_dp + u_time / 4.0, 10.0), 3.0); }
    else{
        vec2 q = p + vec2(sin(p.y / 3.0 + u_time / 20.0), sin(p.x / 3.0 + u_time / 20.0)); c = at(q);
        vec4 m = max(max(max(at(q + vec2(0.0, 2.0)), at(q - vec2(0.0, 2.0))), at(q + vec2(2.0, 0.0))), at(q - vec2(2.0, 0.0)));
        if(c.a < 0.9 && m.a > 0.9) c = vec4(m.rgb, 1.0);
        else if(c.a > 0.0){ if(mod(p.x / u_dp + p.y / u_dp + sin(p.x / u_dp / 5.0) * 3.0 + sin(p.y / u_dp / 5.0) * 3.0 + u_time / 4.0, 10.0) < 2.0) c *= 1.65; c.a = 0.18; }
    }
    if(c.a <= 0.0) discard; gl_FragColor = covered(c, p);
}
