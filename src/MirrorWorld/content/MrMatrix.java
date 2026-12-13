package MirrorWorld.content;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.Pixmap;
import arc.graphics.Texture;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.graphics.g2d.TextureRegion;
import arc.math.Angles;
import arc.math.Mathf;
import arc.util.Log;
import arc.util.Time;
import mindustry.Vars;
import mindustry.entities.Effect;
import mindustry.entities.bullet.BasicBulletType;
import mindustry.entities.bullet.BulletType;
import mindustry.gen.Bullet;
import mindustry.gen.Sounds;
import mindustry.graphics.Layer;
import mindustry.type.Category;
import mindustry.world.blocks.defense.turrets.PowerTurret;
import mindustry.world.meta.BuildVisibility;

import static arc.math.Angles.randLenVectors;
import static mindustry.type.ItemStack.with;

/**
 * 「矩阵·天谴」——黑客帝国风格炮台。
 *
 * 蓄力时：绿色的 0 和 1 从地面拔地而起，周围环境变黑，
 *          玩家镜头出现 RGB 色差偏移特效；
 * 蓄力完成：四管齐射由 0 和 1 组成的数字弹幕；
 * 命中后：  给目标附加新状态效果「消逝」（MrStatus.dissipate）。
 *
 * 所有贴图（数字 0/1、炮塔底座、旋转炮身）都在运行时由代码绘制生成
 * 并注入图集，无需任何 PNG 资源文件。
 */
public class MrMatrix {

    public static final Color neon = Color.valueOf("00ff9d");
    public static final Color neonDim = Color.valueOf("0a5c38");
    public static final Color panel = Color.valueOf("0c0f15");
    public static final Color panelEdge = Color.valueOf("233043");
    public static final Color panelInner = Color.valueOf("10151d");

    public static MatrixTurret matrixTurret;

    /** 运行时生成的贴图 */
    public static TextureRegion digit0, digit1, baseRegion, topRegion;
    static boolean gfxDone;

    /* ============================================================
     *  特效
     * ============================================================ */

    /** 蓄力循环：周围变黑 + 绿色 0/1 拔地而起 */
    public static final Effect digitRise = new Effect(50f, e -> {
        float a = 0.45f * Mathf.clamp(e.fin() * 4f) * Mathf.clamp((1f - e.fin()) * 3f);

        // 周围变黑：半透明 12 边形罩住周边环境（几何风，无圆角）
        Draw.color(0f, 0f, 0f, a);
        Fill.poly(e.x, e.y, 12, 95f, 0f);

        // 绿色 0 和 1 从地面升起
        randLenVectors(e.id, 7, 62f, (x, y) -> {
            float rise = (e.fin() - 0.5f) * 46f;
            TextureRegion reg = ((e.id + (int)(x * 13.7f + y * 7.3f)) & 1) == 0 ? digit0 : digit1;
            if(reg == null) return;
            float pa = 0.85f * Mathf.clamp(e.fin() * 3f) * Mathf.clamp((1f - e.fin()) * 2.5f);
            Draw.color(neon, pa);
            Draw.rect(reg, e.x + x, e.y + y + rise, 9f, 12f,
                    Mathf.randomSeed(e.id + (int)(x * 31.7f), -25f, 25f));
        });
        Draw.reset();
    }).layer(Layer.effect + 0.01f);

    /**
     * 摄像头色差·蓄力：红/青两层错位 12 边形罩住整个镜头（加色叠加，边缘错位出 RGB 分离感）。
     * 只在炮台一定范围内由炮塔触发；绘制内容跟随镜头（每帧读取 camera）。
     */
    public static final Effect lensCharge = new Effect(18f, e -> {
        float cw = Core.camera.width, ch = Core.camera.height;
        float cx = Core.camera.position.x, cy = Core.camera.position.y;
        float off = 4f + 7f * e.fout();
        float a = 0.15f * e.fout();
        Draw.blend(arc.graphics.Blending.additive);
        Draw.color(1f, 0.15f, 0.15f, a);
        Fill.poly(cx - off, cy, 12, Math.max(cw, ch) * 0.62f, 0f);
        Draw.color(0.15f, 0.35f, 1f, a);
        Fill.poly(cx + off, cy, 12, Math.max(cw, ch) * 0.62f, 0f);
        Draw.blend(arc.graphics.Blending.normal);
        Draw.reset();
    }).layer(Layer.end + 0.01f);

    /** 摄像头色差·开火脉冲：全屏红/青错位闪光，开火瞬间爆发后快速消退 */
    public static final Effect lensFlash = new Effect(12f, e -> {
        float cw = Core.camera.width, ch = Core.camera.height;
        float cx = Core.camera.position.x, cy = Core.camera.position.y;
        float off = 12f * e.fout();
        float a = 0.2f * e.fout();
        float r = Math.max(cw, ch) * 0.64f;
        Draw.blend(arc.graphics.Blending.additive);
        Draw.color(1f, 0.12f, 0.12f, a);
        Fill.poly(cx - off, cy + off * 0.3f, 12, r, 0f);
        Draw.color(0.12f, 0.3f, 1f, a);
        Fill.poly(cx + off, cy - off * 0.3f, 12, r, 0f);
        Draw.color(0.1f, 1f, 0.4f, a * 0.4f);
        Fill.poly(cx, cy, 12, r, 0f);
        Draw.blend(arc.graphics.Blending.normal);
        Draw.reset();
    }).layer(Layer.end + 0.02f);

    /** 齐射：炮口绿色数字环闪 */
    public static final Effect digitVolley = new Effect(22f, e -> {
        Draw.color(neon, 0.8f * e.fout());
        Lines.stroke(2.4f * e.fout() + 0.4f);
        Lines.poly(e.x, e.y, 6, 26f * e.fout(), e.rotation);
        Draw.reset();
    }).layer(Layer.bullet);

    /** 命中：数字四散 */
    public static final Effect digitBurst = new Effect(30f, e -> {
        randLenVectors(e.id, 6, 26f * e.fin(), (x, y) -> {
            TextureRegion reg = ((e.id + (int)(x * 11.3f)) & 1) == 0 ? digit0 : digit1;
            if(reg == null) return;
            Draw.color(neon, 0.9f * e.fout());
            Draw.rect(reg, e.x + x, e.y + y, 7f, 9f, e.fin() * 180f);
        });
        Draw.reset();
    }).layer(Layer.bullet);

    /* ============================================================
     *  数字弹：0 和 1 组成的弹幕 + 残影拖尾
     * ============================================================ */

    public static class DigitBullet extends BulletType {
        {
            damage = 46f;
            speed = 7.5f;
            lifetime = 44f;
            hitSize = 8f;
            status = MrStatus.dissipate;
            statusDuration = 240f;
            hitEffect = digitBurst;
            despawnEffect = digitBurst;
        }

        @Override
        public void draw(Bullet b){
            if(digit0 == null || digit1 == null) return;
            TextureRegion reg = (b.id & 1) == 0 ? digit0 : digit1;
            float rot = b.rotation() + 90f + Mathf.sin(b.time * 9f) * 14f;

            // 尾迹残影：身后两枚逐渐变淡变小的数字
            for(int i = 2; i >= 1; i--){
                Draw.color(neon, 0.3f / i);
                Draw.rect(reg, b.x - b.vel.x * i * 3.2f, b.y - b.vel.y * i * 3.2f,
                        14f - i * 3f, 19f - i * 4f, rot);
            }
            // 本体
            Draw.color(neon);
            Draw.rect(reg, b.x, b.y, 14f, 19f, rot);
            Draw.color(Color.white, 0.35f);
            Draw.rect(reg, b.x, b.y, 7f, 9.5f, rot);
            Draw.reset();
        }
    }

    /* ============================================================
     *  炮塔本体
     * ============================================================ */

    public static class MatrixTurret extends PowerTurret {

        public float chargeTime = 95f;
        public float barrelY = 10.5f;
        public float[] barrelOffsets = {-6.6f, -2.2f, 2.2f, 6.6f};
        /** 摄像头色差特效的生效半径：玩家镜头在此范围内才能看到 RGB 偏移 */
        public float lensRange = 440f;

        public MatrixTurret(String name){
            super(name);
            size = 3;
            health = 620;
            range = 250f;
            reload = 100f;
            rotateSpeed = 2.6f;
            shootCone = 40f;
            targetAir = true;
            targetGround = true;
            inaccuracy = 1.5f;
            shake = 3f;
            shootSound = Sounds.beamPlasma;
            shootType = buildChain();
            consumePower(150f / 60f);
            requirements(Category.turret, BuildVisibility.shown,
                    with(MrItems.prismLens, 260, MrItems.echoChip, 180, MrItems.facetPlate, 120));
            buildType = () -> new Build();
            limitRange(6f);
        }

        /**
         * 照分享数据（tape.json）抄的子弹链：
         * 主数字弹(damage100/speed7) -> 1 发银弹(5,50) -> 1 发银弹(3,40) -> 5 发微弹(1,30)，
         * 全链微量追踪 + 白/银配色 + 逐级分裂。
         */
        static DigitBullet buildChain(){
            BasicBulletType f3 = new BasicBulletType(1f, 30f){{
                lifetime = 30f;
                width = 5f;
                height = 10f;
                hitSize = 4f;
                homingPower = 0.5f;
                frontColor = Color.valueOf("ffffff");
                backColor = Color.valueOf("c0c0c0");
                trailColor = Color.valueOf("d0d0d0");
                trailWidth = 1f;
                trailLength = 5;
                lightOpacity = 0.7f;
                hitEffect = digitBurst;
                despawnEffect = digitBurst;
            }};
            BasicBulletType f2 = new BasicBulletType(3f, 40f){{
                lifetime = 40f;
                width = 10f;
                height = 30f;
                hitSize = 6f;
                homingPower = 0.5f;
                frontColor = Color.valueOf("ffffff");
                backColor = Color.valueOf("c0c0c0");
                trailColor = Color.valueOf("d0d0d0");
                trailWidth = 1.3f;
                trailLength = 8;
                lightOpacity = 0.7f;
                fragBullets = 5;
                fragBullet = f3;
                hitEffect = digitBurst;
                despawnEffect = digitBurst;
            }};
            BasicBulletType f1 = new BasicBulletType(5f, 50f){{
                lifetime = 50f;
                width = 18f;
                height = 40f;
                hitSize = 8f;
                homingPower = 0.5f;
                frontColor = Color.valueOf("ffffff");
                backColor = Color.valueOf("c0c0c0");
                trailColor = Color.valueOf("d0d0d0");
                trailWidth = 1.6f;
                trailLength = 12;
                lightOpacity = 0.7f;
                fragBullets = 1;
                fragBullet = f2;
                hitEffect = digitBurst;
                despawnEffect = digitBurst;
            }};
            DigitBullet main = new DigitBullet();
            main.damage = 100f;
            main.speed = 7f;
            main.lifetime = 120f;
            main.fragBullets = 1;
            main.fragBullet = f1;
            return main;
        }

        public class Build extends PowerTurretBuild {
            float chargeFxT;
            /** 炮身部件后坐动画计时（照 json RegionPart 的 moveX/moveY） */
            float recoilT;

            @Override
            protected void updateShooting(){
                MatrixTurret mt = (MatrixTurret)block;
                recoilT = Math.max(0f, recoilT - Time.delta / 20f);
                boolean ready = target != null && validateTarget()
                        && efficiency > 0.01f && reloadCounter >= reload;

                if(ready){
                    charge = Math.min(1f, charge + Time.delta / mt.chargeTime);

                    chargeFxT += Time.delta;
                    if(chargeFxT >= 10f){
                        chargeFxT = 0f;
                        MrMatrix.digitRise.at(x, y, rotation);
                        // 摄像头 RGB 色差：仅当镜头（玩家）在炮台一定范围内时触发
                        if(Core.camera.position.within(x, y, mt.lensRange)){
                            MrMatrix.lensCharge.at(x, y, rotation);
                        }
                    }

                    if(charge >= 1f){
                        charge = 0f;
                        reloadCounter = 0f;
                        fireVolley();
                    }
                }else{
                    charge = Math.max(0f, charge - Time.delta / mt.chargeTime * 2f);
                }
            }

            void fireVolley(){
                MatrixTurret mt = (MatrixTurret)block;
                recoilT = 1f;
                for(int i = 0; i < mt.barrelOffsets.length; i++){
                    float ox = mt.barrelOffsets[i];
                    float wx = x + Angles.trnsx(rotation - 90f, ox, mt.barrelY);
                    float wy = y + Angles.trnsy(rotation - 90f, ox, mt.barrelY);
                    bullet(mt.shootType, wx, wy, rotation + Mathf.range(mt.inaccuracy), null);
                }
                MrMatrix.digitVolley.at(x, y, rotation);
                // 开火瞬间：镜头 RGB 色差脉冲 + 震动（同样只在范围内）
                if(Core.camera.position.within(x, y, mt.lensRange)){
                    MrMatrix.lensFlash.at(x, y, rotation);
                    Effect.shake(3f, 8f, x, y);
                }
                if(mt.shootSound != null) mt.shootSound.at(x, y, Mathf.random(0.9f, 1.1f));
            }

            @Override
            public void draw(){
                MatrixTurret mt = (MatrixTurret)block;
                if(MrMatrix.baseRegion != null) Draw.rect(MrMatrix.baseRegion, x, y);
                if(MrMatrix.topRegion != null) Draw.rect(MrMatrix.topRegion, x, y, rotation - 90f);

                // 两侧炮身部件（照 json RegionPart -1/-2：射击时外推 + 后坐）
                for(int s = -1; s <= 1; s += 2){
                    float off = s * (7.5f + 4f * recoilT);
                    float px = x + Angles.trnsx(rotation - 90f, off, mt.barrelY - 3f * recoilT);
                    float py = y + Angles.trnsy(rotation - 90f, off, mt.barrelY - 3f * recoilT);
                    Draw.color(0.09f, 0.13f, 0.19f, 0.92f);
                    Fill.poly(px, py, 12, 8.5f, rotation);
                    Draw.color(neon, (0.25f + 0.45f * recoilT));
                    Lines.stroke(1.2f);
                    Lines.poly(px, py, 12, 8.5f, rotation);
                }

                // 蓄力光环：绿色六边形随蓄力收缩发光
                if(charge > 0.01f){
                    float a = charge;
                    Draw.color(neon, 0.55f * a);
                    Lines.stroke(1.6f + 2.6f * a);
                    Lines.poly(x, y, 6, 30f - 10f * a, Time.time * 2.4f);
                    Draw.color(Color.white, 0.3f * a);
                    Lines.poly(x, y, 6, 16f * a, -Time.time * 3.2f);
                    Draw.reset();
                }
            }
        }
    }

    /* ============================================================
     *  内容注册 + 运行时贴图生成
     * ============================================================ */

    public static void load(){
        matrixTurret = new MatrixTurret("matrix-smite");
    }

    /** 生成数字/炮塔贴图并注入图集。loadContent 阶段与 ClientLoadEvent 各调用一次（幂等）。 */
    public static void initGfx(){
        if(gfxDone || Vars.headless) return;
        try{
            digit0 = makeDigit(D0);
            digit1 = makeDigit(D1);
            baseRegion = inject("mirror-world-matrix-smite-base", makeBasePixmap());
            topRegion = inject("mirror-world-matrix-smite", makeTopPixmap());
            gfxDone = true;
            Log.info("[MirrorWorld] matrix gfx injected");
        }catch(Throwable t){
            Log.err("[MirrorWorld] matrix gfx failed", t);
        }
    }

    static TextureRegion inject(String name, Pixmap pix){
        Texture tex = new Texture(pix);
        TextureRegion reg = new TextureRegion(tex);
        if(!Core.atlas.has(name)) Core.atlas.addRegion(name, reg);
        pix.dispose();
        return reg;
    }

    /* ---------- 数字位图 ---------- */

    static final String[] D0 = {
            ".#####.",
            "##...##",
            "##...##",
            "##...##",
            "##...##",
            "##...##",
            "##...##",
            "##...##",
            ".#####."
    };

    static final String[] D1 = {
            "...##..",
            "..###..",
            "...##..",
            "...##..",
            "...##..",
            "...##..",
            "...##..",
            "...##..",
            ".######"
    };

    static TextureRegion makeDigit(String[] rows){
        Pixmap p = new Pixmap(rows[0].length(), rows.length);
        int bright = rgba(0, 255, 157, 255);
        int mid = rgba(0, 190, 115, 255);
        for(int y = 0; y < rows.length; y++){
            for(int x = 0; x < rows[y].length(); x++){
                if(rows[y].charAt(x) == '#'){
                    // 边缘偏亮，内部偏暗，带一点扫描线感
                    p.set(x, y, (y % 2 == 0) ? bright : mid);
                }
            }
        }
        Texture tex = new Texture(p);
        p.dispose();
        return new TextureRegion(tex);
    }

    /* ---------- 炮塔底座（96x96，不旋转，12 边形几何风） ---------- */

    static Pixmap makeBasePixmap(){
        Pixmap p = new Pixmap(96, 96);
        polyPx(p, 48, 48, 45, 12, panel.rgba());
        ringPx(p, 48, 48, 45, 2, 12, panelEdge, panel);
        polyPx(p, 48, 48, 38, 12, panelInner.rgba());
        ringPx(p, 48, 48, 38, 1, 12, rgba(35, 48, 67, 160), panelInner.rgba());

        // 四角绿色几何标记
        for(int[] c : new int[][]{{26, 26}, {70, 26}, {26, 70}, {70, 70}}){
            rect(p, c[0] - 3, c[1] - 1, 7, 3, neon);
            rect(p, c[0] - 1, c[1] - 3, 3, 7, neon);
        }
        // 中心定位 12 边形环
        ringPx(p, 48, 48, 14, 2, 12, rgba(0, 255, 157, 200), panelInner.rgba());
        return p;
    }

    /* ---------- 炮身（96x96，随 rotation-90 旋转，炮口朝上，12 边形核心） ---------- */

    static Pixmap makeTopPixmap(){
        Pixmap p = new Pixmap(96, 96);
        int barrel = rgba(24, 33, 46, 255);
        int barrelEdge = rgba(42, 59, 82, 255);

        // 四根炮管（炮口朝上）
        int[] bx = {24, 40, 56, 72};
        for(int x : bx){
            rect(p, x - 3, 28, 7, 58, barrel);
            rect(p, x - 3, 28, 7, 1, barrelEdge);
            rect(p, x - 3, 84, 7, 2, barrelEdge);
            // 绿色炮口
            rect(p, x - 2, 26, 5, 4, neon);
        }
        // 炮管连接座
        rect(p, 30, 62, 36, 12, panelInner);
        rect(p, 30, 62, 36, 1, panelEdge);

        // 中心 12 边形核心
        polyPx(p, 48, 48, 14, 12, panelInner.rgba());
        ringPx(p, 48, 48, 14, 2, 12, panelEdge, panelInner);
        polyPx(p, 48, 48, 6, 12, neon.rgba());
        diamondPx(p, 47, 47, 3, rgba(180, 255, 220, 255));
        return p;
    }

    /* ---------- 像素绘制工具 ---------- */

    static int rgba(int r, int g, int b, int a){
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** 正多边形填充（像素级，几何风无圆角） */
    static void polyPx(Pixmap p, int cx, int cy, int r, int sides, int rgba){
        float side = 360f / sides;
        float inR = (float)(r * Math.cos(Math.toRadians(side / 2f)));
        for(int y = -r; y <= r; y++){
            for(int x = -r; x <= r; x++){
                float d = Mathf.dst(x, y);
                if(d > r) continue;
                float ang = Mathf.atan2(y, x) * Mathf.radiansToDegrees;
                float local = Math.abs(Mathf.mod(ang + side / 2f, side) - side / 2f);
                float limit = inR / (float)Math.max(0.01, Math.cos(Math.toRadians(local)));
                if(d <= limit){
                    int px = cx + x, py = cy + y;
                    if(px >= 0 && py >= 0 && px < p.getWidth() && py < p.getHeight()){
                        p.set(px, py, rgba);
                    }
                }
            }
        }
    }

    /** 多边形环：外环填色后内部回填（透明底传 rgba(0,0,0,0)） */
    static void ringPx(Pixmap p, int cx, int cy, int r, int thickness, int sides, int rgba, int innerFill){
        polyPx(p, cx, cy, r, sides, rgba);
        polyPx(p, cx, cy, Math.max(1, r - thickness), sides, innerFill);
    }

    static void ringPx(Pixmap p, int cx, int cy, int r, int thickness, int sides, Color c, Color inner){
        ringPx(p, cx, cy, r, thickness, sides, c.rgba(), inner.rgba());
    }

    static void diamondPx(Pixmap p, int cx, int cy, int r, int rgba){
        for(int y = -r; y <= r; y++){
            int w = r - Math.abs(y);
            for(int x = -w; x <= w; x++){
                int px = cx + x, py = cy + y;
                if(px >= 0 && py >= 0 && px < p.getWidth() && py < p.getHeight()){
                    p.set(px, py, rgba);
                }
            }
        }
    }

    static void rect(Pixmap p, int x, int y, int w, int h, Color c){
        rect(p, x, y, w, h, c.rgba());
    }

    static void circle(Pixmap p, int cx, int cy, int r, Color c){
        circle(p, cx, cy, r, c.rgba());
    }

    static void ring(Pixmap p, int cx, int cy, int r, int thickness, Color c){
        ring(p, cx, cy, r, thickness, c.rgba());
    }

    static void rect(Pixmap p, int x, int y, int w, int h, int rgba){
        for(int j = 0; j < h; j++){
            for(int i = 0; i < w; i++){
                if(x + i >= 0 && y + j >= 0 && x + i < p.getWidth() && y + j < p.getHeight()){
                    p.set(x + i, y + j, rgba);
                }
            }
        }
    }

    static void circle(Pixmap p, int cx, int cy, int r, int rgba){
        for(int y = -r; y <= r; y++){
            for(int x = -r; x <= r; x++){
                if(x * x + y * y <= r * r){
                    int px = cx + x, py = cy + y;
                    if(px >= 0 && py >= 0 && px < p.getWidth() && py < p.getHeight()){
                        p.set(px, py, rgba);
                    }
                }
            }
        }
    }

    static void ring(Pixmap p, int cx, int cy, int r, int thickness, int rgba){
        int inner = r - thickness;
        for(int y = -r; y <= r; y++){
            for(int x = -r; x <= r; x++){
                int d2 = x * x + y * y;
                if(d2 <= r * r && d2 >= inner * inner){
                    int px = cx + x, py = cy + y;
                    if(px >= 0 && py >= 0 && px < p.getWidth() && py < p.getHeight()){
                        p.set(px, py, rgba);
                    }
                }
            }
        }
    }
}
