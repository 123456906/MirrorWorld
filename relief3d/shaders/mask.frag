//가려진 건물과 유닛만 따로 그린다. 색은 원본 그림, 알파는 번호(0 없음, 1 앞에 드러난 부분, 그 사이는 가려진 부분)
uniform sampler2D u_tex; uniform sampler2D u_nrm; uniform sampler2D u_zbuf; uniform vec2 u_px; uniform vec2 u_near; uniform float u_cut; uniform float u_fine;
varying vec2 v_uv; varying vec2 v_uv2; varying vec3 v_n; varying vec4 v_col; varying vec4 v_mix; varying float v_veil;
float away(float z){ return u_near.x * u_near.y / (u_near.y - z * (u_near.y - u_near.x)); }
void main(){
    vec4 t = texture2D(u_tex, v_uv); if(u_cut > 0.0 && (u_fine > 0.5 ? texture2D(u_nrm, v_uv2).a : t.a) < u_cut) discard;
    float gap = away(gl_FragCoord.z) - away(texture2D(u_zbuf, gl_FragCoord.xy * u_px).r);
    vec3 c = mix(t.rgb, v_mix.rgb, v_mix.a) * v_col.rgb * (0.62 + 0.50 * clamp(dot(normalize(v_n), vec3(0.35, -0.25, 0.90)), 0.0, 1.0));
    gl_FragColor = vec4(c, gap > 0.8 ? v_veil : 1.0);
}
