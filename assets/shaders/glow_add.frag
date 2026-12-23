uniform sampler2D u_texture;
uniform float u_intensity;

varying vec2 v_texCoords;

// 将图层纹理按给定强度输出；配合加色混合完成“模糊光晕层 + 降低不透明度的原图层”合成
void main(){
    vec4 color = texture2D(u_texture, v_texCoords);
    gl_FragColor = vec4(color.rgb * u_intensity, color.a * u_intensity);
}
