package viola;

import arc.Core;
import arc.math.geom.Vec2;
import arc.mock.*;
import arc.util.Time;
import mindustry.ai.types.CommandAI;
import mindustry.ai.types.LogicAI;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.gen.Groups;
import mindustry.net.Net;
import mindustry.type.UnitType;
import mindustry.world.blocks.defense.turrets.Turret;
import static mindustry.Vars.*;

/** Native flight acceleration, command AI and team quadtree on an in-memory map. */
public final class CourierAirspaceChecks {
    static final Team us=Team.sharded,enemy=Team.crux;
    static final CourierAirspace air=new CourierAirspace();
    static final Vec2 goal=new Vec2(1040,400);
    static class Flyer extends UnitEntity {
        boolean hidden;
        Flyer(UnitType type,Team owner,float x,float y){
            set(type,new CommandAI());set(x,y);team=owner;elevation=1;health=maxHealth=100;
        }
        public boolean isAdded(){return true;}
        public boolean inFogTo(Team t){return hidden;}
        void advance(){x+=vel.x;y+=vel.y;vel.scl(.95f);}
    }
    static Flyer start(){return new Flyer(UnitTypes.flare,us,80,400);}
    static void pristine(){
        air.clear();Groups.unit.clear();Groups.build.clear();us.data().tree().clear();state.rules.fog=false;
    }
    static void clearAndTraffic(){
        pristine();var u=start();var ref=start();us.data().unitTree=null;
        var rules=state.rules;state.rules=null;air.update(us,0);assert !air.danger(u);state.rules=rules;
        air.update(us,0);assert air.steer(u,goal,40);ref.command().moveTo(goal,0,20);ref.command().faceMovement();
        assert u.vel.equals(ref.vel)&&u.rotation==ref.rotation;
        for(boolean logic:new boolean[]{false,true}){
            pristine();u=start();var v=start();v.x+=26;v.vel.set(-1,0);
            if(logic)v.controller(new LogicAI());
            var controller=v.controller();us.data().tree().insert(v);air.update(us,1);
            assert air.steer(u,goal,40)&&(u.vel.y<0||u.rotation<0||u.rotation>180):"head-on "+u.rotation+" "+u.type.omniMovement;
            assert controller==v.controller()&&v.vel.x==-1&&v.vel.y==0&&v.x==106&&v.y==400;
        }
        pristine();u=start();var other=start();other.x+=130;u.vel.x=u.speed();other.vel.x=-other.speed();
        for(int tick=0;tick<45;tick++){
            us.data().tree().clear();us.data().tree().insert(u);us.data().tree().insert(other);
            air.update(us,tick);assert air.steer(u,goal,40);u.advance();other.x+=other.vel.x;
            assert u.dst(other)>(u.hitSize+other.hitSize)/2:"head-on separation "+u.dst(other);
        }
        assert u.x>other.x;
    }
    static Turret.TurretBuild gun(int x,int y,float r,boolean hidden){
        var type=(Turret)Blocks.duo;
        var b=type.new TurretBuild(){
            public float range(){assert !hidden||!state.rules.fog;return r;}
            public boolean inFogTo(Team t){return hidden;}
        };
        b.block=type;b.team=enemy;b.tile=world.tile(x/8,y/8);b.tile.build=b;b.set(x,y);Groups.build.add(b);return b;
    }
    static void cross(Vec2 dest,float radius,float danger){
        var u=start();int tick=0;float deviation=0;
        while(!u.within(dest,radius)&&tick<850){
            air.update(us,tick++);air.steer(u,dest,radius);u.advance();
            assert u.dst(560,400)>danger+u.hitSize/2:"entered gun range";
            deviation=Math.max(deviation,Math.abs(u.y-400));
        }
        assert u.within(dest,radius):"stalled at "+u.x+", "+u.y;
        assert deviation>danger:"did not detour";
    }
    static void guns(){
        pristine();gun(560,400,175,false);cross(goal,40,175);
        pristine();gun(560,400,175,false);cross(new Vec2(704,400),96,175);
        pristine();gun(560,400,175,false);var u=start();u.set(495,400);air.update(us,0);
        assert air.danger(u)&&!air.steer(u,goal,40)&&u.vel.x<=0&&u.rotation!=0:"escape before routing";
        for(int i=1;i<90&&u.dst(560,400)<180;i++){u.advance();air.update(us,i);air.steer(u,goal,40);}
        assert u.dst(560,400)>175;
        pristine();var wall=gun(560,400,430,false);u=start();u.vel.set(2,0);air.update(us,0);
        assert !air.steer(u,goal,40)&&u.vel.x<2:"brake when cut off";
        Groups.build.remove(wall);air.update(us,1);assert air.steer(u,goal,40):"resume";
        pristine();gun(1040,400,170,false);air.update(us,0);u=start();
        assert !air.steer(u,goal,40)&&u.vel.isZero():"no safe delivery point";
        pristine();gun(560,400,430,true);state.rules.fog=true;air.update(us,0);u=start();
        assert air.steer(u,goal,40)&&u.vel.y==0:"hidden gun";
    }
    static void units(){
        pristine();var hostile=new Flyer(UnitTypes.dagger,enemy,560,400);Groups.unit.add(hostile);
        cross(goal,40,hostile.range());
        var u=start();u.x=530;hostile.hidden=true;state.rules.fog=true;air.update(us,1000);
        assert air.steer(u,goal,40)&&u.vel.x>0:"hidden enemy";
        hostile.hidden=false;air.update(us,1001);assert !air.steer(u,goal,40):"newly visible";
        hostile.y=70;air.update(us,1002);assert air.steer(u,goal,40):"moving enemy";
        pristine();Groups.unit.add(new Flyer(UnitTypes.horizon,enemy,560,400));air.update(us,0);
        assert air.steer(u,goal,40):"ground-only weapon";
    }
    static java.util.Set<Unit> formation(float speed){
        var units=new java.util.HashSet<Unit>();
        // Two packed ranks with a central lane wide enough for individual avoidance to fly straight.
        for(int i=-4;i<=4;i++)for(int j=-4;j<=4;j++)if(Math.abs(j)>=2){
            var v=new Flyer(UnitTypes.flare,us,560+i*16,400+j*16);v.vel.y=speed;
            Groups.unit.add(v);units.add(v);
        }
        return units;
    }
    static void crowds(){
        for(float speed:new float[]{0,.12f}){
            pristine();var group=formation(speed);var u=start();
            if(speed>0)gun(560,250,135,false);
            for(int tick=0;tick<650&&!u.within(goal,40);tick++){
                var tree=us.data().tree();tree.clear();
                for(var v:group){v.y+=speed;tree.insert(v);}
                air.update(us,tick);assert !air.danger(u);air.steer(u,goal,40);u.advance();
                if(Math.abs(u.x-560)<=64)assert Math.abs(u.y-400-speed*(tick+1))>72:"threaded formation "+u.x+","+u.y;
                if(speed>0)assert u.dst(560,250)>135+u.hitSize/2:"yielded into AA";
            }
            assert u.within(goal,40):"formation stalled "+u.x+","+u.y;
        }
        pristine();var group=formation(0);var u=start();air.couriers(group);air.update(us,0);
        var ref=start();ref.command().moveTo(goal,0,20);ref.command().faceMovement();
        assert air.steer(u,goal,40)&&u.vel.equals(ref.vel)&&u.rotation==ref.rotation:"couriers blocked one another";
        air.couriers(java.util.Set.of());air.update(us,15);u=start();assert air.steer(u,goal,40)&&u.rotation!=ref.rotation;
        Groups.unit.clear();air.update(us,30);u.rotation=start().rotation;u.vel.setZero();
        assert air.steer(u,goal,40)&&u.rotation==ref.rotation&&u.vel.equals(ref.vel):"stale crowd";
        // Endpoint permission belongs to one flight and one connected formation, not the whole map.
        var space=new CourierPath(0,0,1280,800);
        for(int shift:new int[]{0,320})for(var v:group){v.x+=shift;space.crowds.add(v);}
        space.crowds.finish();space.crowds.endpoints(560,400,1040,400,16);
        assert space.passable(560,400,720,400,16)&&!space.passable(560,400,1040,400,16);
        space.crowds.endpoints(80,400,1040,400,16);
        assert !space.passable(80,400,720,400,16):"stale endpoint permission";
        pristine();group=formation(0);
        for(int x=496;x<=624;x+=16)for(int y=384;y<=416;y+=16){
            var v=new Flyer(UnitTypes.flare,us,x,y);Groups.unit.add(v);group.add(v);
        }
        for(var v:group)us.data().tree().insert(v);
        int tick=0;
        for(var dest:new Vec2[]{new Vec2(560,400),goal}){
            for(int i=0;i<450&&!u.within(dest,12);i++){
                air.update(us,tick++);assert !air.danger(u);air.steer(u,dest,12);u.advance();
            }
            assert u.within(dest,12):"cannot enter or exit formation "+u.x+","+u.y;
        }
        gun(560,400,110,false);air.update(us,tick);assert !air.steer(u,new Vec2(560,400),12):"crowd exemption bypassed AA";
    }
    static void geometry(){
        // Independent of map area: a long diagonal with overlapping guns and a bounded failed search.
        var map=new CourierPath(0,0,12000,12000);var path=new java.util.ArrayList<Vec2>();
        map.add(4100,4100,230);map.add(4300,4300,250);
        assert !map.clear(100,100,11600,11600,24);
        int work=map.plan(100,100,11600,11600,80,24,path,2048);
        assert !path.isEmpty()&&work<=2048:"long detour";
        var pos=new Vec2(100,100);
        for(int i=path.size()-1;i>=0;i--){
            var p=path.get(i);assert map.clear(pos.x,pos.y,p.x,p.y,24);pos.set(p);
        }
        assert pos.within(11600,11600,80);
        map.reset();map.add(11600,11600,100);
        assert map.plan(100,100,11600,11600,80,24,path,2048)==0&&path.isEmpty();
        map.reset();map.add(300,400,150);map.add(450,400,160);
        var exit=new Vec2();assert map.escape(375,400,24,exit);
        assert map.clear(exit.x,exit.y,exit.x,exit.y,24)&&Math.abs(exit.y-400)>130:"overlap exit";
    }
    public static void main(String[] args){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();Core.files=new MockFiles();
        Groups.init();content=new ContentLoader();state=new GameState();world=new World();net=new Net(null);
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();world.resize(160,100).fill();
        player=Player.create();player.team(us);state.set(GameState.State.playing);Time.delta=1;
        clearAndTraffic();guns();units();geometry();crowds();System.out.println("PASS: native courier steering, traffic, crowds, AA, fog, radius, escape and wait");
    }
}
