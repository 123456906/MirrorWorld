package relief3d;

import arc.graphics.*;
import arc.struct.*;
import mindustry.content.*;
import mindustry.entities.bullet.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.defense.turrets.*;

import static mindustry.Vars.*;

/** 총알의 재료와 쓰임에 맞는 차림. 재료는 포탑의 탄약표에서, 쓰임은 게임의 값(폭발, 관통, 유도, 번개, 회복, 흡수, 밀치기)에서 읽는다. 파편은 어미 탄의 재료를 물려받는다. 표에 없는 유닛과 다른 모드의 총알도 성질로 정해진다 */
final class Kit{
    //재질(bolt.frag와 같은 번호)
    static final int jacket = 0, graphite = 1, silicon = 2, thorium = 3, pyratite = 4, blast = 5, plastanium = 6, glass = 7, scrap = 8, surge = 9, hard = 10, energy = 11, oxide = 12, sap = 13, water = 14, slag = 15, cryo = 16, oil = 17;
    int mat; boolean shell; float glow, tracer, flame, smoke, arc, shock, motes, beacon; //달아오름, 예광 꼬리, 불꼬리, 연기 꼬리, 감기는 전기, 공기를 가르는 충격, 떠도는 알갱이, 깜박이는 신호
    Kit(int mat, float glow){ this.mat = mat; this.glow = glow; }

    private static ObjectMap<BulletType, Kit> all;
    static Kit of(BulletType t){ if(all == null) fill(); Kit k = all.get(t); if(k == null) put(t, k = trait(t, -1)); return k; }
    /** 빛나지 않는 꼬리(흑연, 산화물)의 색과 굵기. 총알이 사라진 뒤에 남는 꼬리 효과에는 이 둘밖에 적혀 있지 않다 */
    private static final ObjectSet<String> matte = new ObjectSet<>();
    static boolean dull(Color c, float width){ return matte.contains(c.rgba() + " " + width); }
    private static void put(BulletType t, Kit k){ all.put(t, k); if(t.trailLength > 0 && (k.mat == oxide || k.mat == graphite)) matte.add(t.trailColor.rgba() + " " + t.trailWidth); }

    private static void fill(){
        all = new ObjectMap<>();
        for(Block b : content.blocks()){
            if(b instanceof ItemTurret t) for(var e : t.ammoTypes) mark(e.value, item(e.key)); if(b instanceof LiquidTurret t) for(var e : t.ammoTypes) mark(e.value, liquid(e.key));
        }
        for(UnitType u : new UnitType[]{UnitTypes.stell, UnitTypes.precept, UnitTypes.vanquish, UnitTypes.conquer}) for(Weapon w : u.weapons) mark(w.bullet, hard); //에르키아 전차의 철갑탄
    }
    private static void mark(BulletType t, int mat){ if(t == null || all.containsKey(t)) return; Kit k = trait(t, mat); put(t, k); mark(t.fragBullet, k.mat); mark(t.intervalBullet, k.mat); for(BulletType s : t.spawnBullets) mark(s, k.mat); if(t.spawnUnit != null) for(Weapon w : t.spawnUnit.weapons) mark(w.bullet, k.mat); } //함께 쏘는 탄과, 유닛으로 날아가는 미사일의 폭발과 파편까지

    private static int item(Item i){
        return i == Items.graphite || i == Items.coal ? graphite : i == Items.silicon ? silicon : i == Items.thorium ? thorium : i == Items.pyratite ? pyratite : i == Items.blastCompound ? blast : i == Items.plastanium ? plastanium : i == Items.metaglass ? glass : i == Items.scrap ? scrap : i == Items.surgeAlloy ? surge : i == Items.beryllium || i == Items.tungsten || i == Items.carbide || i == Items.titanium ? hard : i == Items.oxide ? oxide : i == Items.phaseFabric ? energy : i == Items.copper || i == Items.lead ? jacket : -1;
    }
    private static int liquid(Liquid l){ return l == Liquids.slag || l.temperature > 0.7f ? slag : l == Liquids.cryofluid || l.temperature < 0.3f ? cryo : l == Liquids.oil || l.viscosity > 0.7f ? oil : water; }

    /** 성질에서 차림을 정한다. mat: 탄약표에서 읽은 재질, 모르면 -1 */
    private static Kit trait(BulletType t, int mat){
        if(t instanceof LiquidBulletType l){ int m = mat >= 0 ? mat : l.liquid == null ? water : liquid(l.liquid); Kit k = new Kit(m, m == slag ? 1f : 0f); k.smoke = m == cryo ? 0.5f : 0f; return k; }
        if(t instanceof MassDriverBolt){ Kit k = new Kit(hard, 0.3f); k.shell = true; k.arc = 0.6f; k.tracer = 0.65f; return k; } //전자기로 쏘아 보내는 화물
        if(mat >= water) mat = mat == slag ? pyratite : -1; //액체 포탑이 쏘는 보통 총알(다른 모드)
        boolean bomb = t instanceof BombBulletType || t instanceof BasicBulletType && t.speed == 0f && !t.collides && t.splashDamage > 0f, heal = t.healPercent > 0f || t.healAmount > 0f || t.fragBullet != null && t.fragBullet.healPercent > 0f, shell = t instanceof ArtilleryBulletType || bomb || t.scaleLife, missile = t instanceof MissileBulletType, sapped = t.status == StatusEffects.sapped, volt = t.lightning > 0 || t.status == StatusEffects.shocked || t.status == StatusEffects.electrified || t.intervalBullet instanceof LightningBulletType, orb = t instanceof BasicBulletType b && b.sprite != null && (b.sprite.contains("orb") || b.sprite.contains("circle"));
        if(mat < 0) mat = bomb ? blast : sapped ? sap : heal || orb || t instanceof LaserBoltBulletType || t instanceof EmpBulletType || t.trailLength > 0 && t instanceof BasicBulletType b && b.frontColor.r > 0.99f && b.frontColor.b > 0.9f ? energy : t.makeFire || t.incendAmount > 0 || t.status == StatusEffects.burning ? pyratite : t.status == StatusEffects.blasted ? blast : jacket;
        else if(orb) mat = energy; //쏘아 낸 빛 덩이는 탄약의 재료가 남지 않는다
        Kit k = new Kit(mat, new float[]{0.35f, 0f, 0.15f, 0.5f, 0.85f, 0.55f, 0.2f, 0.15f, 0.05f, 0.5f, 0.3f, 1f, 0.05f, 0.35f}[mat]); k.shell = shell || t instanceof FlakBulletType; boolean fast = t.speed >= 6.5f, small = t.speed > 1f && !shell && !missile;
        k.tracer = !small || mat == glass || mat == scrap || mat == plastanium && !(t instanceof FlakBulletType) ? 0f : mat == graphite || mat == oxide ? 0.3f : mat == silicon ? 0.4f : mat == pyratite ? 0f : 0.65f; k.flame = mat == pyratite ? 1f : missile ? 0.8f : 0f; k.smoke = mat == oxide ? 0.8f : shell && mat != energy && mat != sap && t.speed > 1f ? 0.45f : 0f;
        k.arc = volt ? sapped ? 0.35f : 1f : mat == surge ? 0.6f : 0f; if(t.knockback >= 2.5f && small) k.glow = Math.max(k.glow, 0.25f); k.shock = t.knockback >= 2.5f && small ? 1f : fast && small && mat != energy && (mat == hard || t.pierce) ? t.damage > 200f || t.pierceCap > 2 ? 1f : 0.7f : 0f; k.motes = heal ? 1f : mat == thorium ? 0.8f : 0f;
        k.beacon = t.homingPower > 0f && mat == silicon ? 1f : bomb || missile && mat != energy ? 0.7f : 0f; return k;
    }
}
