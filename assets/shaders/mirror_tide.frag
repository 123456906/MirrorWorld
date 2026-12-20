uniform sampler2D u_texture;
uniform float u_time;
uniform float u_intensity;
uniform vec2 u_texsize;

varying vec2 v_texCoords;

float hash(vec2 p){
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

float vnoise(vec2 p){
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + vec2(1.0, 0.0));
    float c = hash(i + vec2(0.0, 1.0));
    float d = hash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p){
    float v = 0.0;
    float a = 0.5;
    for(int i = 0; i < 4; i++){
        v += a * vnoise(p);
        p = p * 2.03 + vec2(17.3, 9.1);
        a *= 0.5;
    }
    return v;
}

void main(){
    vec2 uv = v_texCoords;
    vec2 center = uv - 0.5;
    float aspect = u_texsize.x / max(u_texsize.y, 1.0);
    vec2 p = vec2(center.x * aspect, center.y);
    float dist = length(p);
    float intensity = clamp(u_intensity, 0.0, 1.5);

    // ---------- 1. 平滑的镜潮折射（无切片错位 / 无扫描线） ----------
    vec2 flow = vec2(u_time * 0.055, -u_time * 0.038);
    float n1 = fbm(p * 3.1 + flow);
    float n2 = fbm(p * 6.2 - flow * 1.6 + vec2(3.7, 1.9));
    float ripple = sin(dist * 26.0 - u_time * 4.2 + n1 * 2.8) * 0.5 + 0.5;

    vec2 dir = dist > 0.0001 ? normalize(center) : vec2(0.0);
    float radialFalloff = smoothstep(0.03, 0.62, dist);
    float wave = (ripple - 0.5) * 0.0020 * intensity;
    vec2 refr = vec2(n2 - 0.5, n1 - 0.5) * 0.0022 * intensity * smoothstep(0.06, 0.58, dist);
    uv += dir * wave * radialFalloff + refr;

    // ---------- 2. 边缘色散（仅在屏幕外围轻微出现） ----------
    float caAmt = (0.0005 + 0.0018 * intensity) * smoothstep(0.18, 0.85, dist);
    vec2 ca = dir * caAmt;
    vec3 col;
    col.r = texture2D(u_texture, uv + ca).r;
    col.g = texture2D(u_texture, uv).g;
    col.b = texture2D(u_texture, uv - ca).b;

    // ---------- 3. 柔和高光泛光（五采样近似 bloom） ----------
    vec3 tap = vec3(0.0);
    float blurOff = 0.0028 * (0.35 + intensity * 0.65);
    tap += texture2D(u_texture, uv + vec2(blurOff, 0.0)).rgb;
    tap += texture2D(u_texture, uv - vec2(blurOff, 0.0)).rgb;
    tap += texture2D(u_texture, uv + vec2(0.0, blurOff)).rgb;
    tap += texture2D(u_texture, uv - vec2(0.0, blurOff)).rgb;
    tap *= 0.25;
    float lum = dot(tap, vec3(0.299, 0.587, 0.114));
    float bloomMask = (smoothstep(0.52, 1.0, lum) * 0.55 + 0.10) * intensity;
    col = mix(col, max(col, tap), clamp(bloomMask * 0.55, 0.0, 0.45));

    // ---------- 4. 缓动的镜潮光带 + 扩散光环 ----------
    float angle = atan(center.y, center.x);
    float tide = fbm(vec2(angle * 1.6, dist * 4.8 - u_time * 0.28));
    float band = smoothstep(0.58, 0.92, tide);
    float ringR = 0.18 + 0.22 * fract(u_time * 0.11);
    float ring = smoothstep(0.16, 0.0, abs(dist - ringR));
    vec3 tideCol = mix(vec3(0.62, 0.86, 1.0), vec3(1.0, 0.87, 0.64), 0.38);
    col += tideCol * (band * 0.050 + ring * 0.040) * intensity * smoothstep(0.06, 0.42, dist);

    // ---------- 5. 轻微提亮与柔和暗角 ----------
    float edge = smoothstep(0.42, 0.96, dist);
    col *= 1.0 - edge * 0.16 * intensity;
    col += vec3(0.86, 0.93, 1.0) * 0.015 * intensity;

    gl_FragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
