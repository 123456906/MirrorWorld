uniform sampler2D u_texture;
uniform float u_time;
uniform float u_intensity;
uniform vec2 u_texsize;

varying vec2 v_texCoords;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

void main() {
    vec2 uv = v_texCoords;
    vec2 center = uv - 0.5;
    float dist = length(center);

    // 镜面潮汐：从屏幕中心向外扩散的径向涟漪
    float wave = sin(dist * 42.0 - u_time * 7.0) * 0.0035 * u_intensity;
    uv += normalize(center + vec2(0.0001)) * wave * smoothstep(0.02, 0.55, dist);

    // 切片错位：少量横向扫描行在充能时产生瞬移感
    float row = floor(uv.y * 64.0);
    float slice = step(0.90, hash(vec2(row, floor(u_time * 12.0))));
    uv.x += (hash(vec2(row, 7.0)) - 0.5) * 0.02 * slice * u_intensity;

    // 色散：越靠近屏幕边缘越明显
    vec2 ca = center * (0.0015 + 0.0045 * u_intensity);
    vec4 base = texture2D(u_texture, uv);
    float r = texture2D(u_texture, uv + ca).r;
    float b = texture2D(u_texture, uv - ca).b;
    vec3 col = vec3(r, base.g, b);

    // 边缘暖白辉光 + 暗角
    float edge = smoothstep(0.32, 0.86, dist);
    col += vec3(1.0, 0.86, 0.58) * edge * 0.14 * u_intensity;
    col *= 1.0 - edge * 0.22 * u_intensity;

    // 极淡的亮白扫描线
    col += vec3(0.9, 0.95, 1.0) * sin((uv.y + u_time * 0.05) * u_texsize.y * 1.5708) * 0.018 * u_intensity;

    gl_FragColor = vec4(col, base.a);
}
