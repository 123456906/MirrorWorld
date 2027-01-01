//윤곽의 계단을 문질러 없애면서 화면 크기로 늘린다. 밝기가 갑자기 바뀌는 곳에서만, 윤곽이 뻗은 방향으로 이웃한 점을 섞는다
uniform sampler2D u_tex; uniform vec2 u_px; varying vec2 v_uv;
float bright(vec3 c){ return dot(c, vec3(0.299, 0.587, 0.114)); }
vec3 at(vec2 o){ return textureLod(u_tex, v_uv + o * u_px, 0.0).rgb; }
void main(){
    vec3 m = at(vec2(0.0)); float c = bright(m), nw = bright(at(vec2(-1.0, 1.0))), ne = bright(at(vec2(1.0, 1.0))), sw = bright(at(vec2(-1.0, -1.0))), se = bright(at(vec2(1.0, -1.0)));
    float lo = min(c, min(min(nw, ne), min(sw, se))), hi = max(c, max(max(nw, ne), max(sw, se)));
    if(hi - lo < max(0.035, hi * 0.11)){ gl_FragColor = vec4(m, 1.0); return; }
    vec2 d = vec2(sw + se - nw - ne, nw + sw - ne - se); float least = max((nw + ne + sw + se) * 0.03, 0.008); d = clamp(d / (min(abs(d.x), abs(d.y)) + least), -7.0, 7.0); //윤곽이 뻗은 방향. 기울기가 완만할수록 멀리까지 섞는다
    vec3 a = 0.5 * (at(d * -0.166) + at(d * 0.166)), b = a * 0.5 + 0.25 * (at(d * -0.5) + at(d * 0.5)); float l = bright(b);
    gl_FragColor = vec4(l < lo || l > hi ? a : b, 1.0); //너무 멀리 가서 다른 것이 섞였으면 가까운 것만 쓴다
}
