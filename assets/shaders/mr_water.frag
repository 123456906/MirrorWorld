precision mediump float;

varying vec2 v_texCoords;

uniform sampler2D u_texture;
uniform sampler2D u_noise;
uniform vec2 u_campos;
uniform vec2 u_resolution;
uniform float u_time;
uniform float u_reflection;
uniform float u_dayfactor;
uniform float u_duskfactor;
uniform float u_nightfactor;

// 简单 2D hash 噪声（避免依赖 noise.png 的采样方式差异，手机端更稳）
float hash(vec2 p){
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
}

float vnoise(vec2 p){
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x),
        mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x),
        u.y);
}

void main(){
    // 原版 water 的波纹基底：滚动噪声条纹
    float wave1 = vnoise(v_texCoords * 18.0 + vec2(u_time * 0.08, u_time * 0.05));
    float wave2 = vnoise(v_texCoords * 32.0 - vec2(u_time * 0.06, u_time * 0.09));
    float wave = (wave1 + wave2) * 0.5;

    // 噪声梯度 → 扰动法线（反射的"水面起伏"）
    float e = 0.02;
    float nx = vnoise(v_texCoords * 24.0 + vec2(e, 0.0) + vec2(u_time * 0.05, 0.0))
             - vnoise(v_texCoords * 24.0 - vec2(e, 0.0) + vec2(u_time * 0.05, 0.0));
    float ny = vnoise(v_texCoords * 24.0 + vec2(0.0, e) + vec2(0.0, u_time * 0.07))
             - vnoise(v_texCoords * 24.0 - vec2(0.0, e) + vec2(0.0, u_time * 0.07));
    vec3 N = normalize(vec3(nx * 2.0, ny * 2.0, 1.0));

    // 固定视角（俯视）的半程向量，反射天空色
    vec3 V = vec3(0.0, 0.0, 1.0);
    vec3 H = normalize(V + vec3(0.35, 0.5, 0.8));
    float spec = pow(max(dot(N, H), 0.0), 48.0);

    // 反射色随昼夜变化：白天亮蓝 / 黄昏橙红 / 夜晚深蓝
    vec3 daySky   = vec3(0.55, 0.72, 0.95);
    vec3 duskSky  = vec3(0.85, 0.45, 0.30);
    vec3 nightSky = vec3(0.12, 0.16, 0.30);
    vec3 sky = daySky * u_dayfactor + duskSky * u_duskfactor + nightSky * u_nightfactor;

    // 菲涅尔：法线扰动越大反射越强
    float fres = pow(1.0 - abs(N.z), 2.0);
    vec3 reflectCol = sky * (0.6 + 0.4 * wave) + vec3(spec) * 1.2;

    vec4 base = texture2D(u_texture, v_texCoords);
    // sparkle：高频噪声阈值出星点闪光
    float sparkle = step(0.985, hash(floor(v_texCoords * 220.0) + floor(u_time * 3.0)));
    reflectCol += vec3(sparkle) * 0.35 * u_dayfactor;

    vec3 col = mix(base.rgb, reflectCol, clamp(u_reflection * (0.35 + fres * 0.45), 0.0, 0.85));
    gl_FragColor = vec4(col, base.a);
}
