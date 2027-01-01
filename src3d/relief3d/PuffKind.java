package relief3d;

import arc.struct.*;
import arc.util.*;
import mindustry.content.*;
import mindustry.entities.*;
import mindustry.entities.effect.*;

/** 게임의 이펙트를 연기, 증기, 먼지, 폭발 연기, 꼬리 연기, 불, 불에서 연기로 식는 것, 불똥으로 나눈 표. 여기에 없는 이펙트(총알, 레이저, 표시선, 물방울, 충격파 고리 등)는 예전처럼 평면으로 그린다.
 *  게임은 위에서 본 자리만 정해 주므로 높이는 여기서 정한다. 단위: 거리 8이 한 칸, 시간 1/60초 */
public enum PuffKind{
    //    오르는 빠르기, 다 올랐을 때 높이, 가운데서 멀어진 만큼 솟는 비율, 튀었다 가라앉는 높이, 짙기, 달아오른 정도(-1이면 색이 선명한 만큼)
    smoke(0.11f, 11f, 0.10f, 0.0f, 3.3f, 0f),
    steam(0.14f, 13f, 0.10f, 0.0f, 1.7f, 0f),
    dust( 0.02f,  3f, 0.08f, 1.6f, 2.6f, 0f),
    blast(0.05f, 10f, 0.55f, 0.0f, 3.6f, 0f),
    trail(0.03f,  4f, 0.10f, 0.0f, 2.6f, 0f),
    fire( 0.00f,  1f, 0.00f, 0.0f, 4.0f, 1f), //높이는 lick이 정한다
    hot(  0.08f,  8f, 0.25f, 0.0f, 3.2f, -1f),
    spark(0.05f, 10f, 0.55f, 0.0f, 1.0f, 1f);

    final float speed, limit, fan, pop, dense, heat;
    PuffKind(float speed, float limit, float fan, float pop, float dense, float heat){ this.speed = speed; this.limit = limit; this.fan = fan; this.pop = pop; this.dense = dense; this.heat = heat; }

    /** 바닥에서 떠오른 높이. t: 지난 시간, fin: 수명 가운데 지난 비율, d: 이펙트 가운데서 떨어진 거리, h: 입자마다 다른 값(0~1) */
    float rise(float t, float fin, float d, float h){ return limit * (1f - (float)Math.exp(-speed * t / limit)) * (0.55f + 0.9f * h) + d * fan * (0.3f + 1.4f * h) + pop * 4f * fin * (1f - fin) * (0.4f + 1.2f * h); }

    /** 불꽃 한 가닥의 밑동이 떠오른 높이. 어릴 때는 바닥에 붙어 있다가 늙을수록 빨리 오른다. fin: 나이(0~1) */
    static float lick(float fin){ return 9f * (float)Math.pow(fin, 1.7); }

    private static final ObjectMap<Effect, PuffKind> of = new ObjectMap<>(); private static final ObjectSet<Effect> shots = new ObjectSet<>();
    private static void put(PuffKind k, String names){
        for(String n : names.split("\\s+")) try{ Effect e = (Effect)Fx.class.getField(n).get(null); of.put(e, k); if(n.startsWith("shoot")) shots.add(e); }catch(ReflectiveOperationException e){ Log.debug("Relief 3D: 이펙트 @ 없음", n); } //게임 버전에 없는 이름은 건너뛴다
    }
    /** 이펙트의 종류. 연기나 불이 아니면 null */
    static PuffKind of(Effect e){
        if(of.isEmpty()) fill(); PuffKind k = of.get(e); if(k != null) return k; if(e instanceof ExplosionEffect) return blast; if(e instanceof ParticleEffect p && !p.line && "circle".equals(p.region)) return hot; return null;
    }
    /** 포구에서 나오는 이펙트인지 */
    static boolean shot(Effect e){ return shots.contains(e); }
    /** 입자가 가운데서 곧게 뻗지 않고 옆으로 밀려 있어 방향이 조금씩 바뀌는 이펙트인지 */
    static boolean stray(Effect e){ return e == Fx.shootSmokeMissile || e == Fx.shootSmokeMissileColor; }
    private static void fill(){
        put(smoke, "smoke fallSmoke magmasmoke smeltsmoke coalSmeltsmoke formsmoke plasticburn conveyorPoof fuelburn reactorsmoke heatReactorSmoke neoplasiaSmoke producesmoke fireSmoke fireballsmoke smokeCloud smokeAoeCloud smokePuff rocketSmoke rocketSmokeLarge shootSmokeTitan shootSmokeMissile shootSmokeMissileColor shootSmokeSquare shootSmokeSquareSparse shootSmokeSquareBig");
        put(steam, "steam ventSteam drillSteam turbinegenerate steamCoolSmoke vapor vaporSmall fluxVapor corrosionVapor");
        put(dust, "pulverize pulverizeRed pulverizeSmall pulverizeMedium mine mineSmall mineBig mineHuge mineImpact mineWallSmall unitMine breakProp unitDrop unitLand unitLandSmall unitDust crawlDust coreLandDust podLandDust");
        put(blast, "explosion dynamicExplosion reactorExplosion impactReactorExplosion blockExplosionSmoke blastsmoke flakExplosion flakExplosionBig plasticExplosion plasticExplosionFlak blastExplosion sapExplosion massiveExplosion titanSmoke titanSmokeSmall titanSmokeLarge neoplasmSplat greenCloud");
        put(trail, "missileTrail missileTrailShort missileTrailSmoke missileTrailSmokeSmall artilleryTrail artilleryTrailSmoke bulletSparkSmokeTrailSmall colorTrail shootSmokeSmite"); //shootSmokeSmite: 포구에서 앞으로 길게 뻗는 줄기라 거의 눕힌다
        put(fire, "fire fireHit burning ballfire incendTrail melting");
        put(hot, "generatespark redgeneratespark incinerateSlag coreBurn lava surgeCruciSmoke shootSmallSmoke shootBigSmoke shootBigSmoke2 shootSmokeDisperse shootSmallFlame shootPyraFlame");
        put(spark, "hitBulletSmall hitBulletColor hitBulletBig hitFuse hitFlameSmall despawn sparkExplosion titanExplosion titanExplosionSmall titanExplosionLarge coreExplosion launchPod colorSpark colorSparkBig circleColorSpark randLifeSpark sparkShoot shootSmall shootSmallColor shootBig shootBig2 shootBigColor shootTitan shootScepterSecondary");
    }
}
