//이미 그려진 화면과 깊이를 읽는다. 유리와 물이 뒤쪽을 굴절시켜 보여주고 주변 건물을 비추는 데 쓴다
uniform sampler2D u_back; uniform sampler2D u_zbuf; uniform mat4 u_inv; uniform mat4 u_proj;
vec3 worldAt(vec2 uv){ vec4 w = u_inv * vec4(vec3(uv, texture2D(u_zbuf, uv).r) * 2.0 - 1.0, 1.0); return w.xyz / w.w; }
vec3 screenAt(vec3 p){ vec4 c = u_proj * vec4(p, 1.0); return vec3(c.xy / c.w * 0.5 + 0.5, c.w); }
vec3 behind(vec2 uv){ return pow(texture2D(u_back, uv).rgb, vec3(2.2)); }
float grain(vec2 p){ return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))); }
//반사 광선을 화면 안에서 따라간다. a = 맞은 정도
//화면 좌표는 t에 대해 1차식이라 처음 한 번만 변환하고, 깊이 비교는 같은 시선 위의 두 점이므로 시선 방향 깊이의 비로 구한다(행렬 곱 없이 같은 값)
vec4 trace(vec3 p, vec3 r, float reach, float loose){
    vec4 P = u_proj * vec4(p, 1.0), R = u_proj * vec4(r, 0.0); vec3 o = p - u_eye; float A = dot(o, o), B = 2.0 * dot(o, r), zk = u_inv[2].w * 2.0, zb = u_inv[3].w - u_inv[2].w;
    float t = 0.35, last = 0.0, g = 1.0 + 0.10 * reach / (reach + 10.0) + 0.20; t *= 1.0 + 0.6 * loose * (grain(gl_FragCoord.xy) - 0.5);
    for(int i = 0; i < 18; i++){
        vec3 c = P.xyw + R.xyw * t; vec2 uv = c.xy / c.z * 0.5 + 0.5;
        if(c.z < 0.2 || uv.x < 0.0 || uv.y < 0.0 || uv.x > 1.0 || uv.y > 1.0 || t > reach) break;
        float d = sqrt(A + t * (B + t)) * (1.0 - 1.0 / ((texture2D(u_zbuf, uv).r * zk + zb) * c.z));
        if(d > 0.03){
            if(d > 1.2 + t * 0.35) { last = t; t = t * g + 0.25; continue; }
            float lo = last, hi = t; for(int k = 0; k < 4; k++){ float m = (lo + hi) * 0.5; c = P.xyw + R.xyw * m; if(1.0 - 1.0 / ((texture2D(u_zbuf, c.xy / c.z * 0.5 + 0.5).r * zk + zb) * c.z) > 0.03 / sqrt(A + m * (B + m))) hi = m; else lo = m; }
            c = P.xyw + R.xyw * hi; uv = c.xy / c.z * 0.5 + 0.5; vec2 e = smoothstep(vec2(0.0), vec2(0.06), uv) * smoothstep(vec2(0.0), vec2(0.06), 1.0 - uv);
            float dd = sqrt(A + hi * (B + hi)) * (1.0 - 1.0 / ((texture2D(u_zbuf, uv).r * zk + zb) * c.z)); return vec4(behind(uv), (1.0 - smoothstep(0.15, 0.9, dd)) * e.x * e.y * (1.0 - smoothstep(reach * 0.6, reach, t)));
        }
        last = t; t = t * g + 0.25;
    }
    return vec4(0.0);
}
//어둠·안개가 이 자리에서 남기는 밝기
float dim(){ return clamp((finish(vec3(1.0), 1.0) - finish(vec3(0.0), 1.0)).g, 0.0, 1.0); }
