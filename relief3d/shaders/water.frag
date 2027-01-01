//지형 유체 표면. 종류: 0 물, 1 타르처럼 끈적한 것, 2 용융, 3 냉각수처럼 빛나는 것, 4 아르키사이트
uniform vec3 u_toSun; uniform float u_glow; uniform sampler2D u_pool; uniform sampler2D u_noise; uniform float u_ticks; uniform vec4 u_rip[12]; uniform float u_rips; varying vec2 v_kind;
POOL
FLOW
float fbm(vec2 p){ return noise(p, 0.0) * 0.56 + noise(p * 2.03 + 7.1, 0.0) * 0.28 + noise(p * 4.1 + 3.7, 0.0) * 0.16; }
vec2 small(vec2 p){ float t = u_time; return noised(p * 0.55 + vec2(t * 0.55, t * 0.34)).yz * 0.548 * calmed(1.6) + noised(p * 1.05 - vec2(t * 0.62, -t * 0.40)).yz * 0.571 * calmed(3.0) + noised(p * 2.1 + vec2(-t * 0.5, t * 0.9)).yz * 0.503 * calmed(6.0); } //잔물결의 기울기(세 겹)
//끓어오르는 거품: 칸마다 하나씩 부풀었다가 터진다
vec3 bubble(vec2 p, float cell, float rate){
    vec2 c = floor(p / cell); float h = hash(c + 3.7), ph = u_time * rate * (0.6 + 0.8 * h) + h * 17.0, n = floor(ph), f = fract(ph); float r = hash(c + n * 1.7);
    if(r < 0.68) return vec3(0.0);
    vec2 o = (c + 0.5 + (vec2(hash(c + n + 0.3), hash(c - n + 9.1)) - 0.5) * 0.5) * cell; float R = cell * 0.24 * smoothstep(0.0, 0.75, f) * (0.5 + r * 0.5); vec2 d = p - o; float l = length(d);
    if(f < 0.88) return l < R ? vec3(d / max(sqrt(R * R - l * l), R * 0.22) , 1.0) : vec3(0.0);
    float w = (f - 0.88) / 0.12, q = (l - R * (1.0 + w)) * 5.0, ring = exp(-q * q) * (1.0 - w); return vec3(d / max(l, 0.01) * ring * 0.8, 0.0);
}
float tex(vec2 u){ u = u * 128.0 - 0.5; vec2 i = floor(u), f = u - i; i = (i + 0.5) / 128.0; float d = 1.0 / 128.0; return mix(mix(texture2D(u_noise, i).r, texture2D(u_noise, i + vec2(d, 0.0)).r, f.x), mix(texture2D(u_noise, i + vec2(0.0, d)).r, texture2D(u_noise, i + vec2(d, d)).r, f.x), f.y); } //그림 보간의 계단을 피하려고 직접 섞는다
float tarNoise(vec2 p){ float b = u_ticks / 8000.0; return (tex(p / 360.0 + b * vec2(-0.9, 0.8)) + tex(p / 360.0 + b * 1.1 * vec2(-0.8, -1.0))) * 0.5; }
vec3 arkColor(vec2 p){
    const vec3 s1 = vec3(96.0, 131.0, 66.0) / 255.0, s2 = vec3(132.0, 169.0, 79.0) / 255.0, s3 = vec3(210.0, 221.0, 118.0) / 255.0;
    float a = u_ticks / 15000.0, b = u_ticks / 9000.0, n = (tex(p / 320.0 + a * vec2(-0.9, 0.8)) + tex(p / 320.0 + a * 1.1 * vec2(0.8, -1.0))) * 0.5; n = abs(n - 0.5) * 7.0 + 0.23;
    vec2 o = (vec2(tex(p / 340.0 + b * vec2(-0.9, 0.8)), tex(p / 340.0 + b * 1.1 * vec2(0.8, -1.0))) - 0.5) * 20.0; vec4 c = texture2D(u_pool, (p + o - u_area.xy) * u_area.z);
    vec3 hi = mix(s2, s3, smoothstep(s2.g - 0.13, s2.g - 0.07, c.g)); return max(s1, mix(mix(c.rgb, s2, smoothstep(0.48, 0.52, n)), hi, smoothstep(0.83, 0.87, n)));
}
float slagSoft(vec2 p){ float b = u_ticks / 5000.0; return (texture2D(u_noise, p / 400.0 + b * vec2(-0.9, 0.8)).r + texture2D(u_noise, p / 400.0 + b * 1.1 * vec2(0.8, -1.0)).r) * 0.5; }
float slagNoise(vec2 p){ float b = u_ticks / 5000.0; return (tex(p / 400.0 + b * vec2(-0.9, 0.8)) + tex(p / 400.0 + b * 1.1 * vec2(0.8, -1.0))) * 0.5; }
void main(){
    vec2 p = v_world.xy; g_px = max(length(dFdx(p)), length(dFdy(p)));
#ifdef WATER //물만 그리는 판. 다른 유체의 계산이 통째로 빠져 가볍다
    const bool water = true, tar = false, slag = false, cryo = false, ark = false;
#else
    float kind = floor(v_kind.x + 0.5); bool water = kind < 0.5, tar = abs(kind - 1.0) < 0.5, slag = abs(kind - 2.0) < 0.5, cryo = abs(kind - 3.0) < 0.5, ark = kind > 3.5;
#endif
    float visc = water || cryo ? 0.0 : 1.0;
    float bed = bedAt(p), dv = max(v_world.z - bed, (LEVEL - bed) * 0.6); if(dv < 0.004) discard;
    if(u_glow > 0.5 && !slag && !cryo && v_kind.y < 0.01) discard;
    vec3 v = u_eye - v_world; float dist = length(v); v /= dist; float near = 1.0 - smoothstep(60.0, 420.0, dist), calm = smoothstep(0.70, 1.0, cover(p));
    vec3 sw = swell(p, visc); vec2 gr = sw.yz * calm; vec2 rg = small(p);
    gr += rg * (visc > 0.5 ? 0.012 : 0.105) * mix(0.25, 1.0, near) * mix(0.45, 1.0, calm);
    float ring = 0.0; for(int i = 0; i < 12; i++){ if(float(i) >= u_rips) break; vec4 q = u_rip[i]; vec2 d = p - q.xy; float l = length(d), x = l - q.z; if(x > 14.0 || x < -1.0) continue; float a = exp(-max(x, 0.0) * 0.24) * q.w, f = x * 2.1 - u_time * 6.5; gr += d / max(l, 0.1) * cos(f) * a * 0.24; ring += max(sin(f), 0.0) * a * exp(-max(x, 0.0) * 0.8); }
    vec3 bb = vec3(0.0); if(tar || slag || ark){ bb = bubble(p, 9.0, 0.32) + bubble(p + 4.3, 6.1, 0.41); gr -= bb.xy * 0.9; }
    vec4 tn = toneAt(p); vec3 S = pow(tn.rgb, vec3(2.2)); float A = dim(), sh = lit(0.0013);
    //용융과 빛나는 유체의 무늬
    float lum = 0.0, shine = 0.0; vec3 hot = vec3(0.0); float t = u_time;
    if(slag){ //무늬의 경계(0.54, 0.60)는 게임의 slag.frag와 같은 식으로 구한다(원본의 200.0 / 2.0은 괄호가 없어 실제로는 400으로 나눈다)
        float e = 1.7, k = slagNoise(p); vec2 gk = vec2(slagSoft(p + vec2(e, 0.0)) - slagSoft(p - vec2(e, 0.0)), slagSoft(p + vec2(0.0, e)) - slagSoft(p - vec2(0.0, e))) / (2.0 * e); float gl = max(length(gk), 0.0012);
        float d1 = clamp((k - 0.54) / gl, -14.0, 14.0), d2 = clamp((k - 0.60) / gl, -14.0, 14.0); //경계까지의 거리. 안쪽(뜨거운 쪽)이 +
        vec2 q = p * 0.085, w = vec2(fbm(q * 0.9 + t * vec2(-0.022, 0.020)), fbm(q * 0.9 + 5.0 + t * vec2(0.020, -0.024))) - 0.5; vec2 bq = q * 2.6 + w * 1.6 - t * 0.012;
        float a = fbm(q + w * 0.9 + t * vec2(0.012, 0.007)), b = fbm(bq), eb = 0.02, bx = fbm(bq + vec2(eb * 2.6, 0.0)), by = fbm(bq + vec2(0.0, eb * 2.6)); vec2 bump = vec2(bx - b, by - b) / eb;
        float in1 = smoothstep(-0.30, 0.30, d1 + (b - 0.5) * 0.9), in2 = smoothstep(-0.7, 0.7, d2 + (b - 0.5) * 1.8);
        float vein = clamp(1.0 - abs(a - 0.47) * 24.0 + (b - 0.5) * 1.2, 0.0, 1.0) * 0.50; //껍질의 가는 틈
        float swirl = fbm(q * 1.7 + w * 2.6 + t * vec2(0.03, -0.02)); //뜨거운 곳 안의 일렁임
        float melt = 0.44 + (swirl - 0.5) * 0.75 + 0.42 * exp(-abs(d1) / 0.55) + 0.36 * exp(-abs(d2) / 1.8); melt = mix(melt, 0.86 + (swirl - 0.5) * 0.60, in2);
        float heat = clamp(mix(vein, melt, in1), 0.0, 1.0); heat = max(heat, bb.z * clamp(length(bb.xy) * 0.6 - 0.35, 0.0, 0.7));
        hot = mix(vec3(0.62, 0.10, 0.015), vec3(1.0, 0.30, 0.045), smoothstep(0.08, 0.50, heat)); hot = mix(hot, vec3(1.0, 0.80, 0.28), smoothstep(0.50, 1.0, heat)); lum = max(smoothstep(0.03, 0.38, heat), in1 * 0.92);
        vec3 lv = pow(texture2D(u_pool, (p - u_area.xy) * u_area.z).rgb, vec3(2.2)); S = lv * (0.24 + 0.46 * b) + vec3(1.0, 0.24, 0.03) * 0.42 * exp(min(d1, 0.0) / 1.5) * (1.0 - in1); //껍질과, 뜨거운 곳 둘레로 번진 빛
        gr += bump * 0.085 * (1.0 - in1 * 0.75) - gk / gl * exp(-d1 * d1 / 0.16) * 0.75; //껍질이 한 겹 높다
        shine = lum * (0.10 + 0.46 * heat * heat);
    }else if(cryo){ //게임의 cryofluid.frag와 같은 식과 색
        float w = abs(sin(p.x * 1.1 + p.y) + 0.1 * sin(2.5 * p.x) + 0.15 * sin(3.0 * p.y)) / 30.0, b = u_ticks / 5000.0;
        float k = w + (tex(p / 200.0 + b * vec2(-0.2, 0.8)) + tex(p / 200.0 + b * 1.1 * vec2(0.8, -1.0))) * 0.5, fw = fwidth(k) * 0.8 + 0.0006;
        float l1 = smoothstep(0.49 - fw, 0.49 + fw, k) * smoothstep(0.62 + fw, 0.62 - fw, k), l2 = smoothstep(0.54 - fw, 0.54 + fw, k) * smoothstep(0.57 + fw, 0.57 - fw, k);
        S = pow(texture2D(u_pool, (p - u_area.xy) * u_area.z).rgb, vec3(2.2)); hot = mix(S, pow(vec3(0.53, 0.83, 0.93), vec3(2.2)), l1); hot = mix(hot, pow(vec3(0.68, 0.90, 0.97), vec3(2.2)), l2); lum = 0.88 + 0.05 * l1; shine = 0.04 + 0.03 * l1 + 0.07 * l2;
    }else if(ark){ //게임의 arkycite.frag와 같은 식과 색. 단마다 두께를 주어 걸쭉하게 쌓인 것처럼 보이게 한다
        float e = 0.45; vec3 c0 = arkColor(p); float g0 = c0.g; vec2 dg = vec2(arkColor(p + vec2(e, 0.0)).g - arkColor(p - vec2(e, 0.0)).g, arkColor(p + vec2(0.0, e)).g - arkColor(p - vec2(0.0, e)).g) / (2.0 * e);
        vec2 q = p * 0.11, w = vec2(fbm(q + t * vec2(0.020, -0.016)), fbm(q + 6.0 - t * vec2(0.018, 0.021))) - 0.5; float b = fbm(q * 2.2 + w * 2.0), eb = 0.03; vec2 bump = vec2(fbm((q + vec2(eb, 0.0)) * 2.2 + w * 2.0) - b, fbm((q + vec2(0.0, eb)) * 2.2 + w * 2.0) - b) / eb;
        S = pow(c0, vec3(2.2)) * (0.66 + 0.62 * b); S += vec3(0.30, 0.42, 0.06) * clamp(length(dg) * 1.6, 0.0, 1.0) * 0.45; //단의 가장자리는 빛이 스며 밝다
        gr += dg * 1.9 + bump * 0.075; lum = 0.30 * smoothstep(0.62, 0.87, g0); hot = S; shine = 0.0;
    }else if(tar){ //게임의 tar.frag와 같은 식. 밝은 띠는 천천히 밀려 접힌 주름으로 세운다
        float e = 0.8, b0 = u_ticks / 8000.0, k = tarNoise(p); vec2 gk = vec2(tarNoise(p + vec2(e, 0.0)) - tarNoise(p - vec2(e, 0.0)), tarNoise(p + vec2(0.0, e)) - tarNoise(p - vec2(0.0, e))) / (2.0 * e); float gl = max(length(gk), 0.0012);
        float d1 = clamp((k - 0.54) / gl, -14.0, 14.0), d2 = clamp((0.58 - k) / gl, -14.0, 14.0), band = smoothstep(-0.35, 0.35, d1) * smoothstep(-0.35, 0.35, d2);
        vec3 lv = pow(texture2D(u_pool, (p - u_area.xy) * u_area.z).rgb, vec3(2.2)); vec2 q = p * 0.075, w = vec2(fbm(q + t * vec2(0.012, -0.010)), fbm(q + 3.0 - t * vec2(0.011, 0.013))) - 0.5; float b = fbm(q * 2.0 + w * 2.4), eb = 0.03; vec2 bump = vec2(fbm((q + vec2(eb, 0.0)) * 2.0 + w * 2.4) - b, fbm((q + vec2(0.0, eb)) * 2.0 + w * 2.4) - b) / eb;
        S = lv * mix(vec3(0.33, 0.33, 0.46), vec3(1.0), band) * (0.75 + 0.5 * b); gr += bump * 0.07 + gk / gl * (exp(-d1 * d1 / 0.5) - exp(-d2 * d2 / 0.5)) * 0.38;
    }
    if(v_kind.y > 0.01 && !slag && !cryo){ lum = max(lum, v_kind.y); hot = S * 1.3; shine = v_kind.y * 0.35; }
    if(u_glow > 0.5){ gl_FragColor = vec4(pow(hot, vec3(1.0 / 2.2)) * shine * smoothstep(0.0, 0.3, dv), 1.0); return; }
    vec3 n = normalize(vec3(-gr, 1.0)); float nv = max(dot(n, v), 0.03);
    //뒤쪽(바닥, 잠긴 건물)을 굴절시켜 읽는다
    vec2 uv0 = screenAt(v_world).xy; vec3 q0 = worldAt(uv0); if(distance(q0, u_eye) < dist - 0.35) q0 = vec3(p, bed); /* 앞을 가린 물체의 윤곽 표본 */ float dz = max(v_world.z - q0.z, 0.0);
    vec3 r1 = refract(-v, n, 1.0 / 1.33); vec2 off = screenAt(v_world + r1 * (min(dz, 6.0) / max(-r1.z, 0.3))).xy - uv0; off *= smoothstep(0.0, 0.8, dz); vec3 q1 = worldAt(uv0 + off); if(v_world.z - q1.z < 0.5 * dz){ off *= 0.35; q1 = worldAt(uv0 + off); if(v_world.z - q1.z < 0.5 * dz){ off = vec2(0.0); q1 = q0; } } //물가 땅이 물속에 비치지 않게
    vec3 bg = behind(uv0 + off); float path = clamp(max(v_world.z - q1.z, 0.0) / max(-r1.z, 0.35), 0.0, 40.0);
    float mx = max(max(S.r, S.g), max(S.b, 0.001)), dens = water ? 0.30 : cryo ? 0.75 : 5.0; vec3 T = exp(-path * dens * (1.25 - S / mx));
    float nl = max(dot(n, u_toSun), 0.0) / u_toSun.z; vec3 vol = S * (0.62 + 0.46 * nl * sh) * (1.0 + sw.x * calm * (water ? 2.2 : 0.6)); vol = mix(vol, hot * (slag ? 1.12 : 0.72 + 0.34 * nl * mix(0.6, 1.0, sh)), lum);
    vec3 c = bg * T + vol * (1.0 - T) * A;
    float solid = 1.0 - lum * 0.75, F = 0.02 + 0.98 * pow(1.0 - nv, 5.0); if(tar) F = 0.05 + 0.95 * pow(1.0 - nv, 5.0); F *= slag ? 0.35 * solid : 1.0;
    vec3 r = reflect(-v, n); r.z = abs(r.z) + 0.01; r = normalize(r); vec4 s = vec4(0.0); if(F > 0.028){ s = trace(v_world + vec3(0.0, 0.0, 0.05), r, 70.0, 1.0); s.a *= smoothstep(0.028, 0.045, F); } //거의 비치지 않는 각도에서는 주변 반사를 찾지 않는다
    vec3 sk = sky(r, tar ? 0.10 : 0.05) * 0.85;
    float edge = smoothstep(0.0, 0.25, dv); c = mix(c, mix(sk * A, s.rgb, s.a), clamp(F * 1.15, 0.0, 0.92) * edge);
    vec3 h = normalize(u_toSun + v); float nh = max(dot(n, h), 0.0); c += vec3(1.0, 0.96, 0.88) * sh * A * edge * (slag ? pow(nh, 40.0) * 0.12 * solid : pow(nh, tar ? 160.0 : 420.0) * (tar ? 0.9 : 1.9) + pow(nh, 40.0) * 0.045);
    if(water || cryo){ //물가와 물체 둘레의 거품
        float w = min(dz, dv), f = w > 1.5 ? 0.0 : noise(p * 0.9 + vec2(t * 0.35, -t * 0.22), 0.0) * 0.6 + noise(p * 2.3 - vec2(t * 0.3, t * 0.5), 0.0) * 0.4, line = w > 1.5 ? 0.0 : smoothstep(0.62, 0.0, w + (f - 0.5) * 0.9), wash = smoothstep(0.10, 0.0, abs(fract(w * 0.62 - t * 0.16) - 0.5) - 0.02) * smoothstep(1.5, 0.35, w) * step(0.45, f);
        float foam = clamp(line * 0.85 + wash * 0.40 + ring * 0.55, 0.0, 1.0) * edge; c = mix(c, (water ? vec3(0.62, 0.70, 0.76) : vec3(0.60, 0.88, 0.95)) * (0.55 + 0.50 * nl * sh) * A, foam * 0.72);
    }
    gl_FragColor = vec4(pow(max(c, 0.0), vec3(1.0 / 2.2)), smoothstep(0.004, 0.06, dv));
}
