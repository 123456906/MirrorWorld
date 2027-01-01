//연기와 불을 부피로 그린다: 눈에서 나간 선이 덩어리를 지나는 구간을 몇 걸음 나눠 짙기를 모으고, 처음 만나는 겉면에서 햇빛을 계산한다
//v_a: 중심과 반지름, v_b: 축과 그 방향 반길이, v_c: 무늬 자리와 무늬 크기(불꽃은 흐름), v_d: 모양(0 연기, 1 불꽃, 2 불똥, 3 불 고리), 달아오른 정도(불꽃은 거칠게 일렁이는 정도), 짙기(불꽃은 무늬 크기), 걸음 수, v_day: 햇빛이 드는 정도
uniform sampler3D u_noise; uniform sampler2D u_zbuf; uniform vec4 u_lens; uniform vec3 u_front; uniform vec3 u_toSun; uniform float u_glow; uniform float u_dark; //u_dark: 조명이나 안개 규칙이 있어 어둠을 씌워야 할 때 1, u_lens: 가까운 면, 먼 면, 화면 한 점의 폭과 높이
flat varying vec4 v_a; flat varying vec4 v_b; flat varying vec4 v_c; flat varying vec4 v_d; flat varying vec4 v_col; flat varying float v_lod; varying float v_day;
const float BALL = 1.5, FIRE = 1.22; //덩어리가 게임이 준 크기보다 넘쳐 나올 수 있는 만큼
vec4 fuzz(vec3 p, float lod){ return textureLod(u_noise, p, lod); }
float ball(vec3 q, float lod){ vec4 f = fuzz(q * v_c.w + v_c.xyz, lod); float k = max(length(q) - 1.15, 0.0); return 1.17 - length(q + (f.gba - 0.5) * 1.05) + (f.r - 0.5) * 0.75 - k * k * 3.0; } //부드러운 흐름으로 자리를 밀어 공처럼 둥글기만 하지 않게 한다
void main(){
    vec3 d = normalize(v_world - u_eye), o = v_world - v_a.xyz, n = v_b.xyz; float oa = dot(o, n), da = dot(d, n), eye = distance(v_world, u_eye);
    vec3 qo = (o - n * oa) / v_a.w + n * (oa / v_b.w), qd = (d - n * da) / v_a.w + n * (da / v_b.w);
    float A = dot(qd, qd), B = dot(qo, qd), C = dot(qo, qo) - 1.0, D = B * B - A * C; if(D <= 0.0) discard; D = sqrt(D);
    float z = texture2D(u_zbuf, gl_FragCoord.xy * u_lens.zw).r, wall = u_lens.x * u_lens.y / (u_lens.y - z * (u_lens.y - u_lens.x)) / dot(d, u_front) - eye; //뒤에 있는 물체까지의 거리
    float t0 = max((-B - D) / A, 1.0 - eye), t1 = min((-B + D) / A, wall); if(t1 <= t0) discard;
    float veil = 1.0 - smoothstep(0.72, 1.0, distance(v_world.xy, u_eye.xy) / u_fog.w); vec3 base = v_col.rgb; float form = v_d.x, acc = 0.0, heat = v_d.y; vec3 rgb = vec3(0.0);
    int N = int(v_d.w);
    if(form < 0.5){ //연기
        float R = v_a.w / BALL, dt = (t1 - t0) / float(N) / R, lod = max(log2(v_lod * BALL * v_c.w * 64.0), 0.0); vec3 q0 = (o + d * t0) / R, hit = vec3(0.0);
        for(int i = 0; i < N; i++){ vec3 q = q0 + d * (dt * (float(i) + 0.5)); float F = ball(q, lod); if(F > 0.0){ float a = (1.0 - acc) * (1.0 - exp(-F * dt * v_d.z)); hit += q * a; acc += a; } }
        if(acc < 0.004) discard; hit /= acc;
        lod += 1.0; float e = 0.24, h = fuzz(hit * v_c.w + v_c.xyz, lod).r; vec3 g = vec3(fuzz((hit + vec3(e, 0.0, 0.0)) * v_c.w + v_c.xyz, lod).r, fuzz((hit + vec3(0.0, e, 0.0)) * v_c.w + v_c.xyz, lod).r, fuzz((hit + vec3(0.0, 0.0, e)) * v_c.w + v_c.xyz, lod).r) - h;
        vec3 m = normalize((hit - d * max(dot(hit, d) + 0.25, 0.0)) * 0.95 - d * 0.30 - g / e * 0.42); float b = dot(hit, u_toSun), far = min(-b + sqrt(max(b * b - dot(hit, hit) + 1.3, 0.0)), 1.7); //far: 해 쪽으로 덩어리를 빠져나가는 길이
        float soft = clamp(dot(normalize(hit - d * (max(dot(hit, d) + 0.25, 0.0) + 0.3)), u_toSun) * 0.62 + 0.38, 0.0, 1.0); //잔 요철을 뺀 큰 덩어리의 밝기. 연기 속은 빛이 흩어져 들어오므로 깊은 골도 이 밝기의 6할보다 어두워지지 않게 한다
        float day = max(clamp(dot(m, u_toSun) * 0.62 + 0.38, 0.0, 1.0), soft * 0.60) * exp(-far * 0.55), cave = clamp(0.86 + (h - 0.45) * 0.6, 0.72, 1.06);
        vec3 c = base * (vec3(1.0, 0.95, 0.86) * 1.7 * day * v_day + mix(vec3(0.20, 0.19, 0.20), vec3(0.40, 0.44, 0.52), m.z * 0.5 + 0.5) * cave); c = min(c, 0.55) + 0.47 * (1.0 - exp(-max(c - 0.55, 0.0) / 0.47)); //흰 연기도 밝은 쪽의 요철이 날아가지 않게 밝은 끝을 눌러 준다
        float T = smoothstep(0.25, 1.0, acc) * smoothstep(0.22, 0.72, h + 0.10 * m.z); vec3 hotc = mix(pow(base, vec3(1.3)) * 0.95, base * 1.2, smoothstep(0.0, 0.45, T)); hotc = mix(hotc, (base + (1.0 - base) * vec3(0.55, 0.27, 0.10)) * 1.4, smoothstep(0.45, 1.0, T)); //달아오른 연기: 가장자리는 게임이 준 색, 속은 더 밝다
        rgb = mix(c, hotc, heat); if(u_glow > 0.5) rgb = hotc * heat; acc *= v_col.a * veil;
    }else if(form < 1.5){ //불꽃: 축을 따라 가늘어지고, 위로 흐르는 무늬에 밀려 일렁인다
        float R = v_a.w / FIRE, H = v_b.w * 2.0 / 1.06, dt = (t1 - t0) / float(N), lod = max(log2(v_lod * v_a.w * v_d.z * 64.0), 0.0), T = 0.0, calm = step(v_d.y, 0.9); //calm: 모닥불(1)이 아니라 화구, 포구, 엔진에서 한 줄기로 뿜는 불
        for(int i = 0; i < N; i++){
            vec3 p = o + d * (t0 + dt * (float(i) + 0.5)); float along = dot(p, n), y = along / H + 0.5; vec3 r = (p - n * along) / R, s = p * v_d.z + v_c.xyz - n * v_c.w;
            vec4 f = fuzz(s, lod); vec3 k = f.gba - 0.5; r += (k - n * dot(k, n)) * mix(0.85 + 1.9 * y, 0.7 + 1.1 * y * (1.3 - y), calm) * v_d.y; float up = clamp(y, 0.0, 1.0);
            float F = pow(1.0 - up, mix(0.8, 0.7, calm)) * mix(smoothstep(-0.05, 0.02, y), smoothstep(-0.03, 0.18, y) * 1.15, v_d.y) - length(r) + (f.r - 0.5) * mix(0.15 + 0.9 * up, 0.15 + 0.7 * up * (1.4 - up), calm) * v_d.y;
            if(F > 0.0){ float a = (1.0 - acc) * (1.0 - exp(-F * dt / R * 4.4)); T += a * clamp(F * 1.15 + (f.g - 0.5) * 1.5 * v_d.y + 0.10, 0.0, 1.0) * (1.0 - 0.55 * up); acc += a; }
        }
        if(acc < 0.004) discard; T /= acc; heat = T;
        vec3 deep = pow(base, vec3(1.35)) * 0.80, core = (base + (1.0 - base) * vec3(0.60, 0.46, 0.17)) * mix(1.45, 1.22, calm); rgb = mix(mix(deep, base * 1.12, smoothstep(0.0, 0.38, T)), core, smoothstep(0.34, 1.0, T)); acc *= v_col.a * veil;
    }else if(form < 2.5){ //불똥: 가운데가 하얗게 달아오른 가는 줄기
        float m = sqrt(max(C + 1.0 - B * B / A, 0.0)), y = dot(qo + qd * (-B / A), n), f = max(1.0 - m / mix(0.30, 1.0, smoothstep(-0.9, 0.5, y)), 0.0); acc = smoothstep(0.0, 0.55, f) * smoothstep(0.0, 0.5, (t1 - t0) * A / (2.0 * D)) * (0.62 + 0.38 * y); rgb = mix(base * 1.3, vec3(1.0, 0.96, 0.84) * 1.8, smoothstep(0.30, 0.95, f)); acc *= v_col.a * veil;
    }else{ //불 고리: 화구를 도는 플라스마. v_c.w: 돌아간 각도, v_d.z: 고리 반지름
        float R = v_d.z, w = (v_a.w - R) / 1.6, H = v_b.w / 1.56, dt = (t1 - t0) / float(N), lod = max(log2(v_lod * v_a.w * 0.07 * 64.0), 0.0), T = 0.0, cs = cos(v_c.w), sn = sin(v_c.w);
        for(int i = 0; i < N; i++){
            vec3 p = o + d * (t0 + dt * (float(i) + 0.5)); vec4 f = fuzz(vec3(cs * p.x + sn * p.y, cs * p.y - sn * p.x, p.z) * 0.07 + v_c.xyz, lod); float y = p.z / H * 0.5 + 0.5;
            float F = 0.62 - length(vec2((length(p.xy) - R) / w, p.z / H)) + (f.r - 0.5) * 1.3 + (f.g - 0.5) * 1.1 - max(y - 0.5, 0.0) * 0.5; if(F > 0.0){ float a = (1.0 - acc) * (1.0 - exp(-F * dt / w * 2.6)); T += a * clamp(F * 1.3, 0.0, 1.0); acc += a; }
        }
        if(acc < 0.004) discard; T /= acc; heat = T; rgb = mix(base * 1.1, (base + (1.0 - base) * vec3(0.65, 0.55, 0.35)) * 1.6, smoothstep(0.15, 0.85, T)); acc *= v_col.a * veil;
    }
    if(acc < 0.003) discard;
    if(u_glow > 0.5){ gl_FragColor = vec4(pow(max(rgb, 0.0), vec3(1.0 / 2.2)) * acc * (form < 0.5 ? 0.6 : form < 1.5 ? mix(0.5, 0.36, step(v_d.y, 0.9)) : form < 2.5 ? 0.38 : 0.75), acc); return; }
    vec3 c = pow(max(rgb, 0.0), vec3(1.0 / 2.2)); if(u_dark > 0.5){ vec4 v = veilAt(v_a.xy); c = c * (1.0 - v.a) + v.rgb; } float cover = form < 0.5 ? 1.0 : form < 1.5 ? mix(0.45, 0.97, smoothstep(0.0, 0.45, heat)) : form < 2.5 ? 0.75 : 0.35; //얇은 불꽃은 뒤를 어둡게 하지 않고 빛만 더한다
    gl_FragColor = vec4(c * acc, acc * cover);
}
