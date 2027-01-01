precision mediump float;

varying vec3 v_normal;
varying vec4 v_color;
varying float v_depth;

uniform vec3 u_lightdir;
uniform vec3 u_viewdir;
uniform vec3 u_skycolor;
uniform float u_specular;
uniform float u_shininess;
uniform float u_fresnel;
uniform float u_ao;

// Blinn-Phong：环境光 + 漫反射 + 镜面反射 + 菲涅尔边缘反射 + 底部AO
void main(){
    vec3 N = normalize(v_normal);
    vec3 L = normalize(u_lightdir);
    vec3 V = normalize(u_viewdir);

    float diff = max(dot(N, L), 0.0);
    float amb = 0.42;

    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), u_shininess) * u_specular;

    float fres = pow(1.0 - max(dot(N, V), 0.0), 3.0) * u_fresnel;

    // AO：z 越低（越接近地面）越暗；v_depth 范围 0~25
    float ao = mix(1.0, clamp(1.0 - v_depth * 0.012, 0.0, 1.0), u_ao);

    vec3 col = v_color.rgb * (amb + diff * 0.85) + u_skycolor * (spec + fres);
    col *= ao;
    gl_FragColor = vec4(col, v_color.a);
}
