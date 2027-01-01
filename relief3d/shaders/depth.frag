uniform sampler2D u_tex; uniform float u_cut; varying vec2 v_uv;
void main(){ if(u_cut > 0.0 && texture2D(u_tex, v_uv).a < u_cut) discard; gl_FragColor = vec4(1.0); }
