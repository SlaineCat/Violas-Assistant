package viola;

import arc.Core;
import arc.math.geom.Vec2;
import arc.mock.*;
import arc.struct.Seq;
import arc.util.Time;
import mindustry.ai.types.CommandAI;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.entities.EntityCollisions;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.gen.Groups;
import mindustry.net.Net;
import mindustry.world.Tile;
import mindustry.world.blocks.defense.AutoDoor;
import mindustry.world.blocks.defense.AutoDoor.AutoDoorBuild;
import mindustry.world.blocks.defense.Door.DoorBuild;
import static mindustry.Vars.*;

/** Native tank rotation, velocity and tile collision with deterministic forward intent; no path thread. */
public final class BattleRouteChecks {
    static final int T=tilesize;
    static final class Stell extends TankUnit { public boolean isAdded(){return true;} }
    static final class Ship extends UnitWaterMove { public boolean isAdded(){return true;} }
    static final BattleFire fire=new BattleFire();
    static final BattleDrive drive=new BattleDrive();
    static final BattleWall wall=new BattleWall(drive);
    static final Seq<Unit> ordered=new Seq<>();
    static Unit u;
    static Building gun;
    static boolean entered;
    static int tick;
    static void gap(boolean open){
        for(int x=38;x<=52;x++)for(int y=0;y<64;y++){
            if(world.tile(x,y).build!=null)continue;
            boolean free=y==30||open&&y>=58&&y<=60;
            world.tiles.set(x,y,new Tile(x,y,Blocks.stone,Blocks.air,free?Blocks.air:Blocks.stoneWall));
        }
        world.tileChanges++;
    }
    static Building tower(int x,int y){
        var b=Blocks.duo.newBuilding().create(Blocks.duo,Team.crux);
        b.tile=world.tile(x,y);b.tile.build=b;b.tile.updateBlockReference(Blocks.duo);
        b.set(x*T,y*T);Groups.build.add(b);return b;
    }
    static void setup(boolean alternate){
        drive.reset();wall.reset();fire.reset();Groups.build.clear();ordered.clear();entered=false;tick=0;
        world.resize(96,64).fill();
        for(int x=0;x<96;x++)for(int y=0;y<64;y++)world.tiles.set(x,y,new Tile(x,y,Blocks.stone,Blocks.air,Blocks.air));
        // The nearer tangent points DOWN, but the only safe gate is to the north.
        gap(alternate);gun=tower(48,34);
        u=new Stell();u.set(UnitTypes.stell,new CommandAI());u.team=Team.sharded;u.health=u.maxHealth=100;
        u.set(10*T,30*T);u.rotation=0;ordered.add(u);u.command().commandPosition(new Vec2(86*T,30*T));
    }
    static void step(){
        var ai=u.command();var dest=ai.targetPos;
        drive.before(ordered);
        u.rotateMove(new Vec2(dest).sub(u).limit(u.speed()));
        fire.update(u.team,++tick);wall.steer(ordered,fire);
        assert u.controller()==ai&&dest==ai.targetPos;
        u.move(u.vel.x,u.vel.y);u.vel.scl(1-u.type.drag);
        assert u.canPassOn();
        for(var g:fire.guns())entered|=u.within(g.x(),g.y(),g.range()+u.hitSize/2);
    }
    // A tank turns toward the northern exit before its first forward step.
    static boolean detouring(Unit tank){
        return tank.rotation>0&&tank.rotation<180&&(tank.vel.isZero()||tank.vel.y>0);
    }
    static void travel(boolean alternate){
        setup(alternate);var queued=new Vec2(90*T,45*T);u.command().commandQueue(queued);
        while(tick<2500&&!u.within(u.command().targetPos,T))step();
        assert tick<2500&&entered!=alternate:"route="+alternate+" at "+u.x/T+","+u.y/T+" entered="+entered;
        assert u.command().commandQueue.first()==queued;
        System.out.println("Stell "+(alternate?"safe detour":"only road")+", ticks="+tick+", exposed="+entered);
    }
    static void interrupt(){
        setup(true);
        while(tick<600&&u.y<34*T)step();
        assert u.y>=34*T;
        u.command().commandPosition(new Vec2(5*T,30*T));
        while(tick<1000&&!u.within(u.command().targetPos,T))step();
        assert tick<1000&&!entered:"new retreat ignored";
        setup(false);
        while(tick<600&&!entered)step();
        assert entered;
        u.command().commandPosition(new Vec2(8*T,30*T));
        while(tick<1000&&!u.within(u.command().targetPos,T))step();
        assert tick<1000:"retreat blocked";
    }
    static void changes(){
        setup(true);fire.update(u.team,0);u.set(24*T,30*T);u.vel.set(.6f,0);
        wall.steer(ordered,fire);assert detouring(u);
        gap(false);u.vel.set(.6f,0);wall.steer(ordered,fire);assert fire.covers(fire.guns().get(0),u);
        for(int i=0;i<100;i++)step();
        assert u.x>29*T:"blocked detour kept pushing "+u.x/T+","+u.y/T;
        setup(true);tower(48,56);fire.update(u.team,0);
        while(tick<1500&&!u.within(u.command().targetPos,T))step();
        assert tick<1500&&entered:"second gun blocks alternative";
        setup(true);tower(92,4);fire.update(u.team,0);u.set(24*T,30*T);u.vel.set(.6f,0);
        wall.steer(ordered,fire);assert detouring(u);
        gun.tile.build=null;fire.update(u.team,1);u.vel.set(.6f,0);wall.steer(ordered,fire);
        assert u.vel.equals(new Vec2(.6f,0)):"destroyed gun kept steering";
    }
    static void squad(){
        setup(true);ordered.clear();fire.update(Team.sharded,0);
        for(int i=0;i<50;i++){
            var tank=new Stell();tank.set(UnitTypes.stell,new CommandAI());tank.team=Team.sharded;tank.health=tank.maxHealth=100;
            tank.set(24*T,30*T);tank.command().commandPosition(new Vec2(86*T,30*T));ordered.add(tank);
        }
        for(int i=0;i<50;i++){
            for(Unit tank:ordered)tank.vel.set(.6f,0);
            wall.steer(ordered,fire);
            int steered=0;
            for(Unit tank:ordered)if(detouring(tank))steered++;
            if(i==0)assert steered>0&&steered<=4:"per-frame budget";
            if(i==49)assert steered==50:"starvation: "+steered;
        }
    }
    static void orders(){
        setup(true);u.set(24*T,30*T);fire.update(u.team,0);u.vel.set(.6f,0);
        wall.steer(ordered,fire);assert detouring(u);
        u.command().commandPosition(new Vec2(48*T,30*T));u.vel.set(.6f,0);wall.steer(ordered,fire);
        assert u.vel.equals(new Vec2(.6f,0)):"explicit push";
        u.command().commandPosition(new Vec2(86*T,30*T));wall.steer(ordered,fire);assert detouring(u);
        u.command().commandQueue(new Vec2(10*T,30*T));gap(false);u.vel.set(.6f,0);wall.steer(ordered,fire);
        assert u.vel.equals(new Vec2(.6f,0)):"queue change rechecks terrain";
        gap(true);wall.steer(ordered,fire);assert detouring(u):"new exit ignored";
        wall.reset();u.set(5*T,30*T);u.vel.set(.35f,.15f);wall.steer(ordered,fire);
        assert u.vel.equals(new Vec2(.35f,.15f)):"open ground";
    }
    static void water(){
        setup(true);
        for(int x=0;x<96;x++)for(int y=0;y<64;y++){
            if(world.tile(x,y).build!=null)continue;
            boolean lane=x<38||x>52||y==30||y>=58&&y<=60;
            world.tiles.set(x,y,new Tile(x,y,lane?Blocks.deepwater:Blocks.stone,Blocks.air,Blocks.air));
        }
        ordered.clear();u=new Ship();u.set(UnitTypes.risso,new CommandAI());u.team=Team.sharded;u.health=u.maxHealth=100;
        ordered.add(u);u.set(10*T,30*T);u.command().commandPosition(new Vec2(86*T,30*T));
        while(tick<2000&&!u.within(u.command().targetPos,T))step();
        assert tick<2000&&!entered:"naval detour "+u.x/T+","+u.y/T;
        u.set(UnitTypes.omura,new CommandAI());u.team=Team.sharded;u.command().commandTarget(gun);
        float radius=fire.guns().get(0).range()+u.hitSize/2;
        u.set(gun.x-radius-2,gun.y);u.vel.set(.2f,0);wall.steer(ordered,fire);
        assert u.vel.x<.2f&&u.command().attackTarget==gun:"Omura should shoot from outside";
    }
    static void boundary(){
        setup(true);state.rules.limitMapArea=true;state.rules.limitWidth=96;state.rules.limitHeight=54;
        fire.update(u.team,0);u.set(24*T,30*T);u.vel.set(.6f,0);wall.steer(ordered,fire);
        assert u.vel.equals(new Vec2(.6f,0)):"invented road beyond map limit";
        state.rules.limitMapArea=false;
        setup(true);fire.update(u.team,0);u.set(24*T,30*T);
        for(int i=0;i<160;i++){u.vel.set(.6f,0);wall.steer(ordered,fire);}
        assert u.vel.equals(new Vec2(.6f,0)):"failed to release stalled unit";
        setup(true);fire.update(u.team,0);
        for(int x=38;x<=52;x++)for(int y=0;y<64;y++)if(world.tile(x,y).build==null)
            world.tiles.set(x,y,new Tile(x,y,Blocks.stone,Blocks.air,Blocks.air));
        float range=fire.guns().get(0).range();
        u.set(gun.x-range-u.hitSize/2-2,gun.y);
        for(int i=0;i<30;i++){
            u.command().commandPosition(new Vec2(gun.x-range-1,gun.y));step();
            assert !entered:"near-side rim click";
        }
        u.set(10*T,34*T);u.vel.setZero();u.command().commandPosition(new Vec2(gun.x+range+1,gun.y));
        while(tick<1600&&!u.within(u.command().targetPos,2*T+u.hitSize/2))step();
        assert tick<1600&&!entered:"open ground far rim "+u.x/T+","+u.y/T+", tick="+tick+", exposed="+entered+", size="+u.hitSize+", dst="+u.dst(u.command().targetPos);
    }
    static void cachedGate(AutoDoor other){
        setup(false);
        // Put the only opening far off the click line. Its team changes without a tile event.
        for(int x=38;x<=52;x++){
            world.tiles.set(x,30,new Tile(x,30,Blocks.stone,Blocks.air,Blocks.stoneWall));
            world.tiles.set(x,45,new Tile(x,45,Blocks.stone,Blocks.air,Blocks.air));
        }
        var t=world.tile(43,45);t.setBlock(other,u.team);
        var gate=(AutoDoorBuild)t.build;
        assert !gate.open;
        u.set(42*T,45*T);
        var flow=new PassageFlow();
        assert flow.select(ordered,0).isEmpty():"automatic gate route";
        int changes=world.tileChanges;
        gate.team=Team.crux;
        assert !flow.select(ordered,1).isEmpty():"stale closed enemy gate";
        assert !flow.select(ordered,2).isEmpty():"no alternate route";
        gate.team=u.team;
        for(int k=3;k<65;k++)flow.select(ordered,k);
        assert world.tileChanges==changes;
        assert flow.select(ordered,65).isEmpty():"recheck previously inaccessible gate";
        var fire=new BattleFire();fire.update(u.team,0);
        assert fire.danger(u,gun.x,gun.y)==0&&fire.clearanceRisk(u,gun.x,gun.y)>0:"empty turret on detour";
    }
    static void gateRules(AutoDoor other){
        setup(false);
        var t=world.tile(24,30);
        t.setBlock(Blocks.door,u.team);
        assert !BattleTerrain.pass(u,t):"manual door";
        ((DoorBuild)t.build).open=true;
        assert u.canPass(t.x,t.y)&&BattleTerrain.pass(u,t);
        t.setBlock(other,u.team);
        float interval=other.checkInterval;
        other.checkInterval=Float.POSITIVE_INFINITY;
        assert !BattleTerrain.pass(u,t):"timer never fires";
        other.checkInterval=interval;
        assert !u.canPass(t.x,t.y)&&BattleTerrain.pass(u,t):"other AutoDoor";
        t.setBlock(Blocks.stoneWall);
        assert !BattleTerrain.pass(u,t):"door replaced by wall";
        t.setBlock(Blocks.blastDoor,u.team);
        var gate=(AutoDoorBuild)t.build;
        var edge=world.tile(t.x+1,t.y);
        assert edge.build==gate&&!u.canPass(edge.x,edge.y)&&BattleTerrain.pass(u,edge);
        int changes=world.tileChanges;
        gate.team=Team.crux;
        assert !BattleTerrain.pass(u,t):"enemy gate";
        gate.team=u.team;
        assert world.tileChanges==changes&&BattleTerrain.pass(u,t);
        u.elevation=.05f;
        assert !u.isGrounded()&&!u.canPass(t.x,t.y)&&!BattleTerrain.pass(u,t);
        u.elevation=0;
        var ship=new Ship();ship.set(UnitTypes.risso,new CommandAI());ship.team=u.team;
        assert !BattleTerrain.pass(ship,t):"ship across land";
        t.setFloor(Blocks.deepwater.asFloor());
        assert BattleTerrain.pass(ship,t):"ship on liquid";
        t.setFloor(Blocks.space.asFloor());
        assert t.floor().solid&&!BattleTerrain.pass(u,t):"solid floor";
        t.setFloor(Blocks.stone.asFloor());
        gateTravel(gate,ship);
    }
    static void gateTravel(AutoDoorBuild gate,Ship ship){
        var t=gate.tile;
        var block=(AutoDoor)gate.block;
        int changes=world.tileChanges;
        // Only the path notification is stubbed. The team scan, timer, toggle and collisions are native.
        pathfinder=new mindustry.ai.Pathfinder(){public void updateTile(Tile tile){}};
        var tree=u.team.data().tree();
        var legs=UnitTypes.atrax.create(u.team);legs.set(gate.x,gate.y);
        assert legs.type.allowLegStep&&legs.isGrounded();
        assert BattleTerrain.pass(legs,t)==legs.canPass(t.x,t.y);
        // A modded ground unit can have the same trigger exclusion but normal tank collisions.
        var stepper=new Stell();stepper.set(legs.type,new CommandAI());stepper.team=u.team;
        assert !stepper.canPass(t.x,t.y)&&!BattleTerrain.pass(stepper,t);
        tree.insert(legs);
        Time.time+=block.checkInterval;gate.update();
        assert !gate.open:"leg stepper triggered gate";
        tree.clear();
        u.set(gate.x-4*T,gate.y);
        assert BattleTerrain.pass(u,t)&&!gate.open&&!u.canPass(t.x,t.y);
        u.move(5*T,0);
        assert u.x<t.worldx()-T/2f&&u.canPassOn():"crossed closed gate";
        tree.insert(u);
        Time.time+=block.checkInterval-1;gate.update();
        assert !gate.open&&BattleTerrain.pass(u,t):"did not wait for native scan";
        gate.enabled=false;
        Time.time++;gate.update();
        assert !gate.open&&!BattleTerrain.pass(u,t):"disabled gate";
        gate.enabled=true;
        gate.update();
        assert gate.open&&u.canPass(t.x,t.y)&&BattleTerrain.pass(u,t);
        var enemy=UnitTypes.stell.create(Team.crux);
        assert enemy.canPass(t.x,t.y)&&BattleTerrain.pass(enemy,t):"open enemy gate";
        assert !BattleTerrain.pass(ship,t):"open gate bypassed naval floor";
        u.move(6*T,0);
        assert u.x>gate.x+2*T&&u.canPassOn():"stuck after opening";
        tree.clear();tree.insert(u);
        Time.time+=block.checkInterval;gate.update();
        assert !gate.open&&!u.canPass(t.x,t.y)&&BattleTerrain.pass(u,t)&&!BattleTerrain.pass(enemy,t);
        assert world.tileChanges==changes:"gate toggles changed terrain revision";
        tree.clear();
        System.out.println("PASS: native blast door wait, open, cross, close and dynamic obstructions");
    }
    public static void main(String[] args){
        headless=true;Core.graphics=new MockGraphics();Core.app=new MockApplication();Core.settings=new MockSettings();Core.files=new MockFiles();
        Groups.init();content=new ContentLoader();state=new GameState();world=new World();net=new Net(null);
        mindustry.graphics.CacheLayer.init();content.createBaseContent();
        var other=new AutoDoor("test-auto-door");
        content.init();collisions=new EntityCollisions();
        player=Player.create();player.team(Team.sharded);state.set(GameState.State.playing);Time.delta=1;
        travel(false);travel(true);interrupt();changes();orders();water();boundary();squad();gateRules(other);cachedGate(other);
        System.out.println("PASS: Stell guarded route, retreat, interruption and changing obstructions");
    }
}
