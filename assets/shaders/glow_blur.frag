uniform sampler2D u_texture;
uniform vec2 u_step;

varying vec2 v_texCoords;

// 分离式高斯模糊（与 arc Bloom 相同的 5 采样权重，单步可控，用于特效光晕层）
void main(){
    vec4 sum = texture2D(u_texture, v_texCoords) * 0.2270270270;
    sum += (texture2D(u_texture, v_texCoords + u_step * 1.3846153846) + texture2D(u_texture, v_texCoords - u_step * 1.3846153846)) * 0.3162162162;
    sum += (texture2D(u_texture, v_texCoords + u_step * 3.2307692308) + texture2D(u_texture, v_texCoords - u_step * 3.2307692308)) * 0.0702702703;
    gl_FragColor = sum;
}
