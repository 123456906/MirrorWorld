//유체: 흐름을 따라 움직이는 잔물결, 하늘·바닥 반사, 햇빛 반짝임. 빛나는 유체는 스스로 밝다
uniform sampler2D u_tex; uniform vec3 u_toSun; uniform float u_time; uniform float u_glow; uniform float u_mask;
varying vec2 v_uv; varying vec4 v_col; varying vec4 v_f; varying vec4 v_g; varying vec2 v_l; varying float v_wall;
FLOW
float ripple(vec4 fl, float ph){
    float t = u_time;
    if(ph < 0.0) return wave(fl, ph) * 0.8 + (noise(fl.xy * 0.9 + vec2(-t * 0.9, t * 0.7), 0.0) + noise(fl.xy * 1.5 + vec2(t * 1.1, t * 0.5), 0.0) * 0.5) * 0.55;
    float u = fl.x - t * 9.0, w = fl.x - t * 12.0;
    return wave(fl, ph) + (noise(vec2(u * 0.75, fl.y * 1.6), 6.0) + noise(vec2(w * 1.25, fl.y * 2.4), 10.0) * 0.6) * 0.42;
}
void main(){
    float mask = u_mask > 0.5 ? texture2D(u_tex, v_uv).a : 1.0;
    float ph = v_f.w; vec4 fl = flowAt(v_world.xy, v_f, v_g); bool gas = v_f.z > 3.5;
    if(v_f.z > 2.5 && v_f.z < 3.5){ //웅덩이: 가장자리가 울퉁불퉁한 원
        float r = length(v_l) * 2.0, k = noise(normalize(v_l + 0.0001) * 1.6 + v_g.xy * 0.13, 0.0) * 0.30 + noise(v_world.xy * 0.35 + u_time * 0.12, 0.0) * 0.12;
        mask = 1.0 - smoothstep(0.94, 1.0, r + k);
    }
    if(mask < 0.02) discard;
    float e = 0.12, h = ripple(fl, ph); vec2 d = fl.zw, s = vec2(-d.y, d.x);
    float hu = ripple(fl + vec4(e, 0.0, 0.0, 0.0), ph), hv = ripple(fl + vec4(0.0, e, 0.0, 0.0), ph);
    vec2 gr = (d * (hu - h) + s * (hv - h)) / e * (gas ? 0.10 : 0.34);
    vec3 n = normalize(vec3(-gr, 1.0)), v = normalize(u_eye - v_world);
    vec3 base = pow(v_col.rgb, vec3(2.2)); float lum = v_g.w, sh = lit(0.0011);
    float crest = clamp(h * 0.55 + 0.30, 0.0, 1.0);
    vec3 body = base * mix(0.55, 1.35, crest); float nl = max(dot(n, u_toSun), 0.0);
    vec3 c = body * (nl * sh * 0.95 + 0.50);
    float nv = max(dot(n, v), 0.03), f = 0.03 + 0.97 * pow(1.0 - nv, 5.0); vec3 r = reflect(-v, n); r.z = abs(r.z);
    if(!gas){
        c = mix(c, sky(r, 0.06), clamp(f * 1.5, 0.0, 0.85));
        c += vec3(1.0, 0.96, 0.88) * pow(max(dot(n, normalize(u_toSun + v)), 0.0), 170.0) * sh * 1.6;
        c = mix(c, vec3(0.80, 0.86, 0.90) * (nl * sh + 0.35), smoothstep(0.80, 1.05, crest) * (1.0 - lum) * 0.45); //물마루의 옅은 거품
    }
    c = mix(c, base * mix(0.70, 1.55, crest), lum);
    float a = mask * v_col.a * (gas ? 0.35 + 0.35 * crest : 1.0);
    if(u_glow > 0.5){ gl_FragColor = vec4(pow(base * mix(0.5, 1.2, crest), vec3(1.0 / 2.2)) * lum * 0.7, a); return; }
    gl_FragColor = vec4(finish(pow(c, vec3(1.0 / 2.2)), 1.0), a);
}
