package viola;

import arc.Core;
import arc.Events;
import arc.math.geom.*;
import arc.mock.*;
import arc.struct.Seq;
import arc.util.Time;
import mindustry.ai.UnitStance;
import mindustry.ai.types.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.Team;
import mindustry.game.EventType.Trigger;
import mindustry.gen.*;
import mindustry.gen.Groups;
import mindustry.input.InputHandler;
import mindustry.net.Net;
import static mindustry.Vars.*;

/** Selection is not an order. Exercise the actual before-command callback and a moving squad, without a client. */
public final class BattleChecks {
    static final Team us=Team.sharded;
    static final class Flyer extends UnitEntity {
        Flyer(){set(UnitTypes.flare,new CommandAI());team=us;elevation=1;health=maxHealth=100;set(180,400);}
        @Override public boolean isAdded(){return true;}
    }
    private static void orders(){
        var orders=new BattleOrders();var u=new Flyer();var units=Seq.<Unit>with(u);
        var ai=u.command();var far=new Vec2(980,400);
        ai.commandPosition(far);
        assert orders.current(us).isEmpty():"never adopt a pre-existing order";
        orders.begin(units,us);assert orders.current(us).isEmpty():"a rejected order does not count";
        orders.begin(units,us);ai.commandPosition(far);u.lastCommanded=player.coloredName();
        units.clear();assert orders.current(us).contains(u,true):"releasing command mode must not drop a move";
        ai.commandQueue(new Vec2(1200,500));assert orders.current(us).size==1;
        ai.setStance(UnitStance.ram);assert orders.current(us).isEmpty();ai.disableStance(UnitStance.ram);
        assert orders.current(us).isEmpty():"cancelled intent never revives";
        units.add(u);orders.begin(units,us);u.lastCommanded=player.coloredName();ai.commandPosition(far);
        assert orders.current(us).size==1;
        ai.clearCommands();assert orders.current(us).isEmpty();
        orders.begin(units,us);ai.commandPosition(far);u.lastCommanded=player.coloredName();u.controller(new LogicAI());
        assert orders.current(us).isEmpty():"must yield to logic";
        orders.reset();assert orders.current(us).isEmpty();
        assert !BattleOrders.allowed(false,true,false,false)&&!BattleOrders.allowed(true,false,false,false);
        assert !BattleOrders.allowed(true,true,true,false)&&!BattleOrders.allowed(true,true,false,true);
        assert BattleOrders.allowed(true,true,false,false);
    }
    private static void nativeOrder(){
        var u=new Flyer();u.id=45;Groups.unit.add(u);
        var gun=Blocks.duo.newBuilding().create(Blocks.duo,Team.crux);
        gun.tile=world.tile(70,50);gun.tile.build=gun;gun.tile.updateBlockReference(Blocks.duo);
        gun.set(560,400);Groups.build.add(gun);
        var orders=new BattleOrders();var wall=new BattleWall();var fire=new BattleFire();
        var selected=Seq.<Unit>with(u);int[] ids={u.id};
        Events.run(Trigger.unitCommandPosition,()->orders.begin(selected,us));
        Events.run(Trigger.unitCommandAttack,()->orders.begin(selected,us));
        state.set(GameState.State.paused);
        InputHandler.commandUnits(player,ids,null,null,new Vec2(880,400),false,true);
        var active=orders.current(us);assert active.size==1&&active.first()==u:"native command handshake";
        fire.update(us,0);assert fire.guns().size()==1;
        float x=gun.x-fire.guns().get(0).range()-u.hitSize/2-1;
        u.set(x,400);u.vel.set(1,0);wall.steer(active,fire);
        assert u.vel.x<1&&u.x==x:"steer without teleporting";
        InputHandler.commandUnits(player,ids,null,null,new Vec2(560,400),false,true);
        u.vel.set(1,0);active=orders.current(us);assert active.size==1;wall.steer(active,fire);
        assert u.vel.x==1&&u.vel.y==0:"second click in same tick wins";
        InputHandler.commandUnits(player,ids,null,null,new Vec2(900,460),false,true);
        InputHandler.commandUnits(player,ids,null,null,new Vec2(850,440),false,true);
        active=orders.current(us);assert active.size==1;wall.steer(active,fire);
        assert u.vel.x<1&&u.command().targetPos.x==850:"last of rapid changes wins";
        u.set(UnitTypes.corvus,new CommandAI());u.elevation=0;u.team=us;
        InputHandler.commandUnits(player,ids,gun,null,null,false,true);
        u.set(gun.x-fire.guns().get(0).range()-u.hitSize/2-1,400);u.vel.set(.2f,0);
        active=orders.current(us);assert active.size==1;wall.steer(active,fire);
        assert u.vel.x<.2f&&u.command().attackTarget==gun:"Corvus should fire from outside";
        u.command().clearCommands();assert orders.current(us).isEmpty();
        state.set(GameState.State.playing);Groups.unit.clear();Groups.build.clear();
    }
    private static void nativeDamage(){
        var stats=new BattleStats();stats.install();
        var shooter=new Flyer();var victim=new Flyer();victim.team=Team.crux;victim.armor=0;
        var selected=Seq.<Unit>with(shooter);stats.update(selected,us,0,true);
        var type=UnitTypes.dagger.weapons.first().bullet;
        var shot=Bullet.create();shot.type=type;shot.team=us;shot.owner=shooter;shot.damage=type.damage;
        shot.buildingDamageMultiplier=type.buildingDamageMultiplier;
        type.hitEntity(shot,victim,victim.health);
        float first=100-victim.health;assert first>0;
        stats.update(selected,us,1,true);
        assert Math.abs(stats.view().dealt()-first)<.01f:"unit event: "+stats.view();
        var b=Blocks.copperWall.newBuilding().create(Blocks.copperWall,Team.crux);
        b.tile=world.tile(70,40);b.tile.build=b;b.tile.updateBlockReference(Blocks.copperWall);
        b.set(560,320);b.health=b.maxHealth=1000;
        b.collision(shot);assert b.health<1000;
        stats.update(selected,us,2,true);
        assert Math.abs(stats.view().dealt()-first-(1000-b.health))<.01f:"building event: "+stats.view()+" unit="+first+" lost="+(1000-b.health)+" nominal="+shot.damage+" vs="+type.buildingDamage(shot);
        shooter.armor=0;shooter.damage(12);stats.update(selected,us,3,true);
        assert stats.view().taken()==12:"incoming damage event";
        stats.reset();
    }
    private static void wall(){
        var edge=new BattleWall();var u=new Flyer();var ai=u.command();
        var gun=new BattleFire.Gun(null,560,400,160,0);
        var goal=new Vec2(1000,400);ai.commandPosition(goal);
        assert !BattleWall.permit(gun,goal,0,6):"an outside move must stay outside";
        assert BattleWall.permit(gun,new Vec2(560,400),0,6):"click inside to push";
        assert !BattleWall.permit(gun,new Vec2(560,400),220,6):"siege from outside when range allows";
        assert BattleWall.permit(gun,new Vec2(560,400),110,6):"short-range explicit attack";
        assert !BattleWall.permit(gun,new Vec2(650,400),100,6):"attack the near flank from outside";
        var step=new Vec2();var point=ai.targetPos;var queue=new Vec2(1100,600);ai.commandQueue(queue);
        float dev=0;
        for(int i=0;i<1000&&!u.within(goal,8);i++){
            u.vel.scl(.95f);u.approach(step.set(goal).sub(u).setLength(u.speed()));
            edge.begin(u,goal,0);edge.consider(gun);edge.apply();
            u.x+=u.vel.x;u.y+=u.vel.y;
            assert u.dst(560,400)>160+u.hitSize/2:"cut through a turret at "+u.x+", "+u.y;
            dev=Math.max(dev,Math.abs(u.y-400));
        }
        assert dev>=160&&u.within(goal,8):"should round the gun instead of stopping: "+u.x+", "+u.y;
        assert ai.targetPos==point&&point.equals(goal)&&ai.commandQueue.first()==queue;
        u.set(407,400);u.vel.setZero();ai.commandPosition(new Vec2(240,400));
        for(int i=0;i<45;i++){
            edge.begin(u,ai.targetPos,0);edge.consider(gun);edge.apply();u.x+=u.vel.x;u.y+=u.vel.y;
        }
        assert u.x<395:"a unit pushed in must retreat";
        u.set(395,400);u.vel.set(1,0);ai.commandPosition(new Vec2(560,400));
        edge.begin(u,ai.targetPos,0);edge.consider(gun);edge.apply();
        assert u.vel.x==1&&u.vel.y==0:"immediate manual override";
        u.set(395,400);u.vel.set(1,0);ai.commandPosition(new Vec2(390,380));
        edge.begin(u,ai.targetPos,0);edge.consider(gun);edge.apply();assert u.vel.x<1:"new order restores protection";
        u.set(560,400);u.vel.set(1,0);edge.begin(u,goal,0);edge.consider(new BattleFire.Gun(null,560,400,160,46));edge.apply();
        assert u.vel.x==1&&u.vel.y==0:"minimum range blind spot does not trap retreating units";
    }
    public static void main(String[] args){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();Core.files=new MockFiles();
        Groups.init();content=new ContentLoader();state=new GameState();world=new World();net=new Net(null);
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();world.resize(160,100).fill();
        player=Player.create();player.team(us);state.set(GameState.State.playing);Time.delta=1;
        indexer=new mindustry.ai.BlockIndexer();
        orders();wall();nativeOrder();nativeDamage();
        System.out.println("PASS: explicit player orders, release, siege intent, escape and tangent travel");
    }
}
