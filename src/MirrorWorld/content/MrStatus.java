package MirrorWorld.content;

import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.math.Mathf;
import mindustry.entities.Effect;
import mindustry.graphics.Layer;
import mindustry.type.StatusEffect;

import static arc.math.Angles.randLenVectors;

/**
 * 黑客帝国系武器附加状态效果。
 *
 * 消逝（dissipate）：被数字弹药击中后，单位开始"像素化消散"——
 * 缓慢掉血、减速，表面不断剥离绿色像素方块下坠。
 */
public class MrStatus {

    public static StatusEffect dissipate;

    /** 像素消散：随机小方块从单位表面剥离并下坠淡出 */
    public static final Effect dissolvePix = new Effect(50f, e -> {
        float fall = e.fin() * 12f;
        randLenVectors(e.id, 8, 13f, (x, y) -> {
            Draw.color(e.color, 0.8f * Mathf.clamp(e.fin() * 3f) * Mathf.clamp((1f - e.fin()) * 2.5f));
            Fill.rect(e.x + x, e.y + y - fall, 2.4f, 2.4f);
        });
        Draw.reset();
    }).layer(Layer.effect);

    public static void load(){
        dissipate = new StatusEffect("dissipate"){{
            color = Color.valueOf("d6ffe2");
            damage = 0.9f;
            speedMultiplier = 0.8f;
            effectChance = 0.03f;
            effect = dissolvePix;
            show = true;
        }};
    }
}
