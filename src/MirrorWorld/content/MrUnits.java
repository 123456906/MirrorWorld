package MirrorWorld.content;

import MirrorWorld.MrPostFx;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.math.Mathf;
import arc.util.Time;
import mindustry.ai.types.BuilderAI;
import mindustry.ai.types.CommandAI;
import mindustry.content.Fx;
import mindustry.content.StatusEffects;
import mindustry.entities.Units;
import mindustry.entities.abilities.Ability;
import mindustry.entities.bullet.ArtilleryBulletType;
import mindustry.entities.bullet.BasicBulletType;
import mindustry.entities.bullet.LaserBoltBulletType;
import mindustry.entities.bullet.LaserBulletType;
import mindustry.entities.bullet.MissileBulletType;
import mindustry.entities.bullet.SapBulletType;
import mindustry.gen.Building;
import mindustry.gen.CrawlUnit;
import mindustry.gen.Groups;
import mindustry.gen.MechUnit;
import mindustry.gen.Sounds;
import mindustry.gen.Unit;
import mindustry.gen.UnitEntity;
import mindustry.gen.UnitWaterMove;
import mindustry.graphics.Layer;
import mindustry.type.UnitType;
import mindustry.type.Weapon;
import mindustry.world.Block;
import mindustry.world.Tile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import static mindustry.Vars.*;

/**
 * 反地球单位表。
 *
 * 原有：nova（原型机）、falcon（侦察机）
 * 新增 17 个：
 *   基础   mite 工兵 / crawler 爬行者 / dagger 短剑 / mace 铁锤 / sabre 军刀 / buster 破阵
 *   辅助   mender 修理车 / aegis 庇护者 / envoy 特使 / nomad 游牧
 *   空中   vulture 秃鹫 / wyvern 飞龙 / specter 幽影 / cargo 货运机
 *   主力   leviathan 太空战列舰（跃迁） / skylift 空中航母 / ark 普通航母
 *
 * 测试时可以用 Vars.content.units.get("mite").create(Team.sharded) 之类直接刷出来。
 */
public class MrUnits {

    /* ================= 能力（战列舰跃迁 / 航母放机 / 随行维修） ================= */

    /** 跃迁：只有附近存在敌方目标时才朝目标迁越，避免空图时满地图乱飞 */
    public static class WarpAbility extends Ability {
        public float reload = 60f * 9f;
        public float distance = 260f;
        public float detectRange = 760f;
        public Color warpColor = Color.valueOf("9fc4e8");
        float counter;

        /** 判断单位是否具备迁越能力（用于屏幕迁越按钮）。 */
        public static boolean has(Unit unit){
            if(unit == null || unit.type == null) return false;
            for(Ability a : unit.type.abilities){
                if(a instanceof WarpAbility) return true;
            }
            return false;
        }

        @Override
        public Ability copy(){
            WarpAbility copy = new WarpAbility();
            copy.reload = reload;
            copy.distance = distance;
            copy.detectRange = detectRange;
            copy.warpColor = warpColor;
            return copy;
        }

        @Override
        public void update(Unit unit){
            counter += Time.delta;
            if(counter < reload) return;

            Unit target = Units.closestEnemy(unit.team, unit.x, unit.y, detectRange, u -> !u.dead);
            float tx, ty;

            if(target != null){
                tx = target.x;
                ty = target.y;
            }else{
                // 没有敌方单位时，把敌方建筑也当作迁越目标；否则打基地时永远不会起跳
                Building best = null;
                float bestD = detectRange;
                for(Building b : Groups.build){
                    if(b.team == unit.team || b.dead || b.block == null) continue;
                    float d = Mathf.dst(unit.x, unit.y, b.x, b.y);
                    if(d <= bestD){
                        bestD = d;
                        best = b;
                    }
                }

                if(best == null){
                    // 无目标时保持蓄满，一旦目标进入侦测范围立刻迁越
                    counter = reload;
                    return;
                }

                tx = best.x;
                ty = best.y;
            }

            counter = 0f;

            float ang = Mathf.angle(tx - unit.x, ty - unit.y);
            float d = Math.min(distance, Mathf.dst(unit.x, unit.y, tx, ty) - unit.hitSize - 10f);
            if(d < 1f) d = 0f;

            float nx = unit.x + Mathf.cosDeg(ang) * d;
            float ny = unit.y + Mathf.sinDeg(ang) * d;

            // 出发：镜潮迁越消散
            MrFx.mirrorWarp.at(unit.x, unit.y, ang, warpColor);

            unit.x = nx;
            unit.y = ny;
            unit.rotation = ang;
            unit.vel.setZero();

            // 到达：镜潮迁越成形
            MrFx.mirrorWarpIn.at(nx, ny, ang, warpColor);
            // 本地玩家迁越时叠加一次轻微的屏幕涟漪
            if(!headless && player != null && unit == player.unit()){
                MrPostFx.pulse(0.55f);
            }
        }
    }

    /**
     * 镜潮脉冲：NewHorizon 主动技能（如 RepulsionWaveAbility）的轻量实现——
     * 由玩家在航母/空中母舰 HUD 上手动触发：以自身为中心释放冲击波，
     * 对范围内敌人造成伤害并施加「消逝」与击退，同时治疗友军。
     * 冷却期间按钮会显示剩余秒数，充满后自动就绪。
     */
    public static class PulseAbility extends Ability {
        public float reload = 60f * 18f;
        public float radius = 230f;
        public float damage = 260f;
        public float heal = 520f;
        public float knockback = 24f;
        public float slowDuration = 180f;
        public float counter = -1f;

        public static PulseAbility of(Unit unit){
            if(unit == null) return null;
            Ability[] list = unit.abilities();
            if(list != null){
                for(Ability a : list){
                    if(a instanceof PulseAbility) return (PulseAbility)a;
                }
            }
            return null;
        }

        public boolean ready(){
            return counter >= reload;
        }

        public float progress(){
            return Mathf.clamp(counter / Math.max(reload, 1f));
        }

        public float remainSeconds(){
            return Math.max(0f, (reload - counter) / 60f);
        }

        @Override
        public Ability copy(){
            PulseAbility copy = new PulseAbility();
            copy.reload = reload;
            copy.radius = radius;
            copy.damage = damage;
            copy.heal = heal;
            copy.knockback = knockback;
            copy.slowDuration = slowDuration;
            return copy;
        }

        @Override
        public void created(Unit unit){
            // 出厂即可使用一次
            counter = reload;
        }

        @Override
        public void update(Unit unit){
            if(counter < 0f){
                // 未收到 created 回调时，首帧直接充满，保证出厂可用
                counter = reload;
                return;
            }
            if(counter < reload){
                counter = Math.min(reload, counter + Time.delta);
            }
        }

        /** 玩家按钮触发：只在服务端/单人生效，避免联机本地刷伤害。 */
        public static void trigger(Unit unit){
            if(unit == null || unit.dead || unit.team == null || net.client()) return;
            PulseAbility a = of(unit);
            if(a == null || !a.ready()) return;
            a.counter = 0f;

            float x = unit.x, y = unit.y, radius = a.radius;
            float r2 = radius * radius;

            MrFx.mirrorPulse.at(x, y, 0f, Color.valueOf("9fe4ff"));
            if(!headless){
                Sounds.shockwaveTower.at(x, y, 1f);
                if(player != null && unit == player.unit()){
                    MrPostFx.pulse(0.35f);
                }
            }

            // 敌方单位：伤害衰减 + 消逝 + 击退
            for(Unit other : Groups.unit){
                if(other == unit || other.dead || other.team == unit.team) continue;
                float dx = other.x - x, dy = other.y - y;
                float dst2 = dx * dx + dy * dy;
                if(dst2 > r2) continue;

                float dst = Mathf.sqrt(dst2);
                float f = 1f - Mathf.clamp(dst / radius);
                other.damage(a.damage * (0.55f + 0.45f * f));
                other.apply(MrStatus.dissipate, a.slowDuration * (0.5f + 0.5f * f));
                if(dst > 0.5f){
                    other.vel.add(dx / dst * a.knockback * f, dy / dst * a.knockback * f);
                }
            }

            // 友方单位：范围治疗
            for(Unit ally : Groups.unit){
                if(ally.dead || ally.team != unit.team) continue;
                float dx = ally.x - x, dy = ally.y - y;
                float dst2 = dx * dx + dy * dy;
                if(dst2 > r2) continue;

                float f = 1f - Mathf.clamp(Mathf.sqrt(dst2) / radius);
                ally.heal(a.heal * (0.35f + 0.65f * f));
            }
        }
    }

    /**
     * 航母舰载机：
     * 先在航母上生产并待命；只有附近出现敌方单位时才按间隔自动弹射，
     * 没有敌人时必须由玩家通过 HUD 手动放出。
     */
    public static class CarrierAbility extends Ability {
        public UnitType type;
        public int max = 4;
        public float reload = 60f * 12f;
        public float detectRange = 260f;
        public float launchReload = 18f;
        public float launchSpeed = 3.6f;

        // 按航母实体ID分别保存舰载单位与计时，避免不同航母共享状态。
        private static final Map<Integer, ArrayList<Unit>> stored = new HashMap<>();
        private static final Map<Integer, Float> buildCounters = new HashMap<>();
        private static final Map<Integer, Float> launchCounters = new HashMap<>();

        public CarrierAbility(UnitType type){
            this.type = type;
        }

        @Override
        public Ability copy(){
            CarrierAbility copy = new CarrierAbility(type);
            copy.max = max;
            copy.reload = reload;
            copy.detectRange = detectRange;
            copy.launchReload = launchReload;
            copy.launchSpeed = launchSpeed;
            return copy;
        }

        /** 取单位身上的航母能力（用于 HUD 与绘制），没有则返回 null。 */
        public static CarrierAbility of(Unit unit){
            if(unit == null || unit.type == null) return null;
            for(Ability a : unit.type.abilities){
                if(a instanceof CarrierAbility) return (CarrierAbility)a;
            }
            return null;
        }

        /** 当前已装载（已生产完成、待发射）的舰载机数量。 */
        public static int loaded(Unit carrier){
            if(carrier == null) return 0;
            ArrayList<Unit> hangar = stored.get(carrier.id);
            return hangar == null ? 0 : hangar.size();
        }

        /** 当前建造进度 0~1（满编时为 0）。 */
        public static float buildProgress(Unit carrier){
            CarrierAbility a = of(carrier);
            if(a == null) return 0f;
            Float c = buildCounters.get(carrier.id);
            return c == null ? 0f : Mathf.clamp(c / a.reload);
        }

        /** 玩家按钮：发射该航母全部已生产完成的舰载机。 */
        public static void launchAll(Unit carrier){
            CarrierAbility a = of(carrier);
            if(a != null) a.launchAllInternal(carrier);
        }

        /** 玩家按钮：发射一架。 */
        public static void launchOne(Unit carrier){
            CarrierAbility a = of(carrier);
            if(a == null) return;
            if(net.client()) return;
            ArrayList<Unit> hangar = stored.get(carrier.id);
            if(hangar == null || hangar.isEmpty()) return;
            a.launchFromDeck(carrier, hangar);
        }

        private void launchAllInternal(Unit carrier){
            // 只允许服务端/单人生效，避免多人模式下客户端本地刷单位
            if(net.client()) return;
            ArrayList<Unit> hangar = stored.get(carrier.id);
            if(hangar == null) return;
            while(!hangar.isEmpty()){
                launchFromDeck(carrier, hangar);
            }
        }

        private void launchFromDeck(Unit carrier, ArrayList<Unit> hangar){
            if(hangar.isEmpty()) return;
            Unit aircraft = hangar.remove(0);
            float angle = carrier.rotation;
            float rad = angle * Mathf.degRad;

            // 从航母尾部稍偏侧方的位置离舰。
            aircraft.x = carrier.x - Mathf.cos(rad) * (carrier.hitSize / 2f + aircraft.hitSize / 2f + 3f)
                    + Mathf.cos(rad + Mathf.PI / 2f) * Mathf.range(5f);
            aircraft.y = carrier.y - Mathf.sin(rad) * (carrier.hitSize / 2f + aircraft.hitSize / 2f + 3f)
                    + Mathf.sin(rad + Mathf.PI / 2f) * Mathf.range(5f);
            aircraft.rotation = angle;
            // 电磁弹射：滑行放出，弹射点留下发射终端式回声
            aircraft.vel.set(Mathf.cos(rad) * launchSpeed, Mathf.sin(rad) * launchSpeed);
            MrFx.catapult.at(carrier.x, carrier.y, angle);
            MrFx.mirrorWarpIn.at(aircraft.x, aircraft.y, angle);
            MrFx.polyBurst.at(aircraft.x, aircraft.y);
            aircraft.add();
        }

        @Override
        public void update(Unit carrier){
            ArrayList<Unit> hangar = stored.computeIfAbsent(carrier.id, id -> new ArrayList<>());

            // 航母死亡后，清除尚未放出的舰载机，避免残留引用。
            if(carrier.dead || carrier.health <= 0f){
                stored.remove(carrier.id);
                buildCounters.remove(carrier.id);
                launchCounters.remove(carrier.id);
                return;
            }

            // 统计场上同队同类单位 + 航母内部待命单位。
            int active = hangar.size();
            for(Unit other : Groups.unit){
                if(other.type == type && other.team == carrier.team) active++;
            }

            // 舰载机先在航母内部生产，不加入战场实体组。
            float bc = buildCounters.getOrDefault(carrier.id, 0f);
            if(active < max){
                bc += Time.delta;
                if(bc >= reload){
                    bc = 0f;
                    Unit aircraft = type.create(carrier.team);
                    aircraft.x = carrier.x;
                    aircraft.y = carrier.y;
                    aircraft.rotation = carrier.rotation;
                    hangar.add(aircraft);
                    // “打印单位”：像单位制钞厂一样逐个在甲板上成形（几何扫描，不用圆形）
                    MrFx.craftFlash.at(carrier.x, carrier.y);
                    MrFx.unitPrint.at(carrier.x, carrier.y, carrier.rotation, type);
                }
            }else{
                bc = 0f;
            }
            buildCounters.put(carrier.id, bc);

            if(hangar.isEmpty()){
                launchCounters.put(carrier.id, 0f);
                return;
            }

            // 仅当探测范围内出现敌方单位时才自动弹射；否则保持待命，由 HUD 手动放出。
            // 手动遍历，避免不同版本 Units.closestEnemy 参数个数不一致。
            boolean enemyNear = false;
            float detectSqr = detectRange * detectRange;
            for(Unit other : Groups.unit){
                if(other == carrier || other.team == carrier.team || other.dead) continue;
                float dx = other.x - carrier.x, dy = other.y - carrier.y;
                if(dx * dx + dy * dy <= detectSqr){
                    enemyNear = true;
                    break;
                }
            }
            float lc = launchCounters.getOrDefault(carrier.id, 0f);
            if(enemyNear){
                lc += Time.delta;
                if(lc >= launchReload){
                    lc = 0f;
                    launchFromDeck(carrier, hangar);
                }
            }else{
                lc = 0f;
            }
            launchCounters.put(carrier.id, lc);
        }
    }

    /**
     * 航母单位类型：在绘制本体后，叠加“建造/打印进度”与“已装载舰载机数量”的几何指示，
     * 让玩家能直观看出舰载机是否生产完成。
     */
    public static class CarrierUnitType extends UnitType {
        public CarrierUnitType(String name){
            super(name);
        }

        @Override
        public void drawBody(Unit unit){
            super.drawBody(unit);

            CarrierAbility ab = CarrierAbility.of(unit);
            if(ab == null) return;

            int loaded = CarrierAbility.loaded(unit);
            int max = ab.max;

            float z = Draw.z();
            Draw.z(Layer.effect);

            // 载机数量：环绕单位的小菱形（已装载为实心亮色）
            MrFx.carrierPips(unit.x, unit.y, unit.hitSize / 2f + 10f, loaded, max, Color.valueOf("9fc4e8"));

            // 建造/打印进度：未满编时在下方显示直线进度条
            if(loaded < max){
                float p = CarrierAbility.buildProgress(unit);
                MrFx.bar(unit.x, unit.y - unit.hitSize / 2f - 10f, unit.hitSize, p, Color.valueOf("ffd24a").a(0.9f));
            }

            Draw.z(z);
        }
    }

    /** 航母核心代理：本方核心被摧毁后，航母先部署一个可部署核心舱，再打印卫队继续防守 */
    public static class CoreProxyAbility extends Ability {
        public UnitType guardianType;
        public float buildTime = 60f * 8f;
        public int maxGuardians = 3;
        /** 部署核心舱的间隔，避免落地失败时每帧重试 */
        public float deployInterval = 60f * 4f;

        float counter;
        float deployCounter;
        Block coreBlock;
        private static final Map<Integer, ArrayList<Unit>> stored = new HashMap<>();

        public CoreProxyAbility(UnitType guardianType){
            this.guardianType = guardianType;
        }

        @Override
        public Ability copy(){
            CoreProxyAbility copy = new CoreProxyAbility(guardianType);
            copy.buildTime = buildTime;
            copy.maxGuardians = maxGuardians;
            copy.deployInterval = deployInterval;
            return copy;
        }

        /** 延迟按名字解析核心舱方块，避免 MrUnits / MrBlocks 加载顺序问题 */
        Block resolveCoreBlock(){
            if(coreBlock != null) return coreBlock;
            for(Block b : content.blocks()){
                if(b.name.equals("ark-core") || b.name.endsWith("-ark-core")){
                    return coreBlock = b;
                }
            }
            return null;
        }

        @Override
        public void update(Unit carrier){
            // 本方仍有存活核心，不代理
            if(carrier.team.core() != null && !carrier.team.core().dead){
                counter = 0f;
                return;
            }

            // 核心被毁：在航母脚下部署一个可部署核心舱，提供真实的物品存储与建造范围
            if(!net.client()){
                deployCounter += Time.delta;
                if(deployCounter >= deployInterval){
                    deployCounter = 0f;
                    Block core = resolveCoreBlock();
                    Tile tile = core == null ? null : world.tileWorld(carrier.x, carrier.y);
                    if(core != null && tile != null && tile.build == null){
                        tile.setNet(core, carrier.team, 0);
                        MrFx.summonRift.at(carrier.x, carrier.y);
                        MrFx.polyBurst.at(carrier.x, carrier.y);
                    }
                }
            }

            ArrayList<Unit> guards = stored.computeIfAbsent(carrier.id, id -> new ArrayList<>());
            guards.removeIf(u -> u == null || u.dead);

            int active = guards.size();
            for(Unit other : Groups.unit){
                if(other.team == carrier.team && other.type == guardianType && !other.dead) active++;
            }

            if(active >= maxGuardians) return;

            counter += Time.delta;
            if(counter < buildTime) return;
            counter = 0f;

            Unit u = guardianType.create(carrier.team);
            if(u == null) return;
            u.set(carrier.x + Mathf.range(8f), carrier.y + Mathf.range(8f));
            guards.add(u);
            u.add();

            MrFx.summonRift.at(u.x, u.y);
            MrFx.unitPrint.at(u.x, u.y, 0f, guardianType);
        }
    }

    /** 随行维修：定期给范围内同队单位回血 */
    public static class HealAbility extends Ability {
        public float reload = 60f;
        public float amount = 9f;
        public float range = 76f;
        float counter;

        @Override
        public Ability copy(){
            HealAbility copy = new HealAbility();
            copy.reload = reload;
            copy.amount = amount;
            copy.range = range;
            return copy;
        }

        @Override
        public void update(Unit unit){
            counter += Time.delta;
            if(counter < reload) return;
            counter = 0f;

            // 维修范围波纹
            Fx.healWaveDynamic.at(unit.x, unit.y, range);

            for(Unit other : Groups.unit){
                if(other == unit || other.team != unit.team) continue;
                if(other.health >= other.maxHealth) continue;
                if(Mathf.dst(unit.x, unit.y, other.x, other.y) > range) continue;
                other.health = Math.min(other.maxHealth, other.health + amount);
                Fx.heal.at(other.x, other.y);
            }
        }
    }

    /* ================= 单位字段 ================= */

    /** 初级核心单位：微光核心（3×3）的伴生单位 */
    public static UnitType coreInitiate;
    public static UnitType falcon;

    // 基础
    public static UnitType mite, crawler, dagger, mace, sabre, buster;
    // 辅助
    public static UnitType mender, aegis, envoy, nomad;
    // 空中
    public static UnitType vulture, wyvern, specter, cargo;
    // 主力
    public static UnitType leviathan, skylift, ark;

    /* ================= 废土单位 ================= */
    public static UnitType rusthound, duneWalker, cinderfly;

    public static UnitType nova = new UnitType("nova") {{
        constructor = UnitEntity::create;
        hitSize = 32f * 4f / 3f;
        health = 1200f;
        speed = 3.5f;
        accel = 0.08f;
        drag = 0.02f;
        flying = true;
        lowAltitude = true;
        rotateSpeed = 6f;
        baseRotateSpeed = 6f;
        mineSpeed = 4f;
        mineTier = 3;
        buildSpeed = 2f;
        itemCapacity = 60;

        engineOffset = 25f;
        engineSize = 4.5f;
        engineColor = Color.valueOf("ffffff");

        weapons.add(new Weapon("mirror-world-nova-blaster") {{
            reload = 10;
            ejectEffect = Fx.casing1;
            bullet = new BasicBulletType() {{
                damage = 35;
                speed = 6f;
                lifetime = 40;
                hitEffect = Fx.hitBulletColor;
                shootEffect = Fx.shootBig;
                smokeEffect = Fx.shootBigSmoke2;
                ammoMultiplier = 1;
                backColor = Color.valueOf("ffffff");
                frontColor = Color.valueOf("eeeeff");
                trailEffect = Fx.colorTrail;
                trailLength = 5;
                trailWidth = 1.4f;
                trailColor = Color.valueOf("eeeeff");
                width = 6f;
                height = 10f;
                collidesAir = true;
                collidesGround = true;
            }};
            x = 8f;
            y = 0f;
            shootSound = Sounds.unitExplode2;
        }});

        weapons.add(new Weapon("mirror-world-nova-laser") {{
            reload = 30;
            bullet = new LaserBulletType() {{
                damage = 55;
                length = 120f;
                lifetime = 20f;
                colors = new Color[]{
                        Color.valueOf("ffffff"),
                        Color.valueOf("eeeeff"),
                        Color.valueOf("ddddee")
                };
                hitEffect = Fx.hitLaser;
                shootEffect = Fx.hitLancer;
                smokeEffect = Fx.hitLancer;
                shootSound = Sounds.shootLaser;
                ammoMultiplier = 1;
            }};
            x = -6f;
            y = 0f;
            shootSound = Sounds.shootLaser;
        }});

        weapons.add(new Weapon("mirror-world-nova-sap") {{
            bullet = new SapBulletType() {{
                lifetime = 35f;
                damage = 20f;
                knockback = -1.24f;
                length = 200f;
                hitColor = Color.valueOf("ffffff");
                color = Color.valueOf("ffffff");
                hitEffect = Fx.hitLaserColor;
                shootEffect = Fx.shootSmallColor;
                lightRadius = 18f;
                width = 0.54f;
            }};
            mirror = true;
            rotate = true;
            baseRotation = 0f;
            reload = 28f;
            recoil = 2f;
            recoilTime = 28f;
            shootX = 0f;
            shootY = 4f;
            x = -8.5f;
            y = -1.5f;
            shootSound = Sounds.shootSap;
        }});

        deathExplosionEffect = Fx.titanExplosion;
        deathSound = Sounds.explosion;
        trailLength = 45;
        trailColor = Color.valueOf("ffffff").a(0.6f);

        alwaysUnlocked = false;
    }};

    private static boolean loaded;

    public static void load() {
        if(loaded) return;
        loaded = true;

        // 初级核心单位「初芯」：微光核心配套的飞行工程/自卫单位，贴图为玩家手绘。
        coreInitiate = new UnitType("core-initiate") {{
            constructor = UnitEntity::create;
            controller = u -> u.team.isAI() ? new BuilderAI(true, 400f) : new CommandAI();
            isEnemy = false;

            targetBuildingsMobile = false;
            lowAltitude = true;
            flying = true;
            mineSpeed = 7f;
            mineTier = 1;
            buildSpeed = 0.75f;
            drag = 0.05f;
            speed = 3.1f;
            rotateSpeed = 11f;
            baseRotateSpeed = 11f;
            accel = 0.1f;
            fogRadius = 0f;
            itemCapacity = 40;
            health = 320f;
            armor = 1f;
            hitSize = 12f;

            engineOffset = 16f;
            engineSize = 3f;
            engineColor = Color.valueOf("ffd37f");

            LaserBoltBulletType bolt = new LaserBoltBulletType(3f, 14) {{
                scaleKeepVelocity = true;
                width = 1.8f;
                height = 5f;
                lifetime = 55f;
                buildingDamageMultiplier = 0f;
                homingPower = 0.02f;
                hitEffect = despawnEffect = Fx.hitBulletColor;
                trailWidth = 1.2f;
                trailLength = 4;
                shootEffect = Fx.shootSmallColor;
                smokeEffect = Fx.hitLaserColor;
                backColor = trailColor = hitColor = Color.valueOf("ffd37f");
                frontColor = Color.white;
                lightColor = Color.valueOf("ffd37f");
            }};

            // 双联轻型自卫炮：从机体两侧的棱角处开火
            weapons.add(new Weapon("small-basic-weapon") {{
                reload = 22f;
                x = 8f;
                y = 12f;
                top = false;
                shootSound = Sounds.shootAlpha;
                bullet = bolt;
            }});
            weapons.add(new Weapon("small-basic-weapon") {{
                reload = 22f;
                x = -8f;
                y = 12f;
                top = false;
                shootSound = Sounds.shootAlpha;
                bullet = bolt;
            }});

            deathExplosionEffect = Fx.blastExplosion;
            deathSound = Sounds.explosion;
            trailLength = 10;
            trailColor = Color.valueOf("ffd37f").a(0.35f);

            alwaysUnlocked = true;
        }};

        falcon = new UnitType("falcon") {{
            constructor = UnitEntity::create;
            hitSize = 32f;
            health = 800f;
            speed = 3.2f;
            accel = 0.08f;
            drag = 0.02f;
            flying = true;
            lowAltitude = true;
            rotateSpeed = 6f;
            baseRotateSpeed = 6f;
            mineSpeed = 3f;
            mineTier = 2;
            buildSpeed = 1.5f;
            itemCapacity = 40;

            engineOffset = 18f;
            engineSize = 3.5f;
            engineColor = Color.valueOf("8866ff");

            weapons.add(new Weapon("mirror-world-falcon-blaster") {{
                reload = 10;
                bullet = new BasicBulletType() {{
                    damage = 25;
                    speed = 6f;
                    lifetime = 40;
                    hitEffect = Fx.hitBulletColor;
                    shootEffect = Fx.shootBig;
                    smokeEffect = Fx.shootBigSmoke2;
                    ammoMultiplier = 1;
                    backColor = Color.valueOf("8866ff");
                    frontColor = Color.valueOf("bb99ff");
                    width = 6f;
                    height = 10f;
                    shootSound = Sounds.unitExplode2;
                    collidesAir = true;
                    collidesGround = true;
                }};
                x = 8f;
                y = 0f;
                shootSound = Sounds.unitExplode2;
            }});

            weapons.add(new Weapon("mirror-world-falcon-laser") {{
                reload = 30;
                bullet = new LaserBulletType() {{
                    damage = 40;
                    length = 100f;
                    lifetime = 20f;
                    colors = new Color[]{
                            Color.valueOf("8866ff"),
                            Color.valueOf("bb99ff"),
                            Color.valueOf("ddccff")
                    };
                    hitEffect = Fx.hitLaser;
                    shootEffect = Fx.hitLancer;
                    smokeEffect = Fx.hitLancer;
                    shootSound = Sounds.shootLaser;
                    ammoMultiplier = 1;
                }};
                x = -6f;
                y = 0f;
                shootSound = Sounds.shootLaser;
            }});

            deathExplosionEffect = Fx.blastExplosion;
            deathSound = Sounds.explosion;
            trailLength = 40;
            trailColor = Color.valueOf("8866ff").a(0.6f);

            alwaysUnlocked = false;
        }};

        /* ======================= 基础单位 ======================= */

        // 工兵：采矿+速建，只有一把小口径自卫枪
        mite = new UnitType("mite") {{
            constructor = MechUnit::create;
            health = 230f;
            speed = 1.95f;
            hitSize = 9f;
            armor = 1f;
            mineSpeed = 2.6f;
            mineTier = 1;
            buildSpeed = 1.6f;
            itemCapacity = 30;

            weapons.add(new Weapon("mirror-world-mite-gun") {{
                reload = 22f;
                x = 4f;
                y = 2f;
                ejectEffect = Fx.casing1;
                bullet = new BasicBulletType(3.4f, 9f) {{
                    width = 4f;
                    height = 6f;
                    lifetime = 18f;
                    backColor = Color.valueOf("cfd6de");
                    frontColor = Color.valueOf("ffffff");
                    hitEffect = Fx.hitBulletColor;
                    shootEffect = Fx.shootSmall;
                }};
            }});

            alwaysUnlocked = true;
        }};

        // 爬行者：最便宜的自杀冲锋单位，短射程高频率
        crawler = new UnitType("crawler") {{
            constructor = CrawlUnit::create;
            health = 160f;
            speed = 2.6f;
            hitSize = 8f;
            armor = 0f;

            weapons.add(new Weapon("mirror-world-crawler-claw") {{
                reload = 9f;
                x = 3f;
                y = 0f;
                bullet = new BasicBulletType(5f, 7f) {{
                    width = 3f;
                    height = 5f;
                    lifetime = 9f;
                    backColor = Color.valueOf("8e1f2e");
                    frontColor = Color.valueOf("ff8a96");
                    hitEffect = Fx.hitBulletColor;
                    shootEffect = Fx.shootSmall;
                }};
            }});

            alwaysUnlocked = true;
        }};

        // 短剑：标准步兵，双联机枪
        dagger = new UnitType("dagger") {{
            constructor = MechUnit::create;
            health = 320f;
            speed = 1.75f;
            hitSize = 11f;
            armor = 2f;

            weapons.add(new Weapon("mirror-world-dagger-gun") {{
                reload = 12f;
                x = 5f;
                y = 3f;
                mirror = true;
                ejectEffect = Fx.casing1;
                bullet = new BasicBulletType(4.2f, 13f) {{
                    width = 5f;
                    height = 7f;
                    lifetime = 22f;
                    backColor = Color.valueOf("8e1f2e");
                    frontColor = Color.valueOf("ff8a96");
                    trailEffect = Fx.colorTrail;
                    trailLength = 6;
                    trailWidth = 1.2f;
                    trailColor = Color.valueOf("ff8a96");
                    hitEffect = Fx.hitBulletColor;
                    shootEffect = Fx.shootSmall;
                    smokeEffect = Fx.shootBigSmoke2;
                    ammoMultiplier = 2;
                }};
            }});

            alwaysUnlocked = true;
        }};

        // 铁锤：装甲方块，主炮单发高伤
        mace = new UnitType("mace") {{
            constructor = MechUnit::create;
            health = 900f;
            speed = 1.05f;
            hitSize = 16f;
            armor = 6f;

            weapons.add(new Weapon("mirror-world-mace-cannon") {{
                reload = 46f;
                x = 7f;
                y = 0f;
                recoil = 3f;
                recoilTime = 20f;
                ejectEffect = Fx.casing2;
                bullet = new BasicBulletType(3.6f, 46f) {{
                    width = 9f;
                    height = 12f;
                    lifetime = 34f;
                    backColor = Color.valueOf("6a3025");
                    frontColor = Color.valueOf("d9774a");
                    trailEffect = Fx.colorTrail;
                    trailLength = 9;
                    trailWidth = 1.8f;
                    trailColor = Color.valueOf("d9774a");
                    hitEffect = Fx.hitBulletBig;
                    shootEffect = Fx.shootBig;
                    smokeEffect = Fx.shootBigSmoke2;
                }};
            }});

            alwaysUnlocked = false;
        }};

        // 军刀：高速近战突袭，射程极短
        sabre = new UnitType("sabre") {{
            constructor = MechUnit::create;
            health = 380f;
            speed = 3.1f;
            hitSize = 10f;
            armor = 1f;

            weapons.add(new Weapon("mirror-world-sabre-blade") {{
                reload = 7f;
                x = 4f;
                y = 0f;
                bullet = new BasicBulletType(8f, 15f) {{
                    width = 3f;
                    height = 8f;
                    lifetime = 6f;
                    backColor = Color.valueOf("cfd6de");
                    frontColor = Color.valueOf("ffffff");
                    hitEffect = Fx.hitBulletColor;
                    shootEffect = Fx.shootSmall;
                }};
            }});

            alwaysUnlocked = false;
        }};

        // 破阵：攻城单位，超长装填，一炮打穿一排
        buster = new UnitType("buster") {{
            constructor = MechUnit::create;
            health = 760f;
            speed = 0.92f;
            hitSize = 17f;
            armor = 5f;

            weapons.add(new Weapon("mirror-world-buster-siege") {{
                reload = 92f;
                x = 8f;
                y = 0f;
                recoil = 5f;
                recoilTime = 30f;
                ejectEffect = Fx.casing2;
                bullet = new BasicBulletType(3f, 95f) {{
                    width = 13f;
                    height = 16f;
                    lifetime = 44f;
                    backColor = Color.valueOf("4a0c14");
                    frontColor = Color.valueOf("ff6b53");
                    trailEffect = Fx.missileTrail;
                    trailLength = 14;
                    trailWidth = 3f;
                    trailColor = Color.valueOf("ff6b53");
                    hitEffect = Fx.bigShockwave;
                    despawnEffect = Fx.bigShockwave;
                    shootEffect = Fx.shootBig;
                    smokeEffect = Fx.shootBigSmoke2;
                }};
            }});

            alwaysUnlocked = false;
        }};

        /* ======================= 辅助单位 ======================= */

        // 修理车：范围回血，几乎无攻击
        mender = new UnitType("mender") {{
            constructor = MechUnit::create;
            health = 420f;
            speed = 1.65f;
            hitSize = 12f;
            armor = 2f;
            buildSpeed = 1.2f;
            itemCapacity = 40;

            abilities.add(new HealAbility() {{
                reload = 45f;
                amount = 11f;
                range = 84f;
            }});

            weapons.add(new Weapon("mirror-world-mender-tool") {{
                reload = 40f;
                x = 4f;
                y = 0f;
                bullet = new BasicBulletType(3f, 4f) {{
                    width = 3f;
                    height = 6f;
                    lifetime = 16f;
                    backColor = Color.valueOf("cfd6de");
                    frontColor = Color.valueOf("ffffff");
                    hitEffect = Fx.heal;
                    shootEffect = Fx.heal;
                }};
            }});

            alwaysUnlocked = false;
        }};

        // 庇护者：重甲，范围内大幅回血，自己的枪很弱
        aegis = new UnitType("aegis") {{
            constructor = MechUnit::create;
            health = 1650f;
            speed = 0.95f;
            hitSize = 19f;
            armor = 9f;

            abilities.add(new HealAbility() {{
                reload = 40f;
                amount = 18f;
                range = 110f;
            }});

            weapons.add(new Weapon("mirror-world-aegis-gun") {{
                reload = 30f;
                x = 7f;
                y = 0f;
                ejectEffect = Fx.casing1;
                bullet = new BasicBulletType(3.8f, 12f) {{
                    width = 5f;
                    height = 7f;
                    lifetime = 26f;
                    backColor = Color.valueOf("cfd6de");
                    frontColor = Color.valueOf("ffffff");
                    hitEffect = Fx.hitBulletColor;
                    shootEffect = Fx.shootSmall;
                }};
            }});

            alwaysUnlocked = false;
        }};

        // 特使：支援压制，弹体带减速，伤害很低
        envoy = new UnitType("envoy") {{
            constructor = MechUnit::create;
            health = 500f;
            speed = 2.1f;
            hitSize = 12f;
            armor = 3f;

            weapons.add(new Weapon("mirror-world-envoy-suppress") {{
                reload = 26f;
                x = 5f;
                y = 2f;
                mirror = true;
                ejectEffect = Fx.casing1;
                bullet = new BasicBulletType(4.6f, 6f) {{
                    width = 4f;
                    height = 8f;
                    lifetime = 30f;
                    backColor = Color.valueOf("5a6a98");
                    frontColor = Color.valueOf("a8c8ff");
                    trailEffect = Fx.colorTrail;
                    trailLength = 8;
                    trailWidth = 1.4f;
                    trailColor = Color.valueOf("a8c8ff");
                    status = StatusEffects.slow;
                    statusDuration = 150f;
                    hitEffect = Fx.hitBulletColor;
                    shootEffect = Fx.shootSmall;
                    smokeEffect = Fx.shootBigSmoke2;
                }};
            }});

            alwaysUnlocked = false;
        }};

        // 游牧：地面后勤，背货多、挖得快，无武装
        nomad = new UnitType("nomad") {{
            constructor = MechUnit::create;
            health = 700f;
            speed = 1.5f;
            hitSize = 14f;
            armor = 3f;
            mineSpeed = 3.4f;
            mineTier = 2;
            buildSpeed = 2.2f;
            itemCapacity = 110;

            alwaysUnlocked = false;
        }};

        /* ======================= 空中单位 ======================= */

        // 秃鹫：廉价空优
        vulture = new UnitType("vulture") {{
            constructor = UnitEntity::create;
            health = 360f;
            speed = 3.4f;
            accel = 0.06f;
            drag = 0.02f;
            flying = true;
            lowAltitude = true;
            rotateSpeed = 7f;
            baseRotateSpeed = 7f;
            hitSize = 11f;
            armor = 1f;

            engineOffset = 9f;
            engineSize = 2.4f;
            engineColor = Color.valueOf("bb99ff");

            weapons.add(new Weapon("mirror-world-vulture-gun") {{
                reload = 11f;
                x = 5f;
                y = 0f;
                ejectEffect = Fx.casing1;
                bullet = new BasicBulletType(6f, 12f) {{
                    width = 4f;
                    height = 7f;
                    lifetime = 26f;
                    backColor = Color.valueOf("8866ff");
                    frontColor = Color.valueOf("ccbbff");
                    trailEffect = Fx.colorTrail;
                    trailLength = 7;
                    trailWidth = 1.3f;
                    trailColor = Color.valueOf("bb99ff");
                    hitEffect = Fx.hitBulletColor;
                    shootEffect = Fx.shootSmall;
                    collidesAir = true;
                    collidesGround = true;
                }};
            }});

            trailLength = 18;
            trailColor = Color.valueOf("8866ff").a(0.5f);
            alwaysUnlocked = false;
        }};

        // 飞龙：重型空袭，双联激光
        wyvern = new UnitType("wyvern") {{
            constructor = UnitEntity::create;
            health = 1450f;
            speed = 2.3f;
            accel = 0.05f;
            drag = 0.02f;
            flying = true;
            rotateSpeed = 4.4f;
            baseRotateSpeed = 4.4f;
            hitSize = 22f;
            armor = 5f;

            engineOffset = 18f;
            engineSize = 3.6f;
            engineColor = Color.valueOf("ff8a96");

            weapons.add(new Weapon("mirror-world-wyvern-laser") {{
                reload = 34f;
                x = 8f;
                y = 5f;
                mirror = true;
                shoot.firstShotDelay = 15f;
                bullet = new LaserBulletType() {{
                    damage = 42;
                    length = 150f;
                    lifetime = 22f;
                    chargeEffect = Fx.lancerLaserCharge;
                    lightColor = Color.valueOf("ff8a96");
                    sideAngle = 15f;
                    sideWidth = 1.5f;
                    sideLength = 26f;
                    colors = new Color[]{
                            Color.valueOf("ff6b53"),
                            Color.valueOf("ff8a96"),
                            Color.valueOf("ffd0c0")
                    };
                    hitEffect = Fx.hitLaser;
                    shootEffect = Fx.hitLancer;
                    smokeEffect = Fx.hitLancer;
                }};
            }});

            deathExplosionEffect = Fx.blastExplosion;
            deathSound = Sounds.explosion;
            trailLength = 34;
            trailColor = Color.valueOf("ff6b53").a(0.55f);
            alwaysUnlocked = false;
        }};

        // 幽影：高速骚扰，单发穿甲
        specter = new UnitType("specter") {{
            constructor = UnitEntity::create;
            health = 420f;
            speed = 4.6f;
            accel = 0.09f;
            drag = 0.015f;
            flying = true;
            rotateSpeed = 9f;
            baseRotateSpeed = 9f;
            hitSize = 10f;
            armor = 0f;

            engineOffset = 7f;
            engineSize = 2f;
            engineColor = Color.valueOf("a8c8ff");

            weapons.add(new Weapon("mirror-world-specter-shot") {{
                reload = 28f;
                x = 5f;
                y = 0f;
                ejectEffect = Fx.casing1;
                bullet = new BasicBulletType(9f, 34f) {{
                    width = 4f;
                    height = 10f;
                    lifetime = 24f;
                    backColor = Color.valueOf("3a4a78");
                    frontColor = Color.valueOf("a8c8ff");
                    trailEffect = Fx.colorTrail;
                    trailLength = 13;
                    trailWidth = 1.8f;
                    trailColor = Color.valueOf("a8c8ff");
                    hitEffect = Fx.hitLaserBlast;
                    shootEffect = Fx.shootSmall;
                }};
            }});

            trailLength = 22;
            trailColor = Color.valueOf("a8c8ff").a(0.45f);
            alwaysUnlocked = false;
        }};

        // 货运机：空中后勤，容量最大
        cargo = new UnitType("cargo") {{
            constructor = UnitEntity::create;
            health = 620f;
            speed = 2.6f;
            accel = 0.05f;
            drag = 0.02f;
            flying = true;
            rotateSpeed = 5f;
            baseRotateSpeed = 5f;
            hitSize = 15f;
            armor = 2f;
            mineSpeed = 3.8f;
            mineTier = 2;
            buildSpeed = 2.6f;
            itemCapacity = 160;

            engineOffset = 14f;
            engineSize = 3.2f;
            engineColor = Color.valueOf("cfd6de");

            trailLength = 24;
            trailColor = Color.valueOf("cfd6de").a(0.4f);
            alwaysUnlocked = false;
        }};

        /* ======================= 主力舰 ======================= */

        // 太空战列舰：超大血量，主炮+副炮+导弹，自带跃迁能力（只有有目标才跃迁）
        leviathan = new UnitType("leviathan") {{
            constructor = UnitEntity::create;
            health = 14000f;
            speed = 1.05f;
            accel = 0.03f;
            drag = 0.02f;
            flying = true;
            rotateSpeed = 1.6f;
            baseRotateSpeed = 1.6f;
            hitSize = 96f;
            armor = 18f;
            itemCapacity = 260;

            engineOffset = 78f;
            engineSize = 13f;
            engineColor = Color.valueOf("c8d8e8");

            abilities.add(new WarpAbility() {{
                reload = 60f * 9f;
                distance = 260f;
                detectRange = 760f;
            }});

            weapons.add(new Weapon("mirror-world-leviathan-main") {{
                reload = 55f;
                x = 16f;
                y = 0f;
                recoil = 6f;
                recoilTime = 40f;
                shoot.firstShotDelay = 22f;
                bullet = new LaserBulletType() {{
                    damage = 130;
                    length = 260f;
                    lifetime = 26f;
                    width = 12f;
                    chargeEffect = Fx.lancerLaserCharge;
                    largeHit = true;
                    lightColor = Color.valueOf("9fc4e8");
                    sideAngle = 18f;
                    sideWidth = 2f;
                    sideLength = 40f;
                    colors = new Color[]{
                            Color.valueOf("4a5a6a"),
                            Color.valueOf("9fc4e8"),
                            Color.valueOf("e8f4ff")
                    };
                    hitEffect = Fx.hitLaser;
                    shootEffect = Fx.hitLancer;
                    smokeEffect = Fx.hitLancer;
                }};
            }});

            weapons.add(new Weapon("mirror-world-leviathan-broadside") {{
                reload = 22f;
                x = 2f;
                y = 14f;
                mirror = true;
                rotate = true;
                baseRotation = -90f;
                ejectEffect = Fx.casing2;
                bullet = new BasicBulletType(5.5f, 28f) {{
                    width = 6f;
                    height = 10f;
                    lifetime = 38f;
                    backColor = Color.valueOf("4a5a6a");
                    frontColor = Color.valueOf("c8d8e8");
                    trailEffect = Fx.colorTrail;
                    trailLength = 9;
                    trailWidth = 1.6f;
                    trailColor = Color.valueOf("c8d8e8");
                    hitEffect = Fx.hitBulletBig;
                    shootEffect = Fx.shootBig;
                    collidesAir = true;
                    collidesGround = true;
                }};
            }});

            weapons.add(new Weapon("mirror-world-leviathan-missiles") {{
                reload = 90f;
                x = 4f;
                y = 8f;
                mirror = true;
                rotate = true;
                baseRotation = 45f;
                shoot.firstShotDelay = 20f;
                ejectEffect = Fx.casing2;
                bullet = new MissileBulletType(3.2f, 85f) {{
                    width = 9f;
                    height = 16f;
                    lifetime = 60f;
                    homingPower = 0.22f;
                    homingRange = 90f;
                    backColor = Color.valueOf("4a5a6a");
                    frontColor = Color.valueOf("e8f4ff");
                    trailEffect = Fx.none;
                    trailLength = 14;
                    trailWidth = 3f;
                    trailColor = Color.valueOf("c8d8e8");
                    hitEffect = Fx.hitBulletBig;
                    despawnEffect = Fx.none;
                    shootEffect = Fx.shootBig;
                    smokeEffect = Fx.shootBigSmoke2;
                    splashDamage = 40f;
                    splashDamageRadius = 32f;
                    collidesAir = true;
                    collidesGround = true;
                }};
            }});

            weapons.add(new Weapon("mirror-world-leviathan-flak") {{
                reload = 14f;
                x = 8f;
                y = -10f;
                mirror = true;
                rotate = true;
                baseRotation = 135f;
                ejectEffect = Fx.casing1;
                bullet = new BasicBulletType(4.2f, 16f) {{
                    width = 7f;
                    height = 9f;
                    lifetime = 34f;
                    splashDamage = 26f;
                    splashDamageRadius = 26f;
                    backColor = Color.valueOf("4a5a6a");
                    frontColor = Color.valueOf("e8f4ff");
                    hitEffect = Fx.none;
                    despawnEffect = Fx.none;
                    shootEffect = Fx.none;
                }};
            }});

            deathExplosionEffect = Fx.massiveExplosion;
            deathSound = Sounds.explosion;
            trailLength = 60;
            trailColor = Color.valueOf("c8d8e8").a(0.5f);
            alwaysUnlocked = false;
        }};

        // 空中航母：定期放秃鹫，近防炮+副激光
        skylift = new CarrierUnitType("skylift") {{
            constructor = UnitEntity::create;
            health = 8600f;
            speed = 1.2f;
            accel = 0.035f;
            drag = 0.02f;
            flying = true;
            rotateSpeed = 2.0f;
            baseRotateSpeed = 2.0f;
            hitSize = 80f;
            armor = 12f;
            itemCapacity = 160;

            engineOffset = 64f;
            engineSize = 11f;
            engineColor = Color.valueOf("9fc4e8");

            abilities.add(new CarrierAbility(vulture) {{
                max = 4;
                reload = 60f * 10f;
            }});

            abilities.add(new PulseAbility() {{
                reload = 60f * 18f;
                radius = 230f;
                damage = 220f;
                heal = 420f;
            }});

            weapons.add(new Weapon("mirror-world-skylift-ciws") {{
                reload = 9f;
                x = 6f;
                y = 0f;
                ejectEffect = Fx.casing1;
                bullet = new BasicBulletType(6.5f, 11f) {{
                    width = 4f;
                    height = 6f;
                    lifetime = 24f;
                    backColor = Color.valueOf("3a4a78");
                    frontColor = Color.valueOf("a8c8ff");
                    trailEffect = Fx.colorTrail;
                    trailLength = 6;
                    trailWidth = 1.2f;
                    trailColor = Color.valueOf("a8c8ff");
                    hitEffect = Fx.hitBulletColor;
                    shootEffect = Fx.shootSmall;
                    collidesAir = true;
                }};
            }});

            weapons.add(new Weapon("mirror-world-skylift-broadside") {{
                reload = 30f;
                x = 2f;
                y = 10f;
                mirror = true;
                rotate = true;
                baseRotation = -90f;
                bullet = new LaserBulletType() {{
                    damage = 34f;
                    length = 120f;
                    lifetime = 18f;
                    colors = new Color[]{
                            Color.valueOf("3a4a78"),
                            Color.valueOf("9fc4e8"),
                            Color.valueOf("ffffff")
                    };
                    hitEffect = Fx.hitLaser;
                    shootEffect = Fx.hitLancer;
                    smokeEffect = Fx.hitLancer;
                }};
            }});

            weapons.add(new Weapon("mirror-world-skylift-missiles") {{
                reload = 65f;
                x = 4f;
                y = -8f;
                mirror = true;
                rotate = true;
                baseRotation = -45f;
                shoot.firstShotDelay = 16f;
                bullet = new MissileBulletType(3f, 55f) {{
                    width = 8f;
                    height = 13f;
                    lifetime = 55f;
                    homingPower = 0.2f;
                    homingRange = 80f;
                    backColor = Color.valueOf("3a4a78");
                    frontColor = Color.valueOf("e8f4ff");
                    trailEffect = Fx.none;
                    trailLength = 10;
                    trailWidth = 2.4f;
                    trailColor = Color.valueOf("9fc4e8");
                    splashDamage = 30f;
                    splashDamageRadius = 26f;
                    hitEffect = Fx.none;
                    despawnEffect = Fx.none;
                    shootEffect = Fx.shootBig;
                }};
            }});

            deathExplosionEffect = Fx.titanExplosion;
            deathSound = Sounds.explosion;
            trailLength = 42;
            trailColor = Color.valueOf("9fc4e8").a(0.45f);
            alwaysUnlocked = false;
        }};

        // 普通航母：地面重甲平台，可连核心；核心被毁后充当核心，打印卫队、储物品、建建筑
        ark = new CarrierUnitType("ark") {{
            constructor = UnitWaterMove::create;
            health = 12000f;
            speed = 0.75f;
            hitSize = 88f;
            armor = 15f;
            itemCapacity = 320;
            buildSpeed = 2.5f;

            abilities.add(new CarrierAbility(falcon) {{
                max = 6;
                reload = 60f * 9f;
            }});

            abilities.add(new CoreProxyAbility(aegis) {{
                buildTime = 60f * 12f;
                maxGuardians = 3;
            }});

            abilities.add(new PulseAbility() {{
                reload = 60f * 20f;
                radius = 250f;
                damage = 280f;
                heal = 560f;
            }});

            weapons.add(new Weapon("mirror-world-ark-turret") {{
                reload = 16f;
                x = 10f;
                y = 0f;
                rotate = true;
                ejectEffect = Fx.casing1;
                bullet = new BasicBulletType(4.8f, 20f) {{
                    width = 6f;
                    height = 9f;
                    lifetime = 30f;
                    backColor = Color.valueOf("4a0c14");
                    frontColor = Color.valueOf("ff8a96");
                    trailEffect = Fx.colorTrail;
                    trailLength = 8;
                    trailWidth = 1.5f;
                    trailColor = Color.valueOf("ff8a96");
                    hitEffect = Fx.hitBulletBig;
                    shootEffect = Fx.shootBig;
                    smokeEffect = Fx.shootBigSmoke2;
                }};
            }});

            weapons.add(new Weapon("mirror-world-ark-artillery") {{
                reload = 70f;
                x = 14f;
                y = 0f;
                rotate = true;
                recoil = 3f;
                recoilTime = 30f;
                shoot.firstShotDelay = 20f;
                bullet = new BasicBulletType(2.8f, 120f) {{
                    width = 12f;
                    height = 16f;
                    lifetime = 70f;
                    backColor = Color.valueOf("4a0c14");
                    frontColor = Color.valueOf("ff8a96");
                    trailEffect = Fx.none;
                    trailLength = 18;
                    trailWidth = 3.2f;
                    trailColor = Color.valueOf("ff8a96");
                    hitEffect = Fx.none;
                    despawnEffect = Fx.none;
                    shootEffect = Fx.shootBig;
                    smokeEffect = Fx.shootBigSmoke2;
                    splashDamage = 50f;
                    splashDamageRadius = 40f;
                    collidesAir = true;
                    collidesGround = true;
                }};
            }});

            weapons.add(new Weapon("mirror-world-ark-flak") {{
                reload = 12f;
                x = 6f;
                y = 8f;
                mirror = true;
                rotate = true;
                baseRotation = 90f;
                ejectEffect = Fx.casing1;
                bullet = new BasicBulletType(4f, 12f) {{
                    width = 6f;
                    height = 8f;
                    lifetime = 28f;
                    splashDamage = 20f;
                    splashDamageRadius = 22f;
                    backColor = Color.valueOf("4a0c14");
                    frontColor = Color.valueOf("ffb0b8");
                    hitEffect = Fx.none;
                    despawnEffect = Fx.none;
                    shootEffect = Fx.none;
                }};
            }});

            deathExplosionEffect = Fx.titanExplosion;
            deathSound = Sounds.explosion;
            alwaysUnlocked = false;
        }};

        /* ============================================================
         *  废土单位：金属 + 锈色 + 星战式琥珀色弹道
         * ============================================================ */

        // 锈猎犬：廉价快速的地面掠袭单位，成群撕咬。
        rusthound = new UnitType("rusthound") {{
            constructor = MechUnit::create;
            health = 150f;
            speed = 3.4f;
            hitSize = 8f;
            armor = 0f;
            rotateSpeed = 9f;
            mineTier = 1;
            mineSpeed = 2f;

            weapons.add(new Weapon("mirror-world-rusthound-bolt") {{
                reload = 16f;
                x = 4f;
                y = 1f;
                ejectEffect = Fx.casing1;
                bullet = new BasicBulletType(5.4f, 10f) {{
                    width = 4.5f;
                    height = 7f;
                    lifetime = 16f;
                    backColor = Color.valueOf("ff9a3c");
                    frontColor = Color.valueOf("ffd8a0");
                    hitEffect = MrFx.rustSparks;
                    shootEffect = MrFx.blasterBolt;
                    smokeEffect = Fx.shootSmallSmoke;
                }};
            }});

            alwaysUnlocked = false;
        }};

        // 沙丘行者：重型步行炮台单位，超视距攻城。
        duneWalker = new UnitType("dune-walker") {{
            constructor = MechUnit::create;
            health = 950f;
            speed = 1.05f;
            hitSize = 14f;
            armor = 3f;
            rotateSpeed = 2.4f;
            mineTier = 2;
            mineSpeed = 1.4f;
            itemCapacity = 40;

            weapons.add(new Weapon("mirror-world-dunewalker-mortar") {{
                reload = 95f;
                x = 0f;
                y = 2f;
                recoil = 3f;
                shake = 0.8f;
                ejectEffect = Fx.casing1;
                bullet = new ArtilleryBulletType(2.0f, 58f) {{
                    width = 11f;
                    height = 15f;
                    lifetime = 110f;
                    splashDamage = 46f;
                    splashDamageRadius = 32f;
                    backColor = Color.valueOf("b09060");
                    frontColor = Color.valueOf("ffd8a0");
                    trailEffect = MrFx.wasteTrail;
                    trailLength = 12;
                    trailWidth = 2.8f;
                    hitEffect = MrFx.metalImpact;
                    despawnEffect = MrFx.metalImpact;
                    shootEffect = MrFx.blasterBolt;
                    smokeEffect = Fx.shootBigSmoke2;
                    collidesGround = true;
                }};
            }});

            weapons.add(new Weapon("mirror-world-dunewalker-gun") {{
                reload = 28f;
                x = 7f;
                y = 5f;
                mirror = true;
                ejectEffect = Fx.casing1;
                bullet = new BasicBulletType(4.6f, 14f) {{
                    width = 5f;
                    height = 8f;
                    lifetime = 22f;
                    backColor = Color.valueOf("ff9a3c");
                    frontColor = Color.valueOf("ffd8a0");
                    hitEffect = MrFx.rustSparks;
                    shootEffect = MrFx.blasterBolt;
                }};
            }});

            deathExplosionEffect = Fx.dynamicExplosion;
            deathSound = Sounds.explosion;
            alwaysUnlocked = false;
        }};

        // 灰烬蝇：快速空中掠袭单位，琥珀色高速弹幕。
        cinderfly = new UnitType("cinderfly") {{
            constructor = UnitEntity::create;
            health = 230f;
            speed = 3.0f;
            hitSize = 10f;
            flying = true;
            lowAltitude = true;
            rotateSpeed = 8f;
            baseRotateSpeed = 8f;
            engineOffset = 10f;
            engineSize = 2.4f;
            engineColor = Color.valueOf("ff9a3c");

            weapons.add(new Weapon("mirror-world-cinderfly-dual") {{
                reload = 14f;
                x = 6f;
                y = 0f;
                ejectEffect = Fx.casing1;
                bullet = new BasicBulletType(5.8f, 12f) {{
                    width = 4.5f;
                    height = 8f;
                    lifetime = 20f;
                    backColor = Color.valueOf("ff9a3c");
                    frontColor = Color.valueOf("ffd8a0");
                    hitEffect = MrFx.rustSparks;
                    shootEffect = MrFx.blasterBolt;
                    smokeEffect = Fx.shootSmallSmoke;
                    collidesAir = true;
                    collidesGround = true;
                }};
            }});

            weapons.add(new Weapon("mirror-world-cinderfly-pod") {{
                reload = 55f;
                x = 0f;
                y = -3f;
                bullet = new BasicBulletType(4.2f, 18f) {{
                    splashDamage = 14f;
                    splashDamageRadius = 16f;
                    width = 6f;
                    height = 9f;
                    lifetime = 34f;
                    backColor = Color.valueOf("b09060");
                    frontColor = Color.valueOf("ffd8a0");
                    hitEffect = MrFx.metalImpact;
                    shootEffect = MrFx.blasterBolt;
                    collidesAir = true;
                    collidesGround = true;
                }};
            }});

            trailLength = 12;
            trailColor = Color.valueOf("ff9a3c").a(0.5f);
            deathExplosionEffect = Fx.dynamicExplosion;
            deathSound = Sounds.explosion;
            alwaysUnlocked = false;
        }};
    }
}