package viola;

import mindustry.entities.Damage;
import mindustry.entities.bullet.*;
import mindustry.entities.pattern.*;
import mindustry.gen.Building;
import mindustry.gen.Unit;
import mindustry.type.Weapon;
import mindustry.type.weapons.*;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.defense.turrets.BaseTurret.BaseTurretBuild;
import mindustry.world.blocks.defense.turrets.TractorBeamTurret.TractorBeamBuild;
import mindustry.world.blocks.defense.turrets.Turret.TurretBuild;
import mindustry.world.consumers.ConsumeLiquidFilter;
import static mindustry.Vars.state;

/** Sustained, single-target HP/s at nominal 60 ticks/s. Not an aim or supply simulation. */
final class BattleFireDamage {
    private static float positive(float v){return v>0&&Float.isFinite(v)?v:0;}
    private static float armor(Unit u){return u.armorOverride>=0?u.armorOverride:u.armor;}
    private static float health(Unit u){return u.healthMultiplier*state.rules.unitHealth(u.team);}

    // TurretBuild.hasAmmo() can swap the last two entries. Mirror that choice locally;
    // never call hasAmmo/useAmmo, Consume.update, a shoot callback or a weapon's update.
    static BulletType ammo(TurretBuild b,Turret t){
        if(t instanceof ItemTurret){
            int n=b.ammo.size;
            if(n==0)return null;
            var entry=b.ammo.get(n-1);
            if(entry.amount<t.ammoPerShot&&n>1&&b.ammo.get(n-2).amount>=t.ammoPerShot)entry=b.ammo.get(n-2);
            return entry.amount>=t.ammoPerShot||b.cheating()?entry.type():null;
        }
        if(t instanceof LiquidTurret l){
            if(b.liquids==null)return null;
            var p=l.ammoTypes.get(b.liquids.current());
            return p!=null&&b.liquids.currentAmount()>=1f/p.ammoMultiplier?p:null;
        }
        if(t instanceof ContinuousLiquidTurret l&&b instanceof ContinuousLiquidTurret.ContinuousLiquidTurretBuild beam){
            // ContinuousLiquidTurret uses a 4-tick ignition threshold and a 1-tick cutoff.
            // In the hysteresis band count only an already active, matching beam.
            if(b.liquids==null||b.liquids.currentAmount()<l.liquidConsumed*(beam.bullets.any()?1:4))return null;
            return beam.hasCorrectAmmo()?l.ammoTypes.get(b.liquids.current()):null;
        }
        if(t instanceof PowerTurret power)return power.shootType;
        if(t instanceof ContinuousTurret beam)return beam.shootType;
        if(t instanceof PayloadAmmoTurret p&&b instanceof PayloadAmmoTurret.PayloadTurretBuild payload){
            var key=payload.currentAmmo();return key==null?null:p.ammoTypes.get(key);
        }
        return null;
    }
    private static float cooling(TurretBuild b,Turret t,float rate){
        if(t.coolant==null||b.liquids==null)return 0;
        var liquid=t.coolant instanceof ConsumeLiquidFilter filter?filter.getConsumed(b):b.liquids.current();
        if(liquid==null||!t.coolant.consumes(liquid))return 0;
        // ReloadTurret adds (amount * coolant efficiency * heat capacity * coolantMultiplier)
        // to its base rate. LaserTurret instead subtracts only coolant from its countdown.
        float amount=Math.min(t.coolant.amount,b.liquids.get(liquid)/(t instanceof LaserTurret?1:rate));
        return positive(amount*liquid.heatCapacity*t.coolantMultiplier);
    }
    static float turret(BaseTurretBuild b,Unit target){
        if(!b.enabled||b.activationTimer>0)return 0;
        // A fully loaded idle turret often has efficiency == 0 but can start immediately.
        float efficiency=b.efficiency>0?b.efficiency:b.potentialEfficiency,scale=b.timeScale();
        if(b.efficiency<=0&&b instanceof TurretBuild tb&&b.block instanceof Turret t&&t.heatRequirement>0){
            efficiency*=Math.min(t.maxHeatEfficiency,Math.max(tb.heatReq/t.heatRequirement,b.cheating()?1:0));
        }
        if(!(efficiency>0&&scale>0)||b.block.consPower!=null&&(b.power==null||b.power.status<=0))return 0;
        float mult=state.rules.blockDamage(b.team),hp=health(target);
        if(b instanceof TractorBeamBuild beam&&b.block instanceof TractorBeamTurret t){
            // TractorBeamBuild uses damageContinuousPierce, not repeated armored bullets.
            return efficiency>.02f?positive(t.damage*60*efficiency*scale*beam.coolantMultiplier*mult/hp):0;
        }
        if(!(b instanceof TurretBuild tb)||!(b.block instanceof Turret t))return 0;
        var p=ammo(tb,t);
        if(p==null||!target.checkTarget(p.collidesAir,p.collidesGround))return 0;
        float rate=scale*efficiency,interval=interval(p),cycles;
        if(p instanceof ContinuousBulletType c&&c.timescaleDamage)mult*=scale;
        if(t instanceof ContinuousTurret beam){
            if(beam.scaleDamageEfficiency)mult*=Math.min(efficiency,1)*scale;
            if(interval<=0)return 0;
            cycles=60/interval;
        }else if(t instanceof LaserTurret laser){
            float cool=t.coolant==null?rate:scale*cooling(tb,t,scale);
            if(!(cool>0&&interval>0))return 0;
            float active=laser.shootDuration*efficiency/scale;
            cycles=60/interval*active/(active+t.reload/cool+t.shoot.firstShotDelay);
        }else{
            float speed=rate*p.reloadMultiplier*(1+cooling(tb,t,rate));
            if(!(speed>0))return 0;
            float reload=t.reload/speed,charge=t.shoot.firstShotDelay;
            float period=t.reloadWhileCharging?Math.max(reload,charge):reload+charge;
            cycles=60/Math.max(1,period);
            if(interval>0)cycles*=p.lifetime/interval;
        }
        return positive(hit(p,target,null,mult,0)*shots(t.shoot,0)*cycles/hp);
    }

    private static boolean attack(Weapon w){
        return !w.noAttack&&!w.shootOnDeath&&w.bullet!=null&&!(w instanceof PointDefenseWeapon)
            &&!(w instanceof PointDefenseBulletWeapon)&&!(w instanceof RepairBeamWeapon)
            &&!(w instanceof BuildWeapon)&&!(w instanceof MineWeapon);
    }
    private static float reach(Weapon w){return positive(w.range()+(float)Math.hypot(w.x,w.y));}
    static float reach(Unit u,boolean building){
        if(u==null||u.type==null||!u.type.canAttack||building&&!u.type.targetGround)return 0;
        var ws=u.type.weapons;float r=0;
        for(int i=0;i<ws.size;i++){
            var w=ws.get(i);
            if(!attack(w))continue;
            var p=w.bullet;
            if(building&&(!p.collidesGround||p.buildingDamageMultiplier<=0||!p.targetBlocks
                ||!(p.spawnUnit!=null||p instanceof MultiBulletType||splash(p)||direct(p,true))))continue;
            r=Math.max(r,reach(w));
        }
        return r;
    }
    static float weapons(Unit a,Unit target,Building block,float d2,float radius){
        if(a==null||a.type==null||!a.type.canAttack||!a.canShoot()||!(a.reloadMultiplier>0))return 0;
        if(target!=null){
            if(!target.checkTarget(a.type.targetAir,a.type.targetGround)||!target.targetable(a.team))return 0;
        }else if(!a.type.targetGround||block==null||block.block==null)return 0;
        float mult=a.damageMultiplier*state.rules.unitDamage(a.team),sum=0;
        // Initialized types already contain both mirrored mounts and adjusted alternating reloads.
        var ws=a.type.weapons;
        for(int i=0;i<ws.size;i++){
            var w=ws.get(i);
            if(!attack(w))continue;
            if(d2>0){float r=reach(w)+radius;if(d2>r*r)continue;}
            var p=w.bullet;
            float per=hit(p,target,block,mult,0);
            if(!(per>0))continue;
            float reload=Math.max(w.shoot.firstShotDelay,w.reload/a.reloadMultiplier);
            float interval=interval(p),cycles;
            if(interval>0){
                // A tracked beam holds its mount's reload at full until the beam has ended.
                float duty=w.alwaysContinuous?1:p.lifetime/Math.max(1,reload+(w.continuous?p.lifetime:0));
                cycles=60/interval*duty;
            }else cycles=60/Math.max(1,reload);
            sum+=positive(per*shots(w.shoot,0)*cycles);
        }
        return positive(sum/(target!=null?health(target):state.rules.blockHealth(block.team)));
    }
    private static int shots(ShootPattern s,int depth){
        if(s==null||depth>3)return 0;
        if(s instanceof ShootMulti multi){
            int total=0;
            for(var part:multi.dest)total+=shots(part,depth+1);
            return shots(multi.source,depth+1)*total;
        }
        return s instanceof ShootHelix?2*s.shots:s.shots;
    }
    private static float interval(BulletType p){
        if(p instanceof ContinuousBulletType c&&c.continuous)return positive(c.damageInterval);
        return p instanceof PointLaserBulletType laser?positive(laser.damageInterval):0;
    }
    private static boolean direct(BulletType p,boolean building){
        // Non-colliding artillery/bombs carry a nominal damage field but only splash on despawn.
        return p.damage>0&&(p.collides&&(!building||p.collidesTiles)||p instanceof LaserBulletType
            ||p instanceof ContinuousBulletType||p instanceof PointLaserBulletType||p instanceof ShrapnelBulletType
            ||p instanceof RailBulletType||p instanceof PointBulletType||p instanceof SapBulletType||p instanceof LightningBulletType);
    }
    private static boolean splash(BulletType p){return p.splashDamageRadius>0&&p.splashDamage>0;}
    private static float hit(BulletType p,Unit u,Building b,float mult,int depth){
        if(p==null||depth>3)return 0;
        if(u!=null?!u.checkTarget(p.collidesAir,p.collidesGround):!p.collidesGround||!p.targetBlocks)return 0;
        float value=0;
        if(p.spawnUnit!=null){
            // A guided missile's death payload fires once per launch, not once per death-weapon reload.
            var ws=p.spawnUnit.weapons;
            for(int i=0;i<ws.size;i++){
                var w=ws.get(i);
                if(w.shootOnDeath)value+=shots(w.shoot,0)*hit(w.bullet,u,b,mult,depth+1);
            }
        }else if(p instanceof MultiBulletType m){
            if(m.bullets!=null)for(var sub:m.bullets)value+=hit(sub,u,b,mult,depth+1);
        }else{
            if(b!=null)mult*=p.buildingDamageMultiplier;
            if(direct(p,b!=null)){
                float raw=p.damage*mult;
                if(u!=null&&p.maxDamageFraction>0)raw=Math.min(raw,u.maxHealth*p.maxDamageFraction+Math.max(0,u.shield));
                float plate=u!=null?armor(u):b.block.armor*p.blockArmorMultiplier;
                value=p.pierceArmor?raw:Damage.applyArmor(raw,plate*p.armorMultiplier);
            }
            // Damage.damage applies unit armor separately; tileDamage does not use block collision armor.
            if(splash(p))value+=u==null?p.splashDamage*mult:Damage.applyArmor(p.splashDamage*mult,armor(u)*p.armorMultiplier);
        }
        return positive(value*p.createChance);
    }
}
