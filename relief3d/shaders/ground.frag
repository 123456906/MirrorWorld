uniform sampler2D u_tex; uniform vec4 u_hole; uniform vec4 u_land; uniform sampler2D u_tone; uniform vec2 u_world; uniform float u_pools; uniform vec3 u_toSun; uniform float u_time; //u_hole: 다른 판이 그리는 네모, u_land: 맵의 네모
FLOW
GROUND
bool pool(vec2 p){ return texture2D(u_tone, (floor(p / 8.0) * 8.0 + 4.0) * u_world).a > 0.0; }
void main(){
    if(u_pools > 0.5){ //유체와 물가는 따로 입체로 그린다. 경계에서 한 점쯤 겹쳐 그려야 이음매가 비지 않는다
        vec2 w = max(abs(dFdx(v_world.xy)), abs(dFdy(v_world.xy))) * 0.8, p = v_world.xy + 4.0;
        if(pool(p + w) && pool(p - w) && pool(p + vec2(w.x, -w.y)) && pool(p + vec2(-w.x, w.y))) discard;
    }
    vec2 q = v_world.xy; if(q.x > u_hole.x && q.y > u_hole.y && q.x < u_hole.z && q.y < u_hole.w) discard;
    vec2 out_ = max(u_land.xy - q, q - u_land.zw); if(max(out_.x, out_.y) > 0.0){ gl_FragColor = vec4(finish(u_fog.rgb * smoothstep(0.0, 900.0, max(out_.x, out_.y)), 0.0), 1.0); return; } //맵 밖
    if(buried()){ gl_FragColor = vec4(finish(vec3(0.0), 1.0), 1.0); return; }
    gl_FragColor = vec4(finish(terrain(u_tex, v_world, vec2(0.0), u_toSun, lit(0.0013), 0.0), 1.0), 1.0);
}
