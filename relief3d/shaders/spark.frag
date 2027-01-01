//불티와 알갱이. 꼬리로 갈수록 가늘고 어두우며, 가운데는 하얗고 둘레는 제 색으로 번진다
uniform float u_glow; varying vec2 v_q; flat varying vec4 v_col; flat varying float v_lit; flat varying float v_len;
void main(){
    float k = clamp(v_q.y / v_len, 0.0, 1.0), x = v_q.x * mix(2.2, 1.0, k), y = v_q.y - clamp(v_q.y, 0.0, v_len), g = x * x + y * y, I = exp(-g) * (0.10 + 0.90 * k) * v_lit, halo = exp(-(v_q.x * v_q.x + y * y) * 0.45) * k * 0.20 * (1.0 - smoothstep(4.0, 9.0, v_q.x * v_q.x + y * y)); vec3 c = (mix(v_col.rgb, vec3(1.0, 0.97, 0.90), clamp(I * 0.8 - 0.15, 0.0, 1.0)) * I + v_col.rgb * halo * min(v_lit, 1.0)) * v_col.a;
    if(max(max(c.r, c.g), c.b) < 0.004) discard; gl_FragColor = vec4(c * (u_glow > 0.5 ? 0.20 : 1.0), 0.0);
}
