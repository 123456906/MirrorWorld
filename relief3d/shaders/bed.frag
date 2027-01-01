//지형 유체의 바닥과 물가
uniform sampler2D u_tex; uniform sampler2D u_pool; uniform vec3 u_toSun; varying vec2 v_kind;
POOL
FLOW
GROUND
//움직이는 점들 사이의 경계가 그물처럼 이어진다
float web(vec2 p){
    vec2 c = floor(p), f = p - c; float a = 9.0, b = 9.0;
    for(int y = -1; y <= 1; y++) for(int x = -1; x <= 1; x++){ vec2 o = vec2(float(x), float(y)), k = c + o; float h = hash(k + 1.3), g = hash(k * 1.7 + 8.1); o += 0.5 + 0.38 * vec2(sin(u_time * (0.5 + h * 0.6) + h * 40.0), cos(u_time * (0.5 + g * 0.6) + g * 40.0)); o -= f; float d = dot(o, o); if(d < a){ b = a; a = d; }else b = min(b, d); }
    float e = clamp(1.0 - (sqrt(b) - sqrt(a)) * 2.4, 0.0, 1.0); return e * e * e;
}
void main(){
    vec2 p = v_world.xy, uv = (p - u_area.xy) * u_area.z; vec4 pl = texture2D(u_pool, uv); vec3 land = texture2D(u_tex, uv).rgb; float z = v_world.z, e = 0.45;
    vec2 g = vec2(bedAt(p + vec2(e, 0.0)) - bedAt(p - vec2(e, 0.0)), bedAt(p + vec2(0.0, e)) - bedAt(p - vec2(0.0, e))) / (2.0 * e);
    float dry = smoothstep(LEVEL - 0.02, LEVEL + 0.10, z);
    vec3 c = mix(land, pl.rgb / max(pl.a, 0.02), clamp(pl.a * 1.2, 0.0, 1.0));
    if(pl.a > 0.05 && dry > 0.0 && dot(g, g) > 0.0001){ vec2 o = normalize(g) * 2.4 * u_area.z; vec4 q = texture2D(u_pool, uv + o); c = mix(c, texture2D(u_tex, uv + o).rgb, dry * (1.0 - q.a)); } //수면 위로 드러난 자리는 땅 그림으로
    vec3 n = normalize(vec3(-g, 1.0)); float s = lit(0.0013), dep = LEVEL - z, k = clamp(dot(n, u_toSun) / u_toSun.z, 0.55, 1.22);
    c *= mix(1.0, 0.70, smoothstep(LEVEL + 0.30, LEVEL + 0.02, z)); //젖은 땅
    c = mix(c, toneAt(p).rgb * 0.92, smoothstep(1.4, 4.0, dep) * 0.75); //깊은 바닥은 무늬가 보이지 않는다
    if(dep > 0.0 && (v_kind.x < 0.5 || abs(v_kind.x - 3.0) < 0.5)){ //물결이 모은 빛 무늬
        float w = s <= 0.0 ? 0.0 : web(p * 0.30 + 0.35 * vec2(noise(p * 0.21 + u_time * 0.17, 0.0), noise(p * 0.21 + 5.0 - u_time * 0.15, 0.0))) * 0.65 + web(p * 0.47 + 11.0) * 0.45;
        c *= 0.94 + s * w * smoothstep(0.0, 0.6, dep) * exp(-dep * 0.35) * 0.50;
    }
    vec3 under = c * mix(vec3(0.52, 0.53, 0.64), vec3(1.0), s) * k; float wet = smoothstep(LEVEL + 0.30, LEVEL + 0.02, z), up = dry * (1.0 - clamp(pl.a * 1.2, 0.0, 1.0));
    if(up > 0.0) under = mix(under, terrain(u_tex, v_world, g, u_toSun, s, wet) * mix(1.0, 0.70, wet), up);
    gl_FragColor = vec4(finish(under, 1.0), 1.0);
}
