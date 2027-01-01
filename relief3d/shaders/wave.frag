//고리 모양 효과. 눈에서 나간 선이 고리의 껍데기를 지나는 길이를 재어 짙기로 쓴다. 길이는 뒤에 있는 물체에서 끊기므로 땅이나 건물과 만나는 곳이 저절로 부드럽다
//v_a: 중심과 바깥 반지름, v_b: 안쪽 반지름, 높이, 모양(2 벽, 3 공), 변의 수(0이면 원), v_c: 첫 꼭짓점의 각도, 공중에 떠 있으면 1, 막의 투명도
uniform sampler2D u_zbuf; uniform vec4 u_lens; uniform vec3 u_front; uniform float u_glow; uniform float u_pix; uniform float u_dark;
flat varying vec4 v_a; flat varying vec4 v_b; flat varying vec4 v_c; flat varying vec4 v_col;
float seg(float a, float b, float hi){ return max(min(b, hi) - max(a, 0.0), 0.0); }
float rise(float y, float H, float air){ float k = clamp(y / H, air > 0.5 ? -1.0 : 0.0, 1.0); return H / 3.0 * sign(k) * (1.0 - pow(1.0 - abs(k), 3.0)); } //높이에 따라 옅어지는 짙기를 바닥부터 더한 값
float band(float a, float b, float hi, float oz, float dz, float H, float air){ a = max(a, 0.0); b = min(b, hi); if(b <= a) return 0.0; float m = oz + dz * (a + b) * 0.5, k = 1.0 - clamp(abs(m) / H, 0.0, 1.0); return abs(dz) * (b - a) > 0.05 * H ? abs(rise(oz + dz * b, H, air) - rise(oz + dz * a, H, air)) / abs(dz) : (m < 0.0 && air < 0.5 ? 0.0 : k * k) * (b - a); }
//변이 k개인 각기둥을 지나는 구간
vec2 prism(vec2 o, vec2 d, float R, float k, float turn){ float lo = -1e6, hi = 1e6, w = 6.2831853 / k, in_ = R * cos(w * 0.5); for(int i = 0; i < 10; i++){ if(float(i) >= k) break; float g = turn + w * (float(i) + 0.5); vec2 n = vec2(cos(g), sin(g)); float dn = dot(d, n), on = in_ - dot(o, n); if(abs(dn) < 1e-5){ if(on < 0.0) return vec2(1.0, -1.0); continue; } float t = on / dn; if(dn > 0.0) hi = min(hi, t); else lo = max(lo, t); } return vec2(lo, hi); }
vec2 round_(vec2 o, vec2 d, float R){ float A = max(dot(d, d), 1e-6), B = dot(o, d), D = B * B - A * (dot(o, o) - R * R); if(D <= 0.0) return vec2(1.0, -1.0); D = sqrt(D); return vec2(-B - D, -B + D) / A; }
float reach(vec2 p, float k, float turn){ if(k < 0.5) return length(p); float w = 6.2831853 / k, g = mod(atan(p.y, p.x) - turn, w) - w * 0.5; return length(p) * cos(g) / cos(w * 0.5); } //가운데에서 떨어진 거리(각진 고리는 꼭짓점 쪽으로 잰 거리)
//껍데기가 뒤에 있는 표면과 만나는 선. off: 껍데기 한가운데에서 표면까지의 거리, n: 그 자리에서 껍데기의 방향. 표면이 껍데기와 나란하면 넓게 번지므로 지운다. up: 땅에서 잰 높이. 굴곡이 많은 건물과 유닛 위에서는 옅게 한다
float meet(float off, float s, float px, vec3 n, vec3 N, float up){ float c = dot(normalize(n), N); return clamp(0.5 - (abs(off) - s * 0.5) / max(px * 1.5, s * 0.18), 0.0, 1.0) * smoothstep(0.35, 0.75, sqrt(max(1.0 - c * c, 0.0))) * mix(1.0, 0.4, smoothstep(0.6, 2.0, up)); }
void main(){
    vec3 d = normalize(v_world - u_eye), o = u_eye - v_a.xyz; float z = texture2D(u_zbuf, gl_FragCoord.xy * u_lens.zw).r, wall = u_lens.x * u_lens.y / (u_lens.y - z * (u_lens.y - u_lens.x)) / dot(d, u_front);
    float R = v_a.w, r = v_b.x, H = v_b.y, s = R - r, M = (R + r) * 0.5, a = 0.0, hot = 0.0, k = v_b.w; vec3 P = o + d * wall, N = cross(dFdx(P), dFdy(P)); float px = u_pix * wall; N /= max(length(N), 1e-9); //P N: 뒤에 있는 표면의 자리와 방향
    if(v_b.z > 2.5){ //공 껍데기(아주 크면 위아래로 눌린다)
        vec3 q = vec3(1.0, 1.0, R / H), oo = o * q, dd = d * q, PP = P * q; float A = dot(dd, dd), b = dot(oo, dd) / A, c = dot(oo, oo) / A - b * b, D = R * R / A - c; if(D <= 0.0) discard; D = sqrt(D); float I = r * r / A - c; I = I > 0.0 ? sqrt(I) : 0.0; float L = (seg(-b - D, -b - I, wall) + seg(-b + I, -b + D, wall)) * sqrt(A);
        a = pow(clamp(L / (2.0 * sqrt(R * R - r * r)), 0.0, 1.0), 1.35) * 0.9; hot = a; float line = meet(length(PP) - M, s, px, PP * q, N, P.z + v_a.z); a = max(a, line); hot = max(hot, line * 0.7);
    }else{ //세로로 선 벽
        vec2 e = k < 0.5 ? round_(o.xy, d.xy, R) : prism(o.xy, d.xy, R, k, v_c.x); if(e.y <= e.x) discard; vec2 i = k < 0.5 ? round_(o.xy, d.xy, r) : prism(o.xy, d.xy, r, k, v_c.x); if(i.y <= i.x || r <= 0.0) i = vec2((e.x + e.y) * 0.5);
        float L = band(e.x, i.x, wall, o.z, d.z, H, v_c.y) + band(i.y, e.y, wall, o.z, d.z, H, v_c.y); a = 1.0 - exp(-L / s * 0.85); hot = a * 0.6; float line = meet(reach(P.xy, k, v_c.x) - M, s, px, vec3(P.xy, 0.0), N, P.z + v_a.z) * step(-0.5, P.z) * (1.0 - smoothstep(H * 0.3, H, abs(P.z))); a = max(a, line); hot = max(hot, line * 0.7);
    }
    a *= v_col.a * (1.0 - smoothstep(0.72, 1.0, distance(v_a.xy + clamp(P.xy, -R, R), u_eye.xy) / u_fog.w)); if(a < 0.004) discard;
    vec3 c = pow(v_col.rgb * mix(0.85, 1.0, hot) + (1.0 - v_col.rgb) * hot * hot * 0.30, vec3(1.0 / 2.2));
    if(u_glow > 0.5){ gl_FragColor = vec4(c * a * hot * 0.5, a); return; }
    if(u_dark > 0.5){ vec4 v = veilAt(v_a.xy); c = c * (1.0 - v.a) + v.rgb; }
    gl_FragColor = vec4(c * a, a * 0.62);
}
