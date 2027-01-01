//유체가 있는 곳을 번지게 해 물가의 경사를 만든다
uniform sampler2D u_tex; uniform vec2 u_step; uniform float u_first; varying vec2 v_uv;
void main(){
    float s = 0.0, w = 0.0;
    for(int i = -6; i <= 6; i++){ float k = float(i) / 2.6, g = exp(-0.5 * k * k); vec4 c = texture2D(u_tex, v_uv + u_step * float(i)); s += (u_first > 0.5 ? c.a : c.r) * g; w += g; }
    gl_FragColor = vec4(vec3(s / w), 1.0);
}
