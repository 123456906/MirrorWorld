//절반 크기로 그린 연기를 원래 화면으로 옮긴다. 둘레의 네 점 가운데 깊이가 이 점과 비슷한 것만 섞어 건물 가장자리에 번진 띠가 생기지 않게 한다
uniform sampler2D u_tex; uniform sampler2D u_zbuf; uniform vec4 u_lens; uniform vec2 u_low; varying vec2 v_uv; //u_low: 작은 화면의 크기
float away(vec2 uv){ return u_lens.x * u_lens.y / (u_lens.y - texture2D(u_zbuf, uv).r * (u_lens.y - u_lens.x)); }
void main(){
    vec2 p = v_uv * u_low - 0.5, i = floor(p), f = p - i; vec4 q[4]; vec2 at[4]; float sum = 0.0;
    for(int k = 0; k < 4; k++){ at[k] = clamp((i + vec2(float(k - k / 2 * 2), float(k / 2)) + 0.5) / u_low, vec2(0.0), vec2(1.0)); q[k] = texture2D(u_tex, at[k]); sum += q[k].a; }
    if(sum < 0.002) discard;
    float z = away(v_uv), s = 0.0; vec4 c = vec4(0.0); vec4 w = vec4((1.0 - f.x) * (1.0 - f.y), f.x * (1.0 - f.y), (1.0 - f.x) * f.y, f.x * f.y);
    for(int k = 0; k < 4; k++){ float g = (w[k] + 0.0005) / (0.01 + abs(away(at[k]) - z) / z); c += q[k] * g; s += g; }
    gl_FragColor = c / s;
}
