attribute vec4 a_position; uniform mat4 u_proj; uniform mat4 u_sun; uniform vec4 u_rect; uniform float u_low; //u_low: 다른 판과 겹치는 가장자리에서 밑에 깔리게 낮추는 만큼
uniform sampler2D u_relief; uniform sampler2D u_mat; uniform vec2 u_tile; uniform float u_span; uniform sampler2D u_tone; uniform vec2 u_world; uniform float u_pools; uniform float u_rim; uniform vec4 u_lift; //u_lift: 촘촘한 판의 가운데, 반폭, 세기. 세기가 0이면 평평하다
varying vec4 v_sun; varying vec3 v_world;
void main(){
    vec4 w = vec4(u_rect.xy + a_position.xy * u_rect.zw, -u_low, 1.0);
    if(u_lift.w > 0.0){
        vec2 d = abs(w.xy - u_lift.xy) / u_lift.z, uv = w.xy * u_span; float k = u_lift.w * (1.0 - smoothstep(0.65, 0.96, max(d.x, d.y))), near = 9.0; if(u_rim > 0.5){ vec2 t = floor((w.xy + 4.0) / 8.0);
        for(int i = 0; i < 9; i++){ vec2 c = t + vec2(float(i % 3 - 1), float(i / 3 - 1)); if(texture2D(u_mat, (c + 0.5) * u_tile).r < 0.001 || u_pools > 0.5 && texture2D(u_tone, (c * 8.0 + 4.0) * u_world).a > 0.0) near = min(near, length(max(abs(w.xy - c * 8.0) - 4.0, 0.0))); } } //물가와 맵 끝에서는 원래 높이로 돌아온다
        w.z = min((textureLod(u_relief, uv, max(log2(0.4 * float(textureSize(u_relief, 0).x) * u_span), 0.0)).r - 0.5) * 1.6 - 0.36, 0.0) * k * smoothstep(0.0, 3.5, near); //꼭대기가 0. 건물과 그을음은 그 위에 놓인다
    }
    v_world = w.xyz; v_sun = u_sun * w; gl_Position = u_proj * w;
}
