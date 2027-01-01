//이어진 절벽
uniform vec3 u_toSun; varying vec3 v_n; varying vec4 v_col; varying vec3 v_info; //v_info: 종류(6부터는 벽 속 광석), 옆면인지(광석은 접어 담은 결정축), 광석이 벽에서 나온 정도
ROCK
//벽 속 광석의 금속 광택. 반사율은 OpenPBR의 F82 틴트, 결을 따라 늘어나는 하이라이트는 Filament의 비등방 GGX를 따른다
vec3 metalF(float mu, vec3 f0, vec3 tint){ float m = 1.0 - mu, m2 = m * m, m5 = m2 * m2 * m; return max(f0 + (1.0 - f0) * m5 - mu * m5 * m * 17.65138 * (f0 + (1.0 - f0) * 0.462664) * (1.0 - tint), 0.0); }
//결정에 비치는 것. 바닥 그림에는 벽의 납작한 원본 광석이 함께 그려져 있어, 아래쪽은 밝기만 쓴다
vec3 around(vec3 r, float rough, vec3 p){ float low = smoothstep(0.12, -0.12, r.z); vec3 c = envmap(r, mix(rough, max(rough, 0.6), low), p); return mix(c, dot(c, vec3(0.30, 0.59, 0.11)) * vec3(1.04, 0.99, 0.93), low); }
//벽 속 광석의 재질. kind: 0 그 밖의 금속 광석, 1 녹주석(유리), 2 볼프라마이트(준금속), 3 토라이트(수지), 4 흑연(금속). axis: 결정축. 축은 부호가 없다
vec3 ore(vec3 srgb, vec3 n, vec3 v, vec3 l, float kind, vec3 axis, float out_, float shadow, vec3 p, float fw){
    bool glass = kind > 0.5 && kind < 1.5, blade = kind > 1.5 && kind < 2.5, resin = kind > 2.5 && kind < 3.5, flake = kind > 3.5, bare = kind < 0.5;
    vec3 b1 = normalize(cross(axis, abs(axis.z) < 0.8 ? vec3(0.0, 0.0, 1.0) : vec3(1.0, 0.0, 0.0))), b2 = cross(axis, b1); float fine = 1.0 - smoothstep(0.05, 0.16, fw), end = smoothstep(0.80, 0.95, abs(dot(n, axis))), grain = fw < 0.14 ? rockNoise(p * 11.0) : 0.5;
    vec4 lump = noised3(p * 2.9 + 4.0); float bump = resin ? 0.30 : glass ? 0.030 : blade ? 0.05 : flake ? 0.07 : 0.11; n = normalize(n - (lump.yzw - n * dot(lump.yzw, n)) * bump * (1.0 - smoothstep(0.12, 0.35, fw)));
    if(fine > 0.0 && !resin){ //결. 녹주석과 볼프라마이트는 축을 따라 달리는 줄, 흑연은 축에 가로로 쌓인 층
        vec3 g; if(flake || bare){ float q = dot(p, axis); vec4 a = noised3(vec3(q * 9.0, 3.7, 1.3)), b = noised3(vec3(q * 23.0, 8.1, 5.9)); g = axis * (a.y * 0.16 + b.y * 0.12) * (flake ? 1.5 : 0.7); }
        else{ vec2 q = vec2(dot(p, b1), dot(p, b2)); vec4 a = noised3(vec3(q * 6.0, 2.3)), b = noised3(vec3(q * 17.0, 7.7)); g = (b1 * (a.y * 0.16 + b.y * 0.12) + b2 * (a.z * 0.16 + b.z * 0.12)) * (blade ? 1.15 : 0.42) * (1.0 - end); }
        n = normalize(n - (g - n * dot(g, n)) * fine);
    }
    float crust = smoothstep(0.44, 0.66, rockNoise(p * 1.3 + 4.0) * 0.55 + lump.x * 0.25 + grain * 0.20 + (0.55 - out_) * 0.16) * (glass ? 0.35 : blade ? 0.45 : flake ? 0.40 : 1.0); //풍화된 겉. 벽에 가까울수록 많다
    vec3 base = pow(max(srgb, 0.0), vec3(2.2)); float gray = dot(base, vec3(0.30, 0.59, 0.11)), rough, metal; vec3 f0, dif;
    if(glass){ rough = 0.09; metal = 0.0; f0 = vec3(0.053); dif = base * 0.20; } //굴절률 1.57~1.60
    else if(resin){ rough = 0.44; metal = 0.0; f0 = vec3(0.085); dif = base * mix(vec3(0.42, 0.36, 0.33), vec3(0.92), smoothstep(0.22, 0.60, rockNoise(p * 2.1 + 3.0) * 0.6 + grain * 0.4)); } //굴절률 1.78~1.84
    else if(blade){ rough = 0.22; metal = 1.0; f0 = vec3(0.178, 0.172, 0.168); dif = base * 0.60; } //잰 반사율 16~19%
    else if(flake){ rough = mix(0.40, 0.27, end); metal = 1.0; f0 = mix(vec3(gray), base, 0.7) * 0.95 + 0.03; dif = base * 0.16; }
    else{ rough = 0.34; metal = 1.0; f0 = min(base * 1.30 + 0.02, vec3(0.96)); dif = base * 0.30; }
    dif = mix(dif, base * mix(0.24, 0.50, grain), crust); f0 = mix(f0, vec3(0.045), crust * 0.8); rough = clamp(rough + crust * 0.36 + (grain - 0.5) * (glass ? 0.06 : 0.20), 0.12, 1.0);
    vec3 tint = mix(vec3(1.0), mix(base, vec3(1.0), 0.45), metal), t = bare || flake ? normalize(cross(axis, n) + vec3(1e-4, 0.0, 0.0)) : normalize(axis - n * dot(axis, n) + vec3(1e-4, 0.0, 0.0)), b = cross(n, t), h = normalize(l + v); //t: 결이 달리는 쪽
    float nl = max(dot(n, l), 0.0), nv = max(dot(n, v), 0.05), a = rough * rough, skew = resin ? 0.0 : (glass ? 0.25 : 0.55) * (flake ? 1.0 : 1.0 - end), at = a * (1.0 - skew), ab = a * (1.0 + skew);
    vec3 w = vec3(ab * dot(t, h), at * dot(b, h), at * ab * max(dot(n, h), 0.0)); float a2 = at * ab, w2 = a2 / max(dot(w, w), 1e-7), D = a2 * w2 * w2 / 3.14159;
    float V = 0.5 / max(nl * length(vec3(at * dot(t, v), ab * dot(b, v), nv)) + nv * length(vec3(at * dot(t, l), ab * dot(b, l), nl)), 1e-4), ao = mix(0.35, 1.0, smoothstep(-0.15, 0.45, out_));
    float wrap = resin ? max((dot(n, l) + 0.35) / 1.35, 0.0) : nl; vec3 sun = vec3(0.98, 0.93, 0.84), amb = mix(vec3(0.24, 0.23, 0.23), vec3(0.42, 0.44, 0.49), n.z * 0.5 + 0.5);
    vec3 c = dif * (sun * wrap * shadow + amb * ao) + min(metalF(max(dot(v, h), 0.0), f0, tint) * D * V, vec3(2.2)) * sun * nl * shadow;
    vec3 bent = normalize(mix(n, cross(cross(t, v), t), skew * 0.6)), F = metalF(nv, f0, tint); c += around(reflect(-v, bent), rough, p) * F * ao * mix(0.62, 1.0, shadow) * (metal > 0.5 ? 1.45 : glass ? 2.6 : 1.5);
    if(glass){ //속으로 들어간 빛: 굽은 쪽에서 비쳐 드는 하늘과 바닥, 뒤에서 드는 햇빛, 속에 갇힌 구름
        vec3 r = refract(-v, n, 0.633); float veil = smoothstep(0.30, 0.72, rockNoise((p + r * 0.55) * 1.9 + 13.0)); vec3 deep = pow(base, vec3(1.35)) * 1.7; float back = pow(max(dot(r, l), 0.0), 3.0);
        c += deep * (around(r, 0.75, p) * 0.75 + sun * (0.20 + back * 0.9 + 0.16 * wrap) * shadow) * mix(0.30, 1.35, veil) * (1.0 - F) * (1.0 - crust) * mix(0.55, 1.0, ao);
    }
    float near = 1.0 - smoothstep(0.02, 0.07, fw); if(near > 0.0 && (flake || bare || blade)){ vec3 k = floor(p * 13.0), m = normalize(n + (vec3(hash3(k), hash3(k + 17.0), hash3(k + 31.0)) - 0.5) * 0.9); c += f0 * pow(max(dot(m, h), 0.0), 260.0) * 2.2 * near * nl * shadow * (1.0 - crust); } //부서진 면의 반짝임
    return pow(c, vec3(1.0 / 2.2));
}
void main(){
    float keep = opened(); if(keep < 0.999 && u_sift > 0.5 && sifted(keep)) discard;
    if(buried()){ gl_FragColor = vec4(finish(vec3(0.0), 1.0), keep); return; }
    if(v_info.x > 5.5){ //벽 속 광석의 결정
        vec3 ax = vec3(0.337, 0.241, 0.910); if(v_info.x > 6.5){ float q = floor(v_info.y + 0.5), u = floor(q / 256.0); ax.xy = vec2(u, q - u * 256.0) / 255.0 * 2.0 - 1.0; ax.z = max(1.0 - abs(ax.x) - abs(ax.y), 0.0); ax = normalize(ax); }
        vec3 g = normalize(v_n); float nl = dot(g, u_toSun), s = nl > -0.02 ? lit(0.0012) * smoothstep(-0.02, 0.16, nl) : 0.0;
        gl_FragColor = vec4(finish(ore(v_col.rgb, g, normalize(u_eye - v_world), u_toSun, floor(v_info.x - 5.5), ax, v_info.z, s, v_world, max(length(dFdx(v_world)), length(dFdy(v_world)))), 1.0), keep); return;
    }
    vec3 p = v_world, n0 = normalize(v_n), v = normalize(u_eye - p); float kind = floor(v_info.x + 0.5), side = smoothstep(0.75, 0.35, n0.z), fw = max(length(dFdx(p)), length(dFdy(p)));
    float e = max(0.10, fw * 0.7), h; vec4 cr = craggy(p, kind, side, fw, e); h = cr.x; vec3 g = cr.yzw - n0 * dot(cr.yzw, n0); //면을 따라가는 기울기만 쓴다
    vec3 n = normalize(n0 - g * 1.25 * (1.0 - smoothstep(0.5, 2.0, fw)));
    float tone = rockNoise(p * 0.21 + 2.0), spot = rockNoise(p * 0.6 + 7.0); float blot = kind > 1.5 && kind < 2.5 ? 0.25 : kind > 4.5 || kind > 2.5 && kind < 3.5 ? 0.45 : 1.0; vec3 c = v_col.rgb * 0.84 * (0.88 + 0.22 * tone + blot * (0.13 * smoothstep(0.50, 0.70, spot) - 0.13 * smoothstep(0.42, 0.24, spot)) + (h - 0.45) * 0.24 * blot);
    if(side > 0.0) c *= mix(1.0, 0.80 + 0.34 * rockNoise(vec3(p.xy * 0.12, p.z * 1.7)), side); //지층
    float ao = clamp(0.42 + 0.60 * smoothstep(-0.2, 8.0, p.z) , 0.0, 1.0) * clamp(0.62 + h * 0.62, 0.4, 1.0); ao = mix(1.0, ao, max(side, 0.35));
    float rough = 0.86; if(kind > 1.5 && kind < 2.5){ c = mix(c, vec3(0.93, 0.96, 1.0), smoothstep(0.45, 0.8, n.z) * 0.6); rough = 0.7; } if(kind > 2.5 && kind < 3.5) rough = 0.16; if(kind > 4.5) rough = 0.5;
    float nl = dot(n, u_toSun), s = nl > -0.02 ? lit(0.0012) * smoothstep(-0.02, 0.16, nl) : 0.0; vec3 o = surface(c, n, v, u_toSun, rough, 0.0, ao, s, p);
    gl_FragColor = vec4(finish(o, 1.0), keep);
}
