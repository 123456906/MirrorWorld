package MirrorWorld;

import arc.Core;
import arc.Events;
import arc.graphics.Color;
import arc.graphics.Pixmap;
import arc.graphics.Texture;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.math.geom.Rect;
import arc.math.geom.Vec3;
import arc.util.Log;
import arc.util.Tmp;
import mindustry.Vars;
import mindustry.game.EventType.Trigger;
import mindustry.game.EventType.WorldLoadEvent;
import mindustry.gen.Groups;
import mindustry.gen.Unit;
import mindustry.graphics.Layer;
import mindustry.graphics.Pal;
import mindustry.type.Planet;
import mindustry.type.Sector;
import mindustry.type.UnitType;

/**
 * 游戏内轻量光影系统：
 *   - 根据当前扇区太阳高度（与 Sector.getLight 相同的几何）驱动环境色与明暗：
 *       正午暖白微亮 → 黄昏/黎明橙红 → 夜晚深蓝，直接写入 state.rules.ambientLight，
 *       复用原版 LightRenderer（四分之一分辨率 + 全屏 mix），几乎不增加额外开销；
 *   - 关闭原版固定方向/固定亮度的单位软阴影与剪影阴影，在 Layer.groundUnit - 1
 *       自绘一套随太阳高度与方位变化的单位影子：正午短而近、黄昏拉长并偏暖、
 *       夜晚极淡偏蓝；只画镜头内单位、每单位一个贴图矩形，批处理绘制。
 */
public class MrWorldLight{
    // 环境色（叠加在画面上的色调）
    private static final Color dayAmbient = new Color(1.00f, 0.95f, 0.84f, 1f);
    private static final Color duskAmbient = new Color(1.00f, 0.50f, 0.25f, 1f);
    private static final Color nightAmbient = new Color(0.075f, 0.095f, 0.19f, 1f);

    // 影子颜色
    private static final Color dayShadow = new Color(0.02f, 0.02f, 0.03f, 1f);
    private static final Color duskShadow = new Color(0.10f, 0.05f, 0.04f, 1f);
    private static final Color nightShadow = new Color(0.03f, 0.04f, 0.09f, 1f);

    private static final Color origShadow = new Color(Pal.shadow);
    private static final Color tmpColor = new Color();
    private static final Rect bounds = new Rect();

    private static TextureRegion shadowRegion;
    private static Texture emptyTexture;
    private static boolean initialized;

    // 每帧状态：Trigger.preDraw 计算，Trigger.draw 绘制影子
    private static boolean active;
    private static float shadowDirX, shadowDirY;
    private static float shadowLen;
    private static float direct;
    private static float dayFactor, duskFactor, nightFactor;

    /** 液体反射着色器用的昼夜因子（0~1）。 */
    public static float dayFactorPublic(){ return dayFactor; }
    public static float duskFactorPublic(){ return duskFactor; }
    public static float nightFactorPublic(){ return nightFactor; }
    private static float shadowAlpha;
    private static float shadowRed, shadowGreen, shadowBlue;

    private static final Runnable updateTask = MrWorldLight::update;
    private static final Runnable registerTask = MrWorldLight::registerDraw;
    private static final Runnable shadowTask = MrWorldLight::drawShadows;

    public static void init(){
        if(initialized) return;
        initialized = true;
        try{
            Pixmap pix = new Pixmap(1, 1);
            pix.set(0, 0, Color.clear);
            emptyTexture = new Texture(pix);
            pix.dispose();
            TextureRegion clear = new TextureRegion(emptyTexture);
            shadowRegion = Core.atlas.find("circle-shadow");
            if(shadowRegion == null || !shadowRegion.found()){
                shadowRegion = Core.atlas.find("particle");
            }
            for(UnitType type : Vars.content.units()){
                if(type == null) continue;
                // 关闭原版固定方向/固定亮度的阴影，由本系统统一接管
                type.drawSoftShadow = false;
                type.shadowRegion = clear;
            }
        }catch(Throwable t){
            Log.err("[MirrorWorld] world lighting init failed: " + t);
        }
        Events.run(Trigger.preDraw, updateTask);
        Events.run(Trigger.draw, registerTask);
        Events.on(WorldLoadEvent.class, e -> deactivate());
        Log.info("[MirrorWorld] world lighting system initialized");
    }

    /** 平滑阶跃：x 从 e0 到 e1 映射到 0..1（要求 e0 < e1）。 */
    private static float smooth(float e0, float e1, float x){
        float t = Mathf.clamp((x - e0) / (e1 - e0), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static void update(){
        try{
            // 注意：暂停时 isPlaying() 为 false（暂停菜单/空格暂停），但世界仍在渲染，
            // 这里用 isGame() 判断，保证暂停时环境色与单位影子不会消失
            if(Vars.state == null || !Vars.state.isGame() || Vars.state.isEditor() || Vars.headless || Vars.player == null){
                deactivate();
                return;
            }
            Sector sector = Vars.state.getSector();
            Planet planet = sector == null ? null : sector.planet;
            if(planet == null || !planet.updateLighting || planet.solarSystem == null || sector.tile == null){
                deactivate();
                return;
            }

            // 与 Sector.getLight() 相同的几何：扇区法线（世界系）与太阳方向
            Vec3 n = Tmp.v31.set(sector.tile.v).rotate(Vec3.Y, -planet.getRotation()).nor();
            Vec3 l = Tmp.v32.set(planet.solarSystem.position).sub(planet.position).nor();
            float h = Mathf.clamp(n.dot(l), -1f, 1f);

            // 太阳在扇区切平面上的方向 → 屏幕空间阴影方向
            float tx = l.x - n.x * h, ty = l.y - n.y * h, tz = l.z - n.z * h;
            // east = Y × n（n 接近极点时退化，退回 X 轴）
            float ex = n.z, ez = -n.x;
            float elen = (float)Math.sqrt(ex * ex + ez * ez);
            if(elen > 0.0001f){
                ex /= elen;
                ez /= elen;
            }else{
                ex = 1f;
                ez = 0f;
            }
            // north = n × east
            float nx = n.y * ez;
            float ny = n.z * ex - n.x * ez;
            float nz = -n.y * ex;
            float nlen = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
            if(nlen > 0.0001f){
                nx /= nlen;
                ny /= nlen;
                nz /= nlen;
            }else{
                nx = 0f;
                ny = 1f;
                nz = 0f;
            }
            float sx = tx * ex + tz * ez;
            float sy = tx * nx + ty * ny + tz * nz;
            float tlen = (float)Math.sqrt(sx * sx + sy * sy);

            // 把太阳方位映射到屏幕，并整体转 24° 让影子斜向扫过画面
            float ux = sx * 0.9135f - sy * 0.4067f;
            float uy = sx * 0.4067f + sy * 0.9135f;
            if(tlen > 0.0005f){
                shadowDirX = -ux / tlen;
                shadowDirY = -uy / tlen;
            }else{
                shadowDirX = 0f;
                shadowDirY = 0f;
            }

            dayFactor = smooth(0f, 0.45f, h);
            duskFactor = 1f - smooth(0f, 0.32f, Math.abs(h));
            nightFactor = 1f - smooth(-0.38f, 0.02f, h);
            direct = smooth(-0.02f, 0.25f, h);
            shadowLen = Math.min(tlen / Math.max(h, 0.25f), 1.9f);

            // 影子颜色 / 透明度：正午浓而短，黄昏拉长偏暖，夜晚极淡偏蓝
            tmpColor.set(dayShadow).lerp(duskShadow, duskFactor).lerp(nightShadow, nightFactor);
            shadowRed = tmpColor.r;
            shadowGreen = tmpColor.g;
            shadowBlue = tmpColor.b;
            float baseAlpha = Mathf.lerp(0.42f, 0.32f, duskFactor);
            baseAlpha = Mathf.lerp(baseAlpha, 0.16f, nightFactor);
            shadowAlpha = baseAlpha;

            // 环境色写入原版光照（LightRenderer 读取 state.rules.ambientLight）
            tmpColor.set(dayAmbient).lerp(duskAmbient, duskFactor).lerp(nightAmbient, nightFactor);
            float ambA;
            if(h >= 0f){
                ambA = Mathf.lerp(0.34f, 0.085f, smooth(0f, 0.55f, h));
            }else{
                ambA = Mathf.lerp(0.34f, 0.80f, smooth(0f, 0.45f, -h));
            }
            Vars.state.rules.ambientLight.set(tmpColor.r, tmpColor.g, tmpColor.b, ambA);
            Vars.state.rules.lighting = true;

            // 让其它使用 Pal.shadow 的阴影（树、道具等）也随时间变化
            Pal.shadow.set(shadowRed, shadowGreen, shadowBlue, Mathf.clamp(baseAlpha * 0.9f, 0f, 0.3f));
            active = true;
        }catch(Throwable t){
            deactivate();
        }
    }

    private static void deactivate(){
        if(active){
            Pal.shadow.set(origShadow);
            active = false;
        }
    }

    private static void registerDraw(){
        if(active){
            Draw.draw(Layer.groundUnit - 1f, shadowTask);
        }
    }

    private static void drawShadows(){
        if(!active || shadowRegion == null || !shadowRegion.found()) return;
        Core.camera.bounds(bounds);
        bounds.grow(64f);

        float dirX = shadowDirX, dirY = shadowDirY;
        float len = shadowLen * direct;
        float rot = (dirX == 0f && dirY == 0f) ? 0f : Mathf.atan2(dirY, dirX) * Mathf.radiansToDegrees;
        float baseAlpha = shadowAlpha;
        float sr = shadowRed, sg = shadowGreen, sb = shadowBlue;
        var team = Vars.player == null ? null : Vars.player.team();

        for(Unit unit : Groups.unit){
            if(unit == null || !unit.isAdded() || unit.dead()) continue;
            if(!bounds.contains(unit.x, unit.y)) continue;
            if(team != null && unit.inFogTo(team)) continue;
            if(!Vars.world.floorWorld(unit.x, unit.y).canShadow) continue;

            float elev = Mathf.clamp(unit.elevation, 0f, 1f);
            float hit = Math.max(unit.hitSize, 2.5f);
            float alpha = baseAlpha * (1f - 0.25f * elev);
            if(unit.drownTime > 0.01f){
                alpha *= Mathf.clamp(1f - unit.drownTime, 0f, 1f);
            }
            if(alpha <= 0.004f) continue;

            float size = hit * 2.15f * (1f + 0.35f * elev);
            float stretch = len * (1f + 0.35f * elev);
            float w = size * (1f + 0.45f * stretch);
            float h = size * (1f - 0.08f * Math.min(stretch, 2.4f));
            float offset = hit * len * (0.85f + 1.05f * elev);

            Draw.color(sr, sg, sb, alpha);
            Draw.rect(shadowRegion, unit.x + dirX * offset, unit.y + dirY * offset, w, h, rot);
        }
        Draw.color();
    }
}
