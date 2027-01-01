//총알 뒤에 남는 띠. 세로 자리는 0이 끝, 1이 머리다. v_kind: 0 빛, 1 불(불을 머금은 탄, 미사일의 분사), 2 연기와 김, 3 번개
uniform sampler2D u_zbuf; uniform sampler3D u_noise; uniform vec4 u_lens; uniform vec3 u_front; uniform float u_glow; uniform float u_dark; uniform float u_clock; varying vec2 v_at; varying vec4 v_col; varying float v_wide; flat varying float v_seed; flat varying float v_kind;
float bell(float a){ return exp(-a * a); }
vec4 fuzz(vec3 p){ return textureLod(u_noise, p, 0.0); }
void main(){
    vec3 w = v_world - u_eye; float t = length(w); vec3 d = w / t; float z = texture2D(u_zbuf, gl_FragCoord.xy * u_lens.zw).r, wall = u_lens.x * u_lens.y / (u_lens.y - z * (u_lens.y - u_lens.x)) / dot(d, u_front), see = clamp((wall - t) / max(v_wide, 0.3) + 0.5, 0.0, 1.0); if(see <= 0.0) discard;
    float across = v_at.x / max(v_wide, 1e-4), e = abs(across), k = v_at.y, shine = 0.10; vec3 hue = v_col.rgb; vec4 c; float keep = v_col.a * see * (1.0 - smoothstep(0.72, 1.0, distance(v_world.xy, u_eye.xy) / u_fog.w)); if(u_dark > 0.5) keep *= 1.0 - veilAt(v_world.xy).a;
    if(v_kind > 2.5){ float I = bell(e / 0.55); c.rgb = mix(hue, vec3(1.0), smoothstep(0.35, 0.9, I)) * I + hue * bell(e / 1.35) * 0.55; c.a = I * 0.85; shine = 0.22; }
    else if(v_kind > 1.5){ //연기와 김: 세상에 멈춰 선 채 뒤로 갈수록 퍼지고 옅어진다
        float n = fuzz(v_world * 0.055 + vec3(v_seed * 3.0, 0.0, -u_clock * 0.12)).r, m = fuzz(v_world * 0.13 + vec3(v_seed * 7.0)).r, q = e * (1.0 + (n - 0.5) * 1.6), a = (1.0 - smoothstep(0.15, 1.25, q)) * smoothstep(0.18, 0.62, n * 0.6 + m * 0.4 + k * 0.22) * smoothstep(0.0, 0.55, k) * (1.0 - smoothstep(0.80, 1.0, k)); c = vec4(hue * (0.72 + 0.5 * m) * a, a); shine = 0.0;
    }else if(v_kind > 0.5){ //불: 뒤로 핥아 나가며 하양, 노랑, 제 색, 어두운 끝으로 식는다
        float g = 1.0 - k, a = fuzz(vec3(across * 0.10 + v_seed * 5.0, g * 0.42 - u_clock * 1.9, u_clock * 0.35)).g, b = fuzz(vec3(across * 0.22 + v_seed * 8.0, g * 0.9 - u_clock * 3.1, v_seed)).b, body = a * 0.62 + b * 0.38, edge = e * mix(0.85, 1.35, g) + (body - 0.5) * mix(0.8, 2.4, g) + g * 0.55, I = (1.0 - smoothstep(0.35, 1.05, edge)) * (1.0 - smoothstep(0.80, 0.99, k)), heat = clamp(I * 1.25 - g * 0.75 - e * 0.35, 0.0, 1.0);
        vec3 f = mix(hue * 0.75, hue * vec3(1.05, 1.35, 1.5) + 0.08, smoothstep(0.05, 0.5, heat)); f = mix(f, vec3(1.0, 0.97, 0.88), smoothstep(0.45, 0.95, heat)); c.a = I * mix(0.92, 0.35, g); c.rgb = f * c.a + hue * bell(e / 1.4) * 0.28 * k * (1.0 - smoothstep(0.80, 0.99, k)); shine = 0.17;
    }else{ //빛: 가운데가 밝은 둥근 줄기
        float n = fuzz(vec3(v_seed * 5.0 + across * 0.06, k * 0.5 - u_clock * 1.4, u_clock * 0.3)).g, m = fuzz(vec3(v_seed * 9.0, k * 1.3 - u_clock * 2.3, across * 0.13)).b, tear = (1.0 - k) * 0.8, q = e * (1.0 + (n - 0.5) * tear * 0.9), round = sqrt(max(1.0 - min(q, 1.0) * min(q, 1.0), 0.0)), body = (1.0 - smoothstep(0.82, 1.08, q)) * clamp(1.0 - tear * (1.0 - smoothstep(0.32, 0.6, m)) * 0.8, 0.0, 1.0);
        c.rgb = mix(hue * (0.62 + 0.45 * round), mix(hue, vec3(1.0), 0.75), bell(q / 0.42) * (0.20 + 0.55 * k * k)) * body; c.a = body * 0.90; c.rgb += hue * bell(e / 1.35) * (0.10 + 0.22 * k) * (1.0 - body * 0.7) * (1.0 - smoothstep(0.80, 0.99, k));
    }
    c *= keep; if(max(max(c.r, c.g), max(c.b, c.a)) < 0.004) discard; gl_FragColor = u_glow > 0.5 ? vec4(min(c.rgb, vec3(1.3)) * shine, 0.0) : c;
}
