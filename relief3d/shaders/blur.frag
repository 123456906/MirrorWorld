uniform sampler2D u_tex; uniform vec2 u_step; uniform float u_gain; varying vec2 v_uv;
void main(){
    vec3 c = texture2D(u_tex, v_uv).rgb * 0.2270;
    c += (texture2D(u_tex, v_uv + u_step * 1.3846).rgb + texture2D(u_tex, v_uv - u_step * 1.3846).rgb) * 0.3162;
    c += (texture2D(u_tex, v_uv + u_step * 3.2308).rgb + texture2D(u_tex, v_uv - u_step * 3.2308).rgb) * 0.0703;
    gl_FragColor = vec4(c * u_gain, 1.0);
}
