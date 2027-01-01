uniform sampler2D u_tex; uniform sampler2D u_nrm; uniform float u_mode; uniform float u_cut; uniform vec3 u_toSun; uniform float u_emis; uniform float u_rock;
varying vec2 v_uv; varying vec2 v_uv2; varying vec3 v_n; varying float v_ao; varying vec4 v_col; varying vec4 v_mix; varying float v_veil; varying vec4 v_m; varying float v_zs; varying float v_top;
uniform vec4 u_clip; uniform float u_coat; uniform vec3 u_team; uniform float u_asm; //부품을 조립한 모델: 1 가까운 메시, 3 먼 거리 메시, 2와 4는 거기에 입히는 팀 색
ROCK
void main(){
    vec4 t = texture2D(u_tex, v_uv), q = texture2D(u_nrm, v_uv2);
    bool drape = u_mode > 0.5 && u_mode < 1.5; float tube = !drape && u_asm > 0.5 ? smoothstep(0.955, 0.985, t.a) : 0.0, neon = tube * v_mix.r * step(v_mix.a, 0.004); vec3 lamp = t.rgb; //금속 정도가 1인 재료는 네온관이다. 켜진 정도는 혼합색 자리로 온다
    if(u_cut > 0.0 && q.a < 0.06) discard;
    bool team = u_asm > 1.5 && u_asm < 2.5 || u_asm > 3.5;
    if(drape && !team && (v_uv.x < u_clip.x || v_uv.y < u_clip.y || v_uv.x > u_clip.z || v_uv.y > u_clip.w)) discard;
    if(team){ if(q.x < 0.6) discard; t = vec4(u_team * 0.9, 1.0); } //팀 색은 팀 색 부품에만, 옆면까지 고르게
    float a = drape ? t.a * v_col.a : v_col.a; if(drape && !team && u_asm > 0.5 && u_coat < 0.5) a *= u_asm < 2.5 ? smoothstep(0.25, 0.75, q.y) : smoothstep(0.15, 0.40, normalize(v_n).z); if(drape && a < 0.01) discard; //덧그림은 바로 위에서 비추는 것이라 옆벽과 처마 밑에는 닿지 않는다. u_coat: 모델을 통째로 덮는 색
    if(u_ghost > 0.0 && sifted(u_ghost)) discard;
    if(v_veil > 2.5 && u_see.w > 0.01){ a = opened(); if(u_sift > 0.5 && a < 0.999 && sifted(a)) discard; }
    vec3 rgb = mix(t.rgb, v_mix.rgb, v_mix.a) * v_col.rgb * (1.0 - 0.66 * tube * (1.0 - neon));
    vec3 n = v_n; float ao = u_asm > 0.5 && u_asm < 2.5 ? q.a : v_ao; if(u_asm > 0.5){ rgb *= 0.82 + 0.18 * min(ao * 1.6, 1.0); t.a *= clamp((ao - 0.05) / 0.35, 0.15, 1.0); }
    if(v_top > 0.5){
        vec2 p = q.xy * 2.0 - 1.0; float z = sqrt(max(1.0 - dot(p, p), 0.02));
        n = vec3(dot(v_m.xy, p), dot(v_m.zw, p), z / max(v_zs, 0.05)); ao = q.a;
    }
    n = normalize(n);
    if(u_rock > -0.5 && buried()){ gl_FragColor = vec4(finish(vec3(0.0), v_veil), a); return; }
    if(u_rock > -0.5){ //바위 재질: 그려진 모양 위에 거친 면을 얹는다
        float fw = max(length(dFdx(v_world)), length(dFdy(v_world))), side = smoothstep(0.75, 0.35, n.z), e = max(0.10, fw * 0.7), h; vec4 cr = craggy(v_world, u_rock, side, fw, e); h = cr.x; vec3 g = cr.yzw - n * dot(cr.yzw, n);
        n = normalize(n - g * 0.60 * (1.0 - smoothstep(0.5, 2.0, fw))); rgb *= 0.88 + 0.24 * rockNoise(v_world * 0.5) + (h - 0.4) * 0.16; ao *= clamp(0.72 + h * 0.5, 0.5, 1.0);
    }
    float rough = drape && u_asm < 0.5 ? 0.42 : q.z, metal = drape ? team ? 0.2 : 0.0 : t.a * (1.0 - tube);
    float d = dot(n, u_toSun), s = d > -0.02 ? lit(0.0011) * smoothstep(-0.02, 0.16, d) : 0.0;
    vec3 c = surface(rgb, n, normalize(u_eye - v_world), u_toSun, rough, metal, ao, s, v_world);
    c = mix(c, rgb * 1.12, u_emis); if(neon > 0.0){ float f = clamp(dot(n, normalize(u_eye - v_world)), 0.0, 1.0), f2 = f * f; c = mix(c, mix(mix(lamp * lamp * 0.95, lamp * 1.06, smoothstep(0.05, 0.75, f)), vec3(1.0), 0.18 * f2 * f2), neon * 0.86); } //네온관: 정면은 밝고 가장자리로 갈수록 짙다
    gl_FragColor = vec4(finish(c, v_veil), a);
}
