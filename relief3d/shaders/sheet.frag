uniform sampler2D u_tex; uniform float u_dark; varying vec2 v_uv; varying vec4 v_col; varying vec4 v_mix;
void main(){
    vec4 t = texture2D(u_tex, v_uv); vec4 c = v_col * mix(t, vec4(v_mix.rgb, t.a), v_mix.a);
    if(c.a < 0.004) discard;
    if(u_dark > 0.5){ vec4 v = veilAt(v_world.xy); c.rgb = c.rgb * (1.0 - v.a) + (u_dark < 1.5 ? v.rgb : vec3(0.0)); } //u_dark: 1 어둠, 조명, 안개를 씌운다, 2 빛을 더하는 그림이라 어둡게만 한다
    gl_FragColor = vec4(c.rgb, c.a * (1.0 - smoothstep(0.72, 1.0, distance(v_world.xy, u_eye.xy) / u_fog.w)) + (u_area.w > 2.0 ? lit(0.0) : 0.0)); //뒤쪽은 실행되지 않는다. 쓰지 않는 유니폼이 사라지지 않게만 한다
}
