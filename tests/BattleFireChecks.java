package viola;

import arc.Core;
import arc.mock.*;
import java.util.ArrayList;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.entities.*;
import mindustry.entities.bullet.*;
import mindustry.game.*;
import mindustry.gen.Building;
import mindustry.gen.Groups;
import mindustry.gen.Unit;
import mindustry.gen.UnitEntity;
import mindustry.type.UnitType;
import mindustry.world.*;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.defense.turrets.Turret.TurretBuild;
import static mindustry.Vars.*;
import static viola.BattleFire.*;

final class BattleFireChecks {
    public static void main(String[] args){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();
        Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();world.tiles=new Tiles(36,36);
        run();
        System.out.println("BattleFireChecks passed");
    }
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static void close(float actual,float expected,String message){
        check(Math.abs(actual-expected)<.001f,message+": "+actual+" vs "+expected);
    }
    static Unit unit(UnitType type,Team team){
        Unit u=new UnitEntity(){
            @Override public boolean isAdded(){return true;}
            @Override public boolean inFogTo(Team t){return state.rules.fog;}
        };
        u.type=type;u.team=team;u.armor=type.armor;u.armorOverride=-1;u.hitSize=type.hitSize;
        u.health=u.maxHealth=type.health;u.elevation=type.flying?1:0;
        u.healthMultiplier=u.damageMultiplier=u.reloadMultiplier=1;return u;
    }
    static Building build(Block t){
        var b=t.newBuilding().create(t,Team.crux);
        b.tile=new Tile(9,9);b.tile.build=b;b.x=b.y=72;b.enabled=true;b.efficiency=b.potentialEfficiency=1;
        if(b.power!=null)b.power.status=1;
        return b;
    }
    static Turret.AmmoEntry entry(BulletType p,int count){
        return new Turret.AmmoEntry(){{amount=count;}@Override public BulletType type(){return p;}};
    }
    static void run(){
        var rules=state.rules;var oldBuild=Groups.build;var oldUnit=Groups.unit;var oldFog=fogControl;
        try{
            state.rules=new Rules();Groups.build=new EntityGroup<>(Building.class,false,false);
            Groups.unit=new EntityGroup<>(Unit.class,false,false);fogControl=null;
            weapons();turrets();map();
        }finally{state.rules=rules;Groups.build=oldBuild;Groups.unit=oldUnit;fogControl=oldFog;}
    }
    static void weapons(){
        var a=unit(UnitTypes.dagger,Team.crux);var u=unit(UnitTypes.dagger,Team.sharded);
        var w=a.type.weapons.first();var p=w.bullet;
        float rate=a.type.weapons.size*w.shoot.shots*60f/w.reload;
        u.armor=99;
        close(unitDps(a,u),rate*p.damage*.1f,"per-hit armor floor, both alternating mounts");
        u.armorOverride=4;u.healthMultiplier=2;a.damageMultiplier=1.5f;a.reloadMultiplier=1.25f;
        state.rules.unitDamageMultiplier=2;state.rules.unitHealthMultiplier=1.5f;
        close(unitDps(a,u),rate*1.25f*(p.damage*3-4)/3,"status and rules before armor; health after");
        boolean pierce=p.pierceArmor;float armor=p.armorMultiplier,blockArmor=p.blockArmorMultiplier,bd=p.buildingDamageMultiplier;
        try{
            p.pierceArmor=true;
            close(unitDps(a,u),rate*1.25f*p.damage,"piercing still uses HP scale");
            p.pierceArmor=false;p.armorMultiplier=.5f;
            close(unitDps(a,u),rate*1.25f*(p.damage*3-2)/3,"projectile armor scale");
            var wall=build(Blocks.coreCitadel);wall.team=Team.sharded;
            p.blockArmorMultiplier=.5f;p.buildingDamageMultiplier=.6f;state.rules.blockHealthMultiplier=2;
            close(buildingDps(a,wall),rate*1.25f*Damage.applyArmor(p.damage*3*.6f,wall.block.armor*.25f)/2,"block armor, weapon and team multipliers");
            check(buildingRange(a)>=w.range()&&BattleFireDamage.weapons(a,null,wall,1000000,0)==0,"weapon-specific range");
        }finally{p.pierceArmor=pierce;p.armorMultiplier=armor;p.blockArmorMultiplier=blockArmor;p.buildingDamageMultiplier=bd;}
        state.rules=new Rules();a.disarmed=true;close(unitDps(a,u),0,"disarm");
        check(unitDps(unit(UnitTypes.nova,Team.crux),u)>0,"grounded boostable unit");
        var boost=unit(UnitTypes.nova,Team.crux);boost.elevation=1;close(unitDps(boost,u),0,"boost prevents firing");
        var bomb=unit(UnitTypes.horizon,Team.crux);var bw=bomb.type.weapons.first();
        u.armorOverride=0;u.healthMultiplier=1;
        close(unitDps(bomb,u),bw.bullet.splashDamage*60/bw.reload*bomb.type.weapons.size,"non-colliding bombs only splash");
        close(unitDps(bomb,unit(UnitTypes.flare,Team.sharded)),0,"no air damage from bombs");
        var vela=unit(UnitTypes.vela,Team.crux);var beam=vela.type.weapons.first();var c=(ContinuousBulletType)beam.bullet;
        close(unitDps(vela,u),c.damage*60/c.damageInterval*c.lifetime/(c.lifetime+beam.reload),"continuous duty cycle excludes point defense");
        check(unitDps(unit(UnitTypes.anthicus,Team.crux),u)>10,"guided missile death payload");
        check(buildingRange(unit(UnitTypes.mono,Team.crux))==0,"support has no building range");
    }
    static void turrets(){
        var fire=new BattleFire();var ground=unit(UnitTypes.dagger,Team.sharded);ground.armor=0;
        var water=unit(UnitTypes.risso,Team.sharded);var air=unit(UnitTypes.flare,Team.sharded);
        var t=(ItemTurret)Blocks.duo;var b=(TurretBuild)build(t);Groups.build.add(b);
        fire.update(Team.sharded,0);var gun=fire.guns().get(0);
        check(fire.covers(gun,ground)&&!fire.targets(gun,ground),"dry gun remains a soft wall");
        var graphite=t.ammoTypes.get(Items.graphite);var spent=entry(t.ammoTypes.get(Items.copper),0);
        b.ammo.add(entry(graphite,10));b.ammo.add(spent);b.totalAmmo=10;
        fire.update(Team.sharded,1);gun=fire.guns().get(0);
        float base=graphite.damage*60*graphite.reloadMultiplier/t.reload;
        close(fire.dps(gun,ground),base,"second ammo stack and reload multiplier");
        check(b.ammo.peek()==spent&&b.totalAmmo==10&&b.ammo.first().amount==10,"no swap or consumption");
        b.efficiency=0;close(fire.dps(gun,ground),base,"idle potential, not permanently disabled");
        b.efficiency=.5f;b.applyBoost(1.5f,100);state.rules.blockDamageMultiplier=2;
        close(fire.dps(gun,ground),base*1.5f,"partial efficiency, overdrive, team damage");
        b.enabled=false;check(!fire.targets(gun,ground)&&fire.covers(gun,ground),"disabled");
        b.enabled=true;b.efficiency=1;state.rules.blockDamageMultiplier=1;
        b.liquids.add(Liquids.water,10);
        close(fire.dps(gun,ground),base*1.5f*(1+t.coolant.amount*Liquids.water.heatCapacity*t.coolantMultiplier),"optional water");
        close(b.liquids.get(Liquids.water),10,"coolant not drained");
        var power=(TurretBuild)build(Blocks.lancer);Groups.build.add(power);
        fire.update(Team.sharded,2);var laser=fire.guns().get(1);
        check(!fire.targets(laser,air)&&fire.targets(laser,ground)&&fire.targets(laser,water),"native water counts as grounded");
        power.power.status=0;check(!fire.targets(laser,ground)&&fire.covers(laser,ground),"power outage retains coverage");
        var melt=(LaserTurret)Blocks.meltdown;var mb=(TurretBuild)build(melt);Groups.build.add(mb);
        fire.update(Team.sharded,3);var m=fire.guns().get(2);
        close(fire.dps(m,ground),0,"no sustainable laser without coolant");
        mb.liquids.add(Liquids.water,10);var c=(ContinuousBulletType)melt.shootType;
        float cool=melt.coolant.amount*Liquids.water.heatCapacity*melt.coolantMultiplier;
        close(fire.dps(m,ground),c.damage*60/c.damageInterval*melt.shootDuration/(melt.shootDuration+melt.reload/cool),"laser duty cycle");
        var sub=(ContinuousLiquidTurret)Blocks.sublimate;var sb=(TurretBuild)build(sub);Groups.build.add(sb);
        var fuel=sub.ammoTypes.keys().next();sb.liquids.add(fuel,sub.liquidConsumed*2);
        fire.update(Team.sharded,4);var sg=fire.guns().get(3);
        close(fire.dps(sg,ground),0,"insufficient ignition supply");
        sb.liquids.add(fuel,sub.liquidConsumed*3);
        check(fire.dps(sg,ground)>0,"continuous liquid gun on sustained supply");
        close(sb.liquids.get(fuel),sub.liquidConsumed*5,"liquid ammo not consumed");
        var tractor=(TractorBeamTurret)Blocks.parallax;var tb=build(tractor);Groups.build.add(tb);
        fire.update(Team.sharded,5);var tg=fire.guns().get(4);air.armor=100;
        close(fire.dps(tg,air),tractor.damage*60,"tractor beam pierces armor");
        check(!fire.covers(tg,water),"air-only beam");
        Groups.build.clear();
        var scathe=(ItemTurret)Blocks.scathe;var missile=(TurretBuild)build(scathe);
        var shot=scathe.ammoTypes.get(Items.carbide);float min=shot.minRangeChange;
        try{
            shot.minRangeChange=160;
            missile.ammo.add(entry(shot,scathe.ammoPerShot));
            Groups.build.add(missile);fire.update(Team.sharded,6);var mg=fire.guns().get(0);
            check(mg.minRange()==scathe.minRange+160&&fire.dps(mg,ground)>0,"missile with ammo-dependent minimum range");
            close(fire.danger(ground,mg.x(),mg.y()),0,"inner dead zone");
            close(fire.danger(ground,mg.x()+mg.range(),mg.y()),fire.dps(mg,ground),"outer boundary");
        }finally{shot.minRangeChange=min;}
        Groups.build.clear();
    }
    static void map(){
        var fire=new BattleFire();var target=unit(UnitTypes.dagger,Team.sharded);
        var attacker=unit(UnitTypes.dagger,Team.crux);attacker.x=attacker.y=72;
        var b=build(Blocks.lancer);Groups.build.add(b);Groups.unit.add(attacker);Groups.unit.add(target);
        fire.update(Team.sharded,10);var g=fire.guns().get(0);
        close(fire.danger(target,72,72),fire.dps(g,target)+unitDps(attacker,target),"local sum without friendlies");
        close(fire.danger(target,1000,72),0,"far field empty");
        var out=new ArrayList<Gun>();fire.nearby(g.x()+g.range()+40,72,50,out);check(out.size()==1,"margin query");
        fire.nearby(g.x()+g.range()+40,72,10,out);check(out.isEmpty(),"reused list cleared");
        float baseline=fire.danger(target,72,72);
        state.rules.fog=true;
        for(var control:new FogControl[]{null,new FogControl()}){
            fogControl=control;fire.reset();fire.update(Team.sharded,10);
            fire.nearby(72,72,0,out);
            check(fire.guns().size()==1&&out.size()==1&&fire.targets(g,target),"fog-independent coverage");
            close(fire.danger(target,72,72),baseline,"same gun and mobile DPS in fog");
        }
        attacker.team=b.team=Team.sharded;
        close(fire.danger(target,72,72),0,"captured sources ignored before refresh");
        attacker.team=b.team=Team.crux;
        attacker.dead=true;b.tile.build=null;fire.update(Team.sharded,10);
        check(fire.guns().isEmpty()&&fire.danger(target,72,72)==0,"stale entities ignored");
        b.tile.build=b;fire.update(Team.crux,2);check(fire.guns().isEmpty(),"team change, rewind");
        fire.reset();check(fire.guns().isEmpty()&&fire.danger(target,72,72)==0,"reset");
    }
}
