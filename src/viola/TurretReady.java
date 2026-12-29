package viola;

import mindustry.ctype.UnlockableContent;
import mindustry.entities.bullet.BulletType;
import mindustry.gen.Building;
import mindustry.gen.Unit;
import mindustry.type.Liquid;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.defense.turrets.BaseTurret.BaseTurretBuild;
import mindustry.world.blocks.defense.turrets.Turret.TurretBuild;
import mindustry.world.consumers.ConsumeLiquidFilter;
import viola.DangerMap.Zone;

/** Cache readiness per HUD refresh. Never ask a turret to swap or consume ammo. */
final class TurretReady {
    final BaseTurretBuild build;
    Zone zone;
    TurretKind kind;
    boolean air,ground;
    private long checked=Long.MIN_VALUE;
    private boolean ready,blocks;

    TurretReady(BaseTurretBuild build,Zone zone){this.build=build;this.zone=zone;}

    // Mirror TurretBuild.hasAmmo without its swap. getAmmoContent alone sees only the top.
    private static Turret.AmmoEntry itemEntry(TurretBuild b,Turret t){
        if(b.ammo.isEmpty())return null;
        var top=b.ammo.peek();
        if(top.amount<t.ammoPerShot){
            for(int i=0;i<b.ammo.size-1;i++){
                var entry=b.ammo.get(i);
                if(entry.amount>=t.ammoPerShot)return entry;
            }
        }
        return top;
    }
    static BulletType ammo(TurretBuild b,Turret t){
        if(!(t instanceof ItemTurret))return BattleFireDamage.ammo(b,t);
        var entry=itemEntry(b,t);
        return entry!=null&&(entry.amount>=t.ammoPerShot||b.cheating())?entry.type():null;
    }
    private UnlockableContent mainAmmo(){
        if(!(build instanceof TurretBuild gun))return null;
        if(build.block instanceof ItemTurret t){
            var entry=itemEntry(gun,t);
            return entry instanceof ItemTurret.ItemEntry item&&item.amount>0?item.item:null;
        }
        var content=gun.getAmmoContent();
        if(build.block instanceof PayloadAmmoTurret)return content;
        if(!(content instanceof Liquid liquid))return null;
        if(build.block instanceof LiquidTurret t)return t.ammoTypes.containsKey(liquid)?liquid:null;
        return build.block instanceof ContinuousLiquidTurret t&&t.ammoTypes.containsKey(liquid)?liquid:null;
    }
    void updateKind(){
        if(build.team!=zone.team()||!build.isValid()){kind=null;return;}
        var content=mainAmmo();
        if(kind==null||kind.block()!=build.block||kind.ammo()!=content)kind=new TurretKind(build.block,content);
    }
    boolean available(long refresh){
        if(checked!=refresh){checked=refresh;ready=sample();}
        return ready;
    }
    private boolean sample(){
        var b=build;
        if(b.team!=zone.team()||!b.isValid()||!b.enabled||b.activationTimer>0||!(b.timeScale()>0))return false;
        // Fully loaded idle guns stop consuming. Use the stored potential and power status,
        // never poll a power graph or run a consumption callback from the draw loop.
        float efficiency=b.efficiency>0?b.efficiency:b.potentialEfficiency;
        if(!(efficiency>0)||b.block.consPower!=null&&(b.power==null||!(b.power.status>0)))return false;
        if(b.block instanceof TractorBeamTurret t){
            air=t.targetAir;ground=t.targetGround;
            return efficiency>.02f&&t.damage>0;
        }
        if(!(b instanceof TurretBuild gun)||!(b.block instanceof Turret t)){
            // Point defense remains available in the manual all-types view only.
            return b.block instanceof PointDefenseTurret;
        }
        // Explicit logic cease-fire lasts until the next shoot command or timeout.
        // TurretBuild gives player control and alwaysShooting priority over logic.
        if(gun.logicControlled()&&!gun.logicShooting&&!t.alwaysShooting&&!gun.controlled())return false;
        if(t.heatRequirement>0&&!(gun.heatReq>0)&&!b.cheating())return false;
        if(gun instanceof LaserTurret.LaserTurretBuild laser&&t.coolant!=null
            &&laser.reloadCounter>0&&laser.bullets.isEmpty()){
            // Only this countdown stalls without coolant. A charged laser can still fire.
            if(b.liquids==null)return false;
            var liquid=t.coolant instanceof ConsumeLiquidFilter filter?filter.getConsumed(b):b.liquids.current();
            if(liquid==null||!t.coolant.consumes(liquid)||!(b.liquids.get(liquid)>0))return false;
        }
        var p=ammo(gun,t);
        if(p==null)return false;
        air=t.targetAir&&p.collidesAir;
        ground=t.targetGround&&p.collidesGround;
        blocks=ground&&t.targetBlocks&&p.targetBlocks;
        float radius=t.range+p.rangeChange,min=Math.max(0,t.minRange+p.minRangeChange);
        if(!(radius>min&&Float.isFinite(radius)))return false;
        if(zone.radius()!=radius||zone.min()!=min)
            zone=new Zone(b.team,b.x,b.y,radius,false,blocks,t.targetUnderBlocks,min);
        return air||ground;
    }
    boolean hits(Unit u){
        if(!u.targetable(zone.team())||!u.hittable())return false;
        // TurretBuild.findEnemy treats a boosting unit as airborne as soon as it
        // leaves the ground. Tractor beams explicitly use checkTarget instead.
        if(build.block instanceof Turret t)
            return (u.isGrounded()?ground:air)&&(t.unitFilter==null||t.unitFilter.get(u));
        return u.checkTarget(air,ground);
    }
    boolean hits(Building target){
        return blocks&&build.block instanceof Turret t&&(t.targetUnderBlocks||!target.block.underBullets)
            &&(t.buildingFilter==null||t.buildingFilter.get(target));
    }
}
