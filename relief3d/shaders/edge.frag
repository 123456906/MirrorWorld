//가려진 부분에 옅은 그림을, 번호가 바뀌는 자리에 선을 얹는다. 마우스로 집힐 건물은 노란 선이고, 선 바깥에는 어두운 띠를 둘러 밝은 건물 위에서도 보인다
uniform sampler2D u_tex; uniform vec2 u_px; varying vec2 v_uv;
void main(){
    vec4 c = texture2D(u_tex, v_uv); float e = 0.0, s = 0.0; vec4 m = c;
    for(int i = 0; i < 8; i++){
        float a = float(i) * 0.785398 + 0.39; vec2 d = vec2(cos(a), sin(a)) * u_px; vec4 q = texture2D(u_tex, v_uv + d), r = texture2D(u_tex, v_uv + d * 2.1);
        if(abs(q.a - c.a) > 0.002 && q.a < 0.998 && c.a < 0.998){ e += 0.34; if(q.a > m.a) m = q; }
        if(abs(r.a - c.a) > 0.002 && r.a < 0.998 && c.a < 0.998) s += 0.25;
    }
    if(c.a > 0.998 || c.a < 0.002 && s < 0.01) discard;
    e = min(e, 1.0); s = min(s, 1.0) * 0.45; bool body = c.a > 0.002, pick = m.a > 0.978, unit = m.a > 0.78 && !pick; vec3 line = pick ? vec3(1.0, 0.83, 0.37) : unit ? min(m.rgb * 1.35, 1.0) : vec3(0.78, 0.95, 1.0); float f = body ? (unit ? 0.55 : 0.40) : 0.0;
    vec3 rgb = c.rgb * 1.12; float al = max(f, s); rgb = mix(rgb, vec3(0.02, 0.04, 0.07), body ? s : 1.0);
    gl_FragColor = vec4(mix(rgb, line, e), max(al, e));
}
