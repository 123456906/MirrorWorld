//유리: 뒤쪽 화면을 굴절시켜 보여주고(스넬), 비스듬히 볼수록 많이 비추고(프레넬), 두께만큼 빛을 흡수한다(비어-람베르트)
uniform sampler2D u_tex; uniform vec3 u_toSun; uniform float u_glow; uniform vec4 u_uv; uniform vec2 u_size;
varying vec2 v_uv; varying vec3 v_n; varying vec4 v_col; varying float v_veil; varying vec4 v_m;
//유리에 비치는 하늘. 구름과 함께, 머리 위의 밝은 빛(넓은 것과 가는 것)을 두어 어느 쪽에서 봐도 또렷한 반사가 맺힌다
float lamp(vec3 r){
    if(r.z < 0.05) return 0.0; vec2 q = r.xy / r.z; q = vec2(q.x * 0.92 + q.y * 0.39, q.y * 0.92 - q.x * 0.39); vec2 a = abs(q), b = abs(q - vec2(0.56, 0.0));
    return smoothstep(0.39, 0.29, a.x) * smoothstep(0.55, 0.44, a.y) + 0.75 * smoothstep(0.085, 0.035, b.x) * smoothstep(0.55, 0.44, b.y);
}
vec3 heaven(vec3 r){
    vec3 c = envmap(r, 0.02, v_world); if(r.z < 0.02) return c;
    vec2 q = r.xy / (r.z + 0.35) * 1.7; float n = noise(q + 3.0, 0.0) * 0.60 + noise(q * 2.1, 0.0) * 0.28 + noise(q * 4.3, 0.0) * 0.12;
    return c + vec3(0.62, 0.66, 0.72) * smoothstep(0.46, 0.66, n) * smoothstep(0.02, 0.30, r.z);
}
void main(){
    vec4 t = texture2D(u_tex, v_uv); if(t.a < 0.02) discard;
    vec2 px = 0.75 * abs(u_uv.zw - u_uv.xy) / u_size;
    vec2 ge = vec2(texture2D(u_tex, v_uv + vec2(px.x, 0.0)).g - texture2D(u_tex, v_uv - vec2(px.x, 0.0)).g, texture2D(u_tex, v_uv - vec2(0.0, px.y)).g - texture2D(u_tex, v_uv + vec2(0.0, px.y)).g);
    vec2 bu = (t.rb - 0.502) * vec2(2.0, -2.0);
    vec3 n = normalize(normalize(v_n) + vec3(-dot(v_m.xy, ge), -dot(v_m.zw, ge), 0.0) * 1.15 + vec3(-dot(v_m.xy, bu), -dot(v_m.zw, bu), 0.0) * 0.46), v = normalize(u_eye - v_world); //틀과 만나는 가장자리는 둥글게 말려 내려간다
    float nv = max(dot(n, v), 0.02), F = 0.10 + 0.90 * pow(1.0 - nv, 4.0), A = dim(); //실제 유리는 0.04지만 멀리서도 유리로 보이도록 더 비추게 했다
    vec3 r = reflect(-v, n), h = normalize(u_toSun + v); float sh = lit(0.0011), nh = max(dot(n, h), 0.0), gl = lamp(r), g1 = pow(nh, 900.0) * sh;
    if(u_glow > 0.5){ gl_FragColor = vec4(vec3(0.92, 0.97, 1.0) * (gl * (0.30 + F * 0.5) + g1 * 1.2) * A, smoothstep(0.02, 0.5, t.a) * v_col.a); return; }
    //굴절: 윗면에서 꺾이고 아랫면에서 다시 꺾여 나간다
    float th = 0.55 + (1.0 - t.g) * 0.75; vec2 uv0 = screenAt(v_world).xy; vec3 q0 = worldAt(uv0); float gap = clamp(v_world.z - q0.z, 0.0, 5.0);
    vec3 r1 = refract(-v, n, 1.0 / 1.5), r2 = refract(r1, vec3(0.0, 0.0, 1.0), 1.5); if(dot(r2, r2) < 0.5) r2 = r1;
    vec3 out1 = v_world + r1 * (th / max(-r1.z, 0.25)), far = out1 + r2 * (max(gap - th, 0.0) / max(-r2.z, 0.25)); vec2 off = screenAt(far).xy - uv0;
    vec2 lim = vec2(0.06); off = clamp(off, -lim, lim); if(worldAt(uv0 + off).z > v_world.z + 0.05) off *= 0.35; if(worldAt(uv0 + off).z > v_world.z + 0.05) off = vec2(0.0); //유리보다 앞에 있는 것은 비치지 않는다
    vec3 bg = vec3(behind(uv0 + off * 0.98).r, behind(uv0 + off).g, behind(uv0 + off * 1.02).b);
    vec3 T = exp(-vec3(0.26, 0.09, 0.14) * th / max(-r1.z, 0.3));
    //반사: 주변 건물, 없으면 하늘. 아랫면에서도 한 번 더 비친다
    vec4 s = trace(v_world + n * 0.05, r, 26.0, 0.0); vec3 e = mix(heaven(r), s.rgb * 1.4, s.a);
    vec3 n2 = normalize(vec3(-n.xy * 0.55, n.z)), e2 = heaven(reflect(-v, n2));
    float g2 = pow(max(dot(n2, h), 0.0), 420.0) * sh, g3 = pow(nh, 60.0) * sh;
    vec3 add = e * F + e2 * T * T * F * (1.0 - F) * 0.45 + vec3(0.94, 0.98, 1.0) * (gl * (0.34 + F * 0.9) + lamp(reflect(-v, n2)) * 0.05) + vec3(1.0, 0.97, 0.90) * (g1 * 6.0 + g2 * 0.8 + g3 * 0.12);
    float rim = 1.0 - smoothstep(0.0, 0.45, t.g); T *= 1.0 - rim * 0.30;
    vec3 c = bg * T * (1.0 - F) + (add + vec3(0.003, 0.007, 0.006) * (1.0 + rim * 3.0)) * A;
    gl_FragColor = vec4(pow(c, vec3(1.0 / 2.2)), smoothstep(0.02, 0.5, t.a) * v_col.a);
}
