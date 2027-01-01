package relief3d;

import arc.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.*;
import mindustry.game.*;
import mindustry.gen.*;
import mindustry.input.*;
import mindustry.world.blocks.defense.turrets.*;

import static mindustry.Vars.*;

/** 화면이 돌아가 있어도 W가 화면 위쪽이 되고, 기울어 있어도 유닛이 가리킨 땅을 향하게 한 입력 처리기. 나머지는 바닐라와 같다. */
public class Input3D extends DesktopInput{
    final Cam3D cam;
    private final Vec2 move = new Vec2(), aim = new Vec2(), low = new Vec2(), high = new Vec2(), at = new Vec2(), was = new Vec2();
    private long pickHold, pickTap, dropHold, dropTap;

    public Input3D(Cam3D cam){ this.cam = cam; }

    /** PC에서 쓰는 것. 휴대폰용 게임은 빌드하면서 이 메서드들을 고쳐 쓸 수 없게 묶을 수 있으므로, 휴대폰에서 읽지 않는 클래스에 따로 둔다. */
    static class Mouse extends Input3D{
        Mouse(Cam3D cam){ super(cam); }
        @Override public Unit selectedUnit(){ Unit u = cam.flying(6f, q -> q.team == player.team() && q.isAI() && q.playerControllable()); return u != null ? u : super.selectedUnit(); }
        @Override public Unit selectedCommandUnit(float x, float y){ Unit u = cam.flying(4f, q -> q.team == player.team() && q.isCommandable()); return u != null ? u : super.selectedCommandUnit(x, y); }
        @Override public Unit selectedEnemyUnit(float x, float y){ Unit u = cam.flying(4f, q -> q.team != player.team() && !q.inFogTo(player.team())); return u != null ? u : super.selectedEnemyUnit(x, y); }
    }

    /** 유닛을 따라가지 않을 때(멈춤, 죽음, 카메라 분리, 화면 밀기) 게임은 카메라를 땅의 방향으로 민다. 화면이 돌아가 있으면 그만큼 돌린다. */
    @Override public void update(){
        was.set(cam.position); super.update(); if(!cam.on || cam.fly || cam.yaw == 0f || locked() || ui.chatfrag.shown() || Core.scene.hasField() || Core.scene.hasDialog() || !(panning || player.dead() || state.isPaused() || Core.settings.getBool("detach-camera"))) return;
        move.set(cam.position).sub(was); if(move.len() <= (Core.input.keyDown(Binding.boost) ? panBoostSpeed : panSpeed) * Time.delta * 2.5f) cam.position.set(was).add(move.rotate(-cam.yaw)); //그보다 멀리 옮긴 것은 부대나 핑으로 건너뛴 것이다
    }

    /** 겨누는 땅 위의 자리. 마우스가 떠 있는 적의 모습 위나 앞질러 쏠 만한 둘레에 있으면 그 뒤로 비치는 땅이 아니라 적이 나는 높이에서 가리킨 자리다. 공중을 쏘지 못하는 유닛과 포탑은 늘 땅을 겨눈다. */
    private void aim(Unit unit){
        aim.set(Core.input.mouseWorld()); Scene scene = Relief3D.self.scene; var turret = unit instanceof BlockUnitc b && b.tile() instanceof Turret.TurretBuild t ? t : null;
        if(scene.sprites.on || !unit.type.targetAir || turret != null && !((Turret)turret.block).targetAir) return;
        float shot = 0f, range = turret != null ? turret.range() : unit.type.maxRange; //shot: 가장 느린 총알의 빠르기. 광선뿐이면 0이고 앞지를 일이 없다
        if(turret != null){ if(turret.peekAmmo() != null) shot = turret.peekAmmo().speed; }else for(var w : unit.type.weapons) if(w.bullet.speed > 0.01f) shot = shot == 0f ? w.bullet.speed : Math.min(shot, w.bullet.speed);
        Building under = world.buildWorld(aim.x, aim.y); float gx = aim.x, gy = aim.y, best = under != null && under.team != player.team() && under.team != Team.derelict ? 1f : 2f, thick = 2.4f * scene.hs; //best: 1보다 작으면 모습 위, 2보다 작으면 둘레. thick: 유닛의 몸통 두께
        for(Unit u : Groups.unit){
            float z = u.elevation * scene.flyZ; if(u.team == player.team() || !u.targetable(player.team()) || u.inFogTo(player.team()) || !cam.under(z, low) || !cam.under(z + thick, high)) continue;
            Intersector.nearestSegmentPoint(low.x, low.y, high.x, high.y, u.x, u.y, at); float r = Math.max(u.hitSize, u.type.region.width * u.type.region.scl()) / 2f, d = at.dst(u), away = unit.dst(u);
            float lead = u.isFlying() && shot > 0.01f && away < range * 1.5f ? u.vel.len() * away / shot : 0f, rank = d < r ? d / r : lead > 0f ? 1f + (d - r) / lead : 2f; if(rank >= best) continue;
            best = rank; if(!u.isFlying()) aim.set(gx, gy); else if(d < r && lead < r) aim.set(u); else if(cam.under(z + thick / 2f, at)) aim.set(at); //지상의 적 위에서는 가리킨 땅 그대로, 앞지를 때는 몸통 한가운데 높이에서 읽는다
        }
    }

    @Override protected void updateMovement(Unit unit){
        if(!cam.on){ super.updateMovement(unit); return; }
        aim(unit); boolean boosted = unit instanceof Mechc && unit.isFlying();
        float speed = unit.speed();
        if(cam.fly){
            move.setZero(); unit.vel.approachDelta(Vec2.ZERO, unit.speed() * unit.type.accel / 2f);
        }else if(Core.settings.getBool("detach-camera")){ //게임 설정: 유닛이 카메라를 따라간다
            move.set(cam.position).sub(player).limit(speed);
            if(player.within(cam.position, 15f)){ move.setZero(); unit.vel.approachDelta(Vec2.ZERO, unit.speed() * unit.type.accel / 2f); }
        }else{
            move.set(Core.input.axis(Binding.moveX), Core.input.axis(Binding.moveY)).nor().rotate(-cam.yaw).scl(speed);
            if(Core.input.keyDown(Binding.mouseMove)) move.add(Core.input.mouseWorld().sub(player).scl(1f / 25f * speed)).limit(speed);
        }
        if(unit.type.omniMovement && player.shooting && unit.type.hasWeapons() && unit.type.faceTarget && !boosted) unit.lookAt(unit.angleTo(aim)); //게임이 쓰는 Angles.mouseAngle은 화면에서 잰 각도라 땅 위의 각도와 어긋나고, 몸이 조준점을 향하지 않으면 무기가 나가지 않는다
        else unit.lookAt(unit.prefRotation());
        unit.movePref(move);
        unit.aim(aim.x, aim.y, true);
        unit.controlWeapons(true, player.shooting && !boosted);
        player.boosting = !cam.fly && Core.input.keyDown(Binding.boost);
        player.mouseX = unit.aimX(); player.mouseY = unit.aimY();
        if(unit instanceof Payloadc){
            if(Core.input.keyTap(Binding.pickupCargo)){ tryPickupPayload(); pickTap = Time.millis(); }
            if(Core.input.keyDown(Binding.pickupCargo) && Time.timeSinceMillis(pickHold) > 20 && Time.timeSinceMillis(pickTap) > 200){ tryPickupPayload(); pickHold = Time.millis(); }
            if(Core.input.keyTap(Binding.dropCargo)){ tryDropPayload(); dropTap = Time.millis(); }
            if(Core.input.keyDown(Binding.dropCargo) && Time.timeSinceMillis(dropHold) > 20 && Time.timeSinceMillis(dropTap) > 200){ tryDropPayload(); dropHold = Time.millis(); }
        }
    }
}
