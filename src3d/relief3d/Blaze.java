package relief3d;

import arc.graphics.*;
import arc.graphics.g2d.*;
import mindustry.gen.*;

/** 불타는 타일. 게임은 원 25개가 움직이는 40장짜리 그림(fire0~39)을 돌려 가며 그린다. 그 그림에서 원마다 처음 나이, 자리, 움직임을 읽어 내(점 단위로 98% 이상 겹친다) 원 하나를 불꽃 하나로 세운다. */
public class Blaze{
    static final int frames = 40; static final float size = 2.05f; //size: 가장 클 때의 반지름
    /** 0번 그림에서의 나이(0~1), 태어난 자리 x y, 한평생 움직이는 거리 x y. 나이는 한 장마다 1/40씩 늘고, 크기는 중간 나이에서 가장 크다 */
    static final float[] at = {
        .163f, 2.46f, -1.01f, 7.05f, 3.38f, .232f, 4.22f, -1.08f, 5.48f, 2.41f, .336f, .73f, 3.31f, -5.11f, -.46f, .355f, 1.92f, -.29f, -2.67f, 3.96f, .381f, -.03f, .33f, .67f, 4.37f,
        .516f, -2.19f, 1.75f, 4.25f, 1.83f, .518f, 4.31f, -3.34f, -7.29f, 2.99f, .540f, 3.92f, 3.05f, -4.73f, 2.95f, .550f, 3.48f, -2.92f, 1.91f, -5.05f, .622f, 2.07f, -1.41f, 0f, 5.72f,
        .623f, 4.04f, 3f, -1.64f, -5.28f, .695f, -.34f, -2.95f, 7.13f, -.29f, .696f, .94f, 2.16f, -5.14f, .18f, .750f, -1.95f, -.23f, -5.93f, 5.30f, .806f, -4f, -1.18f, -1.27f, -5.56f,
        .807f, -3.89f, .02f, -4.67f, -.13f, .839f, -2.64f, -.91f, 5.72f, 4.33f, .863f, .21f, -1.63f, -3.42f, -5.02f, .887f, 2.67f, .64f, -5.12f, -.62f, .897f, 3.13f, 2.57f, -1.27f, -7.89f,
        .905f, -4.48f, -3.01f, -1.70f, -4.09f, .907f, -4.08f, -1.17f, -4.97f, 1.27f, .939f, 3.89f, -1.80f, 5.77f, -4.21f, .949f, .73f, 4.22f, 5.48f, -5.02f, .950f, -2.98f, 3.85f, -1.11f, -6.21f};

    /** 그림 번호를 읽는다. 불 그림이 아니거나 다른 그림으로 바꿔 넣은 것이면 -1 */
    static int frame(Reliefs.Entry e){
        if(e == null || e.name.length() < 5 || e.name.length() > 6 || !e.name.startsWith("fire")) return -1; int n = 0; for(int i = 4; i < e.name.length(); i++){ int k = e.name.charAt(i) - '0'; if(k < 0 || k > 9) return -1; n = n * 10 + k; }
        return n < frames && n < Fire.regions.length && Fire.regions[n] instanceof TextureAtlas.AtlasRegion r && r.originalWidth == 100 && r.originalHeight == 100 ? n : -1; //가장자리 여백은 가운데를 지키며 잘려 있다
    }
    static final Color tint = new Color();
    /** 원 25개를 불꽃으로 옮긴다. f: 그림 번호(소수까지), k: 그려진 크기 / 원래 크기 */
    static void add(Puffs p, Cmd c, float f, float z, float al, float id){
        float k = c.w / (Math.abs(c.u2 - c.u) * c.tex.width * 0.25f);
        for(int i = 0; i < at.length; i += 5){
            float age = (at[i] + f / frames) % 1f, r = size * (1f - Math.abs(age - 0.5f) * 2f) * k; if(r < 0.12f) continue;
            p.flame(c.x + (at[i + 1] + at[i + 3] * age) * k, c.y + (at[i + 2] + at[i + 4] * age) * k, z + PuffKind.lick(age), 0f, 0f, 1f, r * 1.2f, r * 3.3f, tint.set(mindustry.graphics.Pal.lightFlame).lerp(mindustry.graphics.Pal.darkFlame, age).a(al).toFloatBits(), id, 1.7f, arc.util.Time.time, 1f);
        }
    }
}
