varying vec3 v_col; varying float v_t;
void main(){ float s = lit(0.0013); gl_FragColor = vec4(finish(v_col * mix(vec3(0.52, 0.53, 0.64), vec3(1.0), s), 1.0), 1.0); }
