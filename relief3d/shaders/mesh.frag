uniform sampler2D u_tex; uniform float u_mode; uniform float u_cut; uniform vec3 u_toSun;
varying vec2 v_uv; varying vec3 v_n; varying float v_ao; varying vec4 v_col; varying vec4 v_mix; varying float v_flip; varying float v_veil;
void main(){
    vec4 t = texture2D(u_tex, v_uv);
    bool drape = u_mode > 0.5 && u_mode < 1.5;
    if(u_cut > 0.0 && t.a < u_cut) discard;
    if(drape && t.a * v_col.a < 0.01) discard;
    if(u_ghost > 0.0 && sifted(u_ghost)) discard;
    vec3 rgb = mix(t.rgb, v_mix.rgb, v_mix.a) * v_col.rgb;
    vec3 n = normalize(v_n); float d = max(dot(n, u_toSun), 0.0);
    vec3 amb = mix(vec3(0.36, 0.34, 0.37), vec3(0.45, 0.48, 0.55), n.z * 0.5 + 0.5) * mix(0.55, 1.0, v_ao);
    vec3 c = pow(max(rgb, 0.0), vec3(2.2)) * (amb + vec3(0.92, 0.88, 0.80) * d * (d > 0.0 ? lit(0.0011) : 0.0));
    c = pow(c, vec3(1.0 / 2.2));
    gl_FragColor = vec4(finish(c, v_veil), drape ? t.a * v_col.a : v_col.a);
}
