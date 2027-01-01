//게임의 기본 조각 셰이더와 같은 식
uniform sampler2D u_texture; varying vec4 v_color; varying vec4 v_mix_color; EACH varying vec2 v_texCoords; varying vec2 v_world;
void main(){ vec4 c = texture2D(u_texture, v_texCoords); gl_FragColor = covered(v_color * mix(c, vec4(v_mix_color.rgb, c.a), v_mix_color.a), v_world); }
