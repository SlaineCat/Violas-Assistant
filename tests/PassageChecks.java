package viola;

import arc.Core;
import arc.math.Angles;
import arc.math.geom.Vec2;
import arc.mock.*;
import arc.struct.Seq;
import arc.util.Time;
import mindustry.ai.UnitStance;
import java.util.concurrent.Executors;
import mindustry.ai.types.CommandAI;
import mindustry.ai.types.LogicAI;
import mindustry.async.PhysicsProcess;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.entities.EntityCollisions;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.net.Net;
import mindustry.type.UnitType;
import mindustry.world.Tile;
import static mindustry.Vars.*;

/** A turning one-tile passage with a return bend. No player's map or profile. */
public final class PassageChecks {
    private static final class Tank extends TankUnit { public boolean isAdded(){return true;} }
    private static final class Ship extends UnitWaterMove { public boolean isAdded(){return true;} }
    private static final Seq<Unit> group=new Seq<>();
    private static final BattleTraffic traffic=new BattleTraffic();
    private static final BattleFire fire=new BattleFire();
    private static final int T=tilesize;
    private static boolean open(int x,int y){
        return x<=16||x>=36||x<=21&&y==15||x==21&&y>=15&&y<=26||y==26&&x>=21&&x<=29||
            x==29&&y>=11&&y<=26||y==11&&x>=29;
    }
    private static void map(boolean sea){
        world.resize(54,40).fill();group.clear();traffic.reset();fire.reset();
        for(int x=0;x<54;x++)for(int y=0;y<40;y++){
            world.tiles.set(x,y,new Tile(x,y,sea&&open(x,y)?Blocks.water:Blocks.stone,Blocks.air,!sea&&!open(x,y)?Blocks.stoneWall:Blocks.air));
        }
        unitPhysics=new PhysicsProcess();unitPhysics.init();
        fire.update(Team.sharded,0);
    }
    private static Unit add(boolean sea,int x,int y){
        return add(sea?UnitTypes.risso:UnitTypes.precept,x,y);
    }
    private static Unit add(UnitType type,int x,int y){
        Unit u=type.naval?new Ship():new Tank();u.set(type,new CommandAI());
        u.team=Team.sharded;u.id=group.size+1;u.set(x*T,y*T);u.health=u.maxHealth=100;
        group.add(u);unitPhysics.add(u);return u;
    }
    private static void step(Seq<Unit> ordered,Vec2 goal,int tick){
        unitPhysics.begin();
        // Count the whole turn, including the native move toward the final click beyond the wall.
        float[] headings=new float[ordered.size];
        for(int i=0;i<ordered.size;i++)headings[i]=ordered.get(i).rotation;
        traffic.before(ordered);
        for(Unit u:ordered)u.movePref(new Vec2(goal).sub(u).limit(u.speed()));
        traffic.steer(ordered,fire,tick);
        for(int i=0;i<ordered.size;i++){
            Unit u=ordered.get(i);
            float turn=Angles.angleDist(headings[i],u.rotation),limit=u.type.rotateSpeed*u.speedMultiplier*Time.delta;
            assert turn<=limit+.001f:u.type+" #"+u.id+" tick="+tick+" turn="+turn+" limit="+limit;
            u.move(u.vel.x*Time.delta,u.vel.y*Time.delta);u.vel.scl(1-u.type.drag*Time.delta);
            assert u.canPassOn():"crossed solid terrain";
        }
    }
    private static void cross(boolean sea,int n){
        map(sea);Vec2 goal=new Vec2(45*T,15*T);Vec2 queue=new Vec2(46*T,21*T);
        Unit[] saved=new Unit[n];CommandAI[] controllers=new CommandAI[n];
        for(int i=0;i<n;i++){
            Unit u=add(sea,12-i/3*4,11+i%3*4);saved[i]=u;controllers[i]=u.command();
            u.command().commandPosition(goal);u.command().commandQueue(queue);
        }
        int tick=0,sliding=0;
        for(;tick<3300;tick++){
            Unit first=saved[0];float x=first.x,y=first.y;
            step(group,goal,tick);
            for(Unit unit:saved)assert open(unit.tileX(),unit.tileY()):"left the passage";
            if(!sea&&n==1){
                // Measure real displacement without contact from other units. Ignore tiny centering nudges.
                float error=Angles.angleDist(first.rotation,Angles.angle(first.x-x,first.y-y));
                sliding=first.dst(x,y)>.25f*first.speed()&&error>35?sliding+1:0;
                assert sliding<6:"precept sliding at tick="+tick+" angle="+error+" @ "+first.x/T+","+first.y/T;
            }
            if(group.count(u->u.x>=37*T)==n)break;
        }
        for(int i=0;i<n;i++){
            Unit u=saved[i];assert u.controller()==controllers[i]&&u.command().targetPos.equals(goal)&&u.command().commandQueue.first()==queue;
            assert u.x>=37*T:"stalled "+u.type+" #"+i+" @ "+u.x/T+","+u.y/T;
        }
        System.out.println("PASS: single-order switchback "+(sea?"naval":"tank")+" "+n+"/"+n+", ticks="+tick);
    }
    private static void turnFromRest(boolean sea){
        map(sea);Unit u=add(sea,21,16);Vec2 goal=new Vec2(45*T,15*T);
        u.rotation=0;u.command().commandPosition(goal);
        // The channel runs north while the click pulls east. Both start broadside, at rest.
        int advancingTurns=0;
        for(int tick=0;tick<180&&u.y<20*T;tick++){
            float heading=u.rotation,y=u.y;
            step(group,goal,tick);
            float error=Angles.angleDist(u.rotation,90);
            if(!sea&&error>50){
                assert u.vel.len()<.05f&&u.dst(21*T,16*T)<.25f:"precept pushed before alignment, error="+error;
            }
            if(error>20&&error<Angles.angleDist(heading,90)&&u.y-y>.1f*u.speed())advancingTurns++;
        }
        assert u.y>=20*T&&Angles.angleDist(u.rotation,90)<15:u.type+" failed to turn north, heading="+u.rotation;
        assert advancingTurns>=3:u.type+" failed to advance during turn, advancing turns="+advancingTurns;
    }
    private static void smallTankSpacing(){
        map(false);Vec2 goal=new Vec2(45*T,15*T);
        Unit front=add(UnitTypes.stell,21,19),rear=add(UnitTypes.stell,21,16);
        front.rotation=0;rear.rotation=90;
        for(Unit u:group)u.command().commandPosition(goal);
        // The rear tank closes on a turning leader. Keep more than the old 2 * 0.6 hull radii + 1.
        float closest=Float.POSITIVE_INFINITY;
        for(int tick=0;tick<240&&rear.y<21*T;tick++){
            step(group,goal,tick);
            closest=Math.min(closest,rear.dst(front));
        }
        assert rear.y>=21*T&&front.y>rear.y:"small column stalled or overtook in a single lane";
        assert closest>front.hitSize*1.2f+1:"small tank spacing="+closest;
    }
    private static void mixed(boolean selectBoth){
        map(false);Vec2 goal=new Vec2(45*T,15*T);
        // Slow has the lower ID and shorter approach, but fast has a clear line and an earlier ETA.
        Unit slow=add(UnitTypes.conquer,12,20),fast=add(UnitTypes.stell,8,15);
        slow.rotation=slow.angleTo(16*T,15*T);fast.rotation=0;
        float a=slow.dst(16*T,15*T),b=fast.dst(16*T,15*T);
        assert a<b&&a/slow.speed()>b/fast.speed();
        CommandAI idle=fast.command();
        var orders=new BattleOrders();
        var selected=selectBoth?group:Seq.with(slow);
        orders.begin(selected,Team.sharded);
        for(Unit u:selected){u.command().commandPosition(goal);u.lastCommanded=player.coloredName();}
        mindustry.gen.Groups.unit.add(slow);mindustry.gen.Groups.unit.add(fast);
        try{
            int fastAt=-1,slowAt=-1;
            for(int tick=0;tick<600&&slowAt<0;tick++){
                var ordered=orders.current(Team.sharded);
                assert ordered.size==selected.size&&ordered.contains(slow,true)&&ordered.contains(fast,true)==selectBoth;
                assert !selectBoth||ordered.first()==fast:"small tank lost first search budget";
                if(ordered.first()!=slow)ordered.reverse(); // Verify entry priority even when the slow tank is scanned first.
                step(ordered,goal,tick);
                if(fast.x>=19*T&&fastAt<0)fastAt=tick;
                if(slow.x>=19*T)slowAt=tick;
                if(!selectBoth){
                    assert fast.controller()==idle&&idle.targetPos==null&&idle.commandQueue.isEmpty():"idle tank given an order";
                    assert fast.vel.isZero()&&fast.rotation==0&&fast.x==8*T&&fast.y==15*T:"idle tank moved";
                }
            }
            assert slowAt>=0:"large tank never entered the passage";
            assert !selectBoth||fastAt>=0&&fastAt<slowAt:"entry ticks fast="+fastAt+" slow="+slowAt;
        }finally{mindustry.gen.Groups.unit.remove(fast);mindustry.gen.Groups.unit.remove(slow);}
    }
    private static void pullOff(){
        map(false);Vec2 goal=new Vec2(45*T,15*T);
        Unit slow=add(UnitTypes.conquer,12,15),fast=add(UnitTypes.stell,4,15);
        slow.rotation=90;fast.rotation=0;
        for(Unit u:group)u.command().commandPosition(goal);
        boolean cleared=false,passed=false;
        for(int tick=0;tick<750&&slow.x<19*T;tick++){
            step(group,goal,tick);
            if(fast.x<slow.x&&Math.abs(slow.y-15*T)>(slow.hitSize+fast.hitSize)*.6f)cleared=true;
            if(fast.x>18*T&&slow.x<16*T)passed=true;
        }
        assert cleared&&passed&&slow.x>=19*T:"no active pull-off / rejoin: "+cleared+" "+passed+" "+slow.x/T;
        map(false);
        slow=add(UnitTypes.conquer,12,15);fast=add(UnitTypes.stell,4,15);
        var pull=new BattleYield();
        assert !pull.plan(slow,fast,1,0,group,(u,x,y)->Math.abs(y-15*T)>T?1:0,0):"yield under fire";
        assert pull.plan(slow,fast,1,0,group,(u,x,y)->0,0);
        assert !pull.move(slow,new BattleDrive(),(u,x,y)->1,1):"continued into new threat";
    }
    @SuppressWarnings("unchecked")
    private static void occupiedShoulder(){
        map(false);
        Unit slow=add(UnitTypes.conquer,12,15),fast=add(UnitTypes.stell,4,15);
        var pair=Seq.with(slow,fast);
        Unit idle=add(UnitTypes.stell,12,20);
        var units=mindustry.gen.Groups.unit;
        units.resize(0,0,54*T,40*T);
        units.add(idle);units.tree().insert(idle);
        var pull=new BattleYield();
        try{
            BattleTraffic.Risk oneSide=(u,x,y)->y<15*T?1:0;
            assert !pull.plan(slow,fast,1,0,pair,oneSide,0):"idle vehicle at pull-off";
            units.tree().clear();
            assert !pull.ready(1)&&pull.ready(30);
            assert pull.plan(slow,fast,1,0,pair,oneSide,30):"freed shoulder not reconsidered";
            units.tree().insert(idle);
            assert !pull.move(slow,new BattleDrive(),oneSide,31):"moved into newly occupied shoulder";
            assert idle.vel.isZero()&&idle.command().targetPos==null;
        }finally{units.tree().clear();units.remove(idle);}
        Vec2 goal=new Vec2(45*T,15*T);
        for(Unit u:pair)u.command().commandPosition(goal);
        slow.rotation=90;
        step(pair,goal,0);
        assert slow.vel.y>0:"expected a pull-off";
        slow.command().commandQueue(new Vec2(46*T,16*T));
        step(pair,goal,1);
        assert slow.vel.isZero()&&slow.command().commandQueue.size==1:"stale yield after queued order";
    }
    private static void fork(boolean queued,boolean fog,boolean seal){
        map(false);
        for(int x=17;x<=20;x++)world.tiles.set(x,19,new Tile(x,19,Blocks.stone,Blocks.air,Blocks.air));
        Vec2 goal=new Vec2(45*T,15*T);
        Unit slow=add(UnitTypes.stell,18,15),fast=add(UnitTypes.stell,13,15);
        for(Unit u:group)u.command().commandPosition(goal);
        if(queued)fast.command().commandQueue(new Vec2(47*T,16*T));
        state.rules.fog=fog;
        boolean upper=false,closed=false;
        try{
            for(int tick=0;tick<240;tick++){
                // Hold the front vehicle in the lower aisle while the rear one approaches.
                slow.set(18*T,15*T);slow.vel.setZero();
                step(group,goal,tick);
                if(seal&&!closed&&fast.rotation>10&&fast.rotation<100){
                    world.tiles.set(19,19,new Tile(19,19,Blocks.stone,Blocks.air,Blocks.stoneWall));
                    closed=true;
                }
                upper|=fast.tileY()==19&&fast.tileX()>=17;
            }
            assert closed==seal;
            assert upper==(!queued&&!fog&&!seal):"branch="+upper+" queued="+queued+" fog="+fog+" at "+fast.x/T+","+fast.y/T;
        }finally{state.rules.fog=false;}
    }
    private static void committedCorner(){
        map(false);Vec2 goal=new Vec2(45*T,15*T);
        Unit lead=add(UnitTypes.conquer,21,15),fast=add(UnitTypes.stell,16,15);
        lead.rotation=90;fast.rotation=0;
        for(Unit u:group)u.command().commandPosition(goal);
        step(group,goal,0);
        assert lead.vel.y>0:"a faster follower cannot pass inside a one-tile elbow";
        for(int tick=1;tick<90;tick++){
            step(group,goal,tick);
            assert lead.dst(fast)>=(lead.hitSize+fast.hitSize)*.6f:"rear crowded the elbow";
        }
        assert lead.y>17*T;
    }
    private static void largeOrder(boolean reverse){
        map(false);Vec2 goal=new Vec2(45*T,15*T);
        // Keep positions fixed to isolate admission from the physics of 128 bodies.
        for(int i=0;i<127;i++)add(UnitTypes.conquer,12,20);
        Unit fast=add(UnitTypes.stell,8,15);
        if(reverse)group.reverse();
        for(Unit u:group)u.command().commandPosition(goal);
        for(int i=0;i<85;i++){
            traffic.before(group);traffic.steer(group,fire,i);
        }
        assert fast.vel.x>0;
        for(Unit u:group)if(u!=fast)assert u.vel.isZero():"missed departure comparison #"+u.id;
        fast.command().clearCommands();
        for(int i=85;i<115;i++){
            traffic.before(group);traffic.steer(group,fire,i);
        }
        assert group.count(u->u!=fast&&u.vel.len2()>0)>0:"waiting after fast order cancelled";
    }
    private static void capitalTurns(float dt){
        map(true);Vec2 goal=new Vec2(45*T,15*T);
        Unit ship=add(UnitTypes.omura,12,15);
        ship.command().commandPosition(goal);
        Time.delta=dt;
        try{
            for(int i=0;i*dt<3000&&ship.x<37*T;i++)step(group,goal,(int)(i*dt));
            assert ship.x>=37*T:"capital ship orbit at "+ship.x/T+","+ship.y/T+" dt="+dt;
        }finally{Time.delta=1;}
    }
    private static void interrupted(){
        map(false);Unit u=add(false,12,15);var ai=u.command();Vec2 goal=new Vec2(45*T,15*T);
        ai.commandPosition(goal);traffic.steer(group,fire,1);assert u.vel.x>0;
        ai.commandPosition(new Vec2(4*T,15*T));u.vel.set(-.2f,0);traffic.steer(group,fire,2);
        assert u.vel.x==-.2f&&u.vel.y==0:"turn back on a replacement move";
        ai.commandPosition(goal);u.vel.setZero();traffic.steer(group,fire,3);assert u.vel.x>0;
        ai.setStance(UnitStance.holdPosition);u.vel.setZero();traffic.steer(group,fire,4);assert u.vel.isZero();
        ai.disableStance(UnitStance.holdPosition);ai.clearCommands();traffic.steer(group,fire,5);assert u.vel.isZero();
        ai.commandPosition(goal);traffic.steer(group,fire,6);assert u.vel.x>0;
        u.controller(new LogicAI());u.vel.setZero();traffic.steer(group,fire,7);assert u.vel.isZero();
        map(true);u=add(true,15,15);u.command().commandPosition(goal);
        world.tiles.set(20,15,new Tile(20,15,Blocks.stone,Blocks.air,Blocks.air));world.tileChanges++;
        var flow=new PassageFlow();
        assert flow.select(group,0).size==1:"no water connection, never cross land";
        world.tiles.set(20,15,new Tile(20,15,Blocks.water,Blocks.air,Blocks.air));world.tileChanges++;
        assert flow.select(group,10).size==1;
        assert flow.select(group,35).size==1;
        assert flow.select(group,65).isEmpty():"recheck reopened channel";
        flow.reset();u.set(11*T,12*T);u.command().commandPosition(new Vec2(5*T,17*T));
        assert flow.select(group,0).size==1:"native formation on a clear approach";
        u.command().commandPosition(goal);assert flow.select(group,1).isEmpty();
        u.vel.set(-8,0);flow.guide(new BattleDrive());assert u.vel.x==-8:"keep external impulse";
        flow.reset();u.dead=true;assert flow.select(group,0).size==1:"dead unit not steered";
    }
    /** The fork is well BEFORE the first gun. Do not enter a cul-de-sac just because the
     * currently cheaper lane is free for another 20 tiles. */
    private static void earlyFork(boolean safe,boolean avoid,boolean sea){
        map(sea);world.resize(104,70).fill();
        for(int x=0;x<104;x++)for(int y=0;y<70;y++){
            boolean pass=x<24||x>79||y==24||safe&&y==56;
            world.tiles.set(x,y,new Tile(x,y,sea&&pass?Blocks.water:Blocks.stone,Blocks.air,!sea&&!pass?Blocks.stoneWall:Blocks.air));
        }
        unitPhysics=new PhysicsProcess();unitPhysics.init();
        var gun=Blocks.duo.newBuilding().create(Blocks.duo,Team.crux);
        gun.tile=world.tile(62,17);gun.tile.build=gun;gun.tile.updateBlockReference(Blocks.duo);
        gun.set(62*T,17*T);gun.handleItem(gun,Items.copper);gun.efficiency=1;mindustry.gen.Groups.build.add(gun);
        fire.reset();fire.update(Team.sharded,0);var edge=new BattleWall(traffic.drive);
        Unit u=add(sea,8,28);Vec2 goal=new Vec2(93*T,28*T);
        u.command().commandPosition(goal);boolean exposed=false,upper=false;
        for(int tick=0;tick<4000&&!u.within(goal,2*T);tick++){
            traffic.before(group);
            u.movePref(new Vec2(goal).sub(u).limit(u.speed()));
            traffic.steer(group,fire,tick,avoid);if(avoid)edge.steer(group,fire);
            u.move(u.vel.x,u.vel.y);u.vel.scl(1-u.type.drag);
            upper|=u.tileX()==44&&u.tileY()==56;
            exposed|=u.within(gun,fire.guns().get(0).range()+u.hitSize/2);
            assert u.canPassOn();
        }
        assert u.within(goal,2*T):"fork stalled "+u.type+" at "+u.x/T+", "+u.y/T;
        assert upper==(safe&&avoid)&&exposed!=upper:"detour="+upper+", exposed="+exposed;
        mindustry.gen.Groups.build.clear();
    }
    public static void main(String[] args){
        headless=true;Core.graphics=new MockGraphics();Core.app=new MockApplication();Core.settings=new MockSettings();Core.files=new MockFiles();
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();net=new Net(null);
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();collisions=new EntityCollisions();
        player=Player.create();player.team(Team.sharded);state.set(GameState.State.playing);Time.delta=1;
        mainExecutor=Executors.newSingleThreadExecutor();
        try{
            turnFromRest(false);turnFromRest(true);smallTankSpacing();mixed(true);mixed(false);
            pullOff();occupiedShoulder();fork(false,false,false);fork(true,false,false);fork(false,true,false);fork(false,false,true);
            committedCorner();largeOrder(false);largeOrder(true);
            capitalTurns(2);capitalTurns(.5f);
            cross(false,1);cross(false,8);cross(true,6);interrupted();
            for(boolean sea:new boolean[]{false,true}){earlyFork(true,true,sea);earlyFork(false,true,sea);earlyFork(true,false,sea);}
        }finally{mainExecutor.shutdown();}
    }
}
