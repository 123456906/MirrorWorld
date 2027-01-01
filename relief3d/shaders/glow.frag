//빛나는 부분만 따로 모은다
uniform sampler2D u_tex; uniform sampler2D u_nrm; uniform float u_emis; uniform float u_asm; varying vec2 v_uv; varying vec2 v_uv2; varying vec3 v_n; varying vec4 v_col; varying vec4 v_mix; varying float v_veil;
uniform vec4 u_clip; uniform float u_coat;
void main(){
    if(v_uv.x < u_clip.x || v_uv.y < u_clip.y || v_uv.x > u_clip.z || v_uv.y > u_clip.w) discard;
    vec4 t = texture2D(u_tex, v_uv); vec3 rgb = mix(t.rgb, v_mix.rgb, v_mix.a) * v_col.rgb;
    float reach = u_asm < 0.5 || u_coat > 0.5 ? 1.0 : u_asm < 2.5 ? smoothstep(0.25, 0.75, texture2D(u_nrm, v_uv2).y) : smoothstep(0.15, 0.40, normalize(v_n).z);
    if(v_veil > 0.5) rgb *= 1.0 - veilAt(v_world.xy).a;
    gl_FragColor = vec4(rgb * u_emis, t.a * v_col.a * reach);
}
