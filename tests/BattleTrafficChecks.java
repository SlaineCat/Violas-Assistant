package viola;

import arc.Core;
import arc.Events;
import arc.math.geom.Vec2;
import arc.mock.*;
import arc.struct.Seq;
import arc.util.Time;
import mindustry.ai.UnitStance;
import mindustry.ai.types.CommandAI;
import mindustry.ai.types.LogicAI;
import mindustry.async.PhysicsProcess;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.entities.EntityCollisions;
import mindustry.game.Team;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.gen.Groups;
import mindustry.net.Net;
import mindustry.net.NetConnection;
import mindustry.net.ValidateException;
import mindustry.input.InputHandler;
import mindustry.world.Tile;

import static mindustry.Vars.*;

/** In-memory fixtures. Native moveAt, tile collisions and unit separation; no path thread, network or game files. */
public final class BattleTrafficChecks {
    static class Walker extends MechUnit { public boolean isAdded(){return true;} }
    static class Boat extends UnitWaterMove { public boolean isAdded(){return true;} }
    static final BattleTraffic traffic=new BattleTraffic();
    static final BattleTraffic.Risk safe=(u,x,y)->0;
    static final Seq<Unit> units=new Seq<>();
    static final int mid=20,T=tilesize;
    static int clock;

    static void map(boolean sea,boolean alternate){
        traffic.reset();units.clear();clock=0;state.rules.fog=false;
        world.resize(48,42).fill();
        unitPhysics=new PhysicsProcess();unitPhysics.init();
        for(int i=0;i<48;i++)for(int j=0;j<42;j++){
            boolean blocked=i>=18 && i<=22 && j!=mid && !(alternate && (j==23 || j==24));
            world.tiles.set(i,j,new Tile(i,j,sea && !blocked?Blocks.water:Blocks.stone,Blocks.air,!sea && blocked?Blocks.stoneWall:Blocks.air));
        }
    }

    static Unit add(boolean sea,int x,int y,int goal){
        return add(sea,x,y,goal,sea?UnitTypes.risso:UnitTypes.dagger);
    }
    static Unit add(boolean sea,int x,int y,int goal,mindustry.type.UnitType type){
        Unit u=sea?new Boat():new Walker();
        u.set(type,new CommandAI());u.team=Team.sharded;
        u.set(x*T,y*T);u.health=u.maxHealth=100;u.id=units.size+1;
        u.command().commandPosition(new Vec2(goal*T,mid*T));units.add(u);unitPhysics.add(u);return u;
    }

    static void step(BattleTraffic.Risk risk){
        unitPhysics.begin();
        for(Unit u:units)u.moveAt(new Vec2(u.command().targetPos).sub(u.x,u.y).limit(u.speed()));
        traffic.update(units,risk,++clock);
        for(Unit u:units){
            u.move(u.vel.x,u.vel.y);u.vel.scl(1-u.type.drag);
            assert u.canPassOn():"solid tile";
        }
    }

    static void column(boolean sea){
        map(sea,false);
        Unit a=add(sea,13,19,38),b=add(sea,13,21,38),c=add(sea,11,20,38);
        Vec2 mark=new Vec2(320,260);b.command().commandQueue.add(mark);
        CommandAI ai=b.command();Vec2 target=ai.targetPos;
        int last=-1,entered=0;
        boolean[] inside=new boolean[4];
        for(int i=0;i<400;i++){
            step(safe);
            for(Unit u:units)if(u.x>=18*T && !inside[u.id]){
                assert Math.abs(u.y-mid*T)<1.5f:"missed gap "+u.x+","+u.y+" size="+u.hitSize+" tick="+clock;
                assert last<0 || i-last>=3:"entered simultaneously";
                last=i;entered++;inside[u.id]=true;
            }
            if(a.x>24*T && b.x>24*T && c.x>24*T)break;
        }
        assert entered==3 && clock<400:"column stuck: "+sea+" "+a.x+" "+b.x+" "+c.x;
        assert b.controller()==ai && ai.targetPos==target && ai.commandQueue.first()==mark;
        System.out.println((sea?"naval":"land")+" 3/3, ticks="+clock);
    }

    static void capitalShips(){
        map(true,false);
        Unit first=add(true,14,19,45,UnitTypes.sei),next=add(true,10,21,45,UnitTypes.sei);
        while(clock<900&&Math.min(first.x,next.x)<24*T)step(safe);
        assert clock<900:"large ships blocked at "+first.x+", "+first.y+" / "+next.x+", "+next.y;
        System.out.println("Sei 2/2, ticks="+clock);
    }
    static void mergeByArrival(){
        map(true,false);
        Unit slow=add(true,13,22,38,UnitTypes.retusa),fast=add(true,12,20,38,UnitTypes.risso);
        slow.rotation=fast.rotation=0;
        step(safe);
        assert slow.vel.isZero()&&fast.vel.x>0:"slower side approach took the lane";
        while(clock<500&&slow.x<24*T)step(safe);
        assert slow.x>=24*T&&fast.x>slow.x:"failed to resume after a faster ship passed";
    }
    static void opposing(){
        map(false,false);
        Unit a=add(false,15,20,38),b=add(false,25,20,3);
        float min=100;
        for(int i=0;i<350;i++){
            step(safe);min=Math.min(min,a.dst(b));
            if(a.x>25*T && b.x<15*T)break;
        }
        assert clock<350 && min>=a.hitSize*1.2f:"head-on: "+min+" "+a.x+" "+b.x;
        System.out.println("opposing 2/2, ticks="+clock+", minimum separation="+min);
    }

    static void vertical(){
        map(false,false);
        for(int i=0;i<48;i++)for(int j=0;j<42;j++){
            boolean wall=j>=18 && j<=22 && i!=mid && i!=mid+1;
            world.tiles.set(i,j,new Tile(i,j,Blocks.stone,Blocks.air,wall?Blocks.stoneWall:Blocks.air));
        }
        Unit a=add(false,19,13,38),b=add(false,22,13,38);
        a.command().commandPosition(new Vec2(19*T,37*T));b.command().commandPosition(new Vec2(22*T,37*T));
        boolean parallel=false;
        while(clock<300 && Math.min(a.y,b.y)<27*T){
            step(safe);
            if(Math.min(a.y,b.y)>18*T && Math.max(a.y,b.y)<22*T && b.x-a.x>=a.physicSize())parallel=true;
        }
        assert parallel && clock<300:"two usable lanes";
        assert b.x-a.x>T:"resume native spreading after exit";
    }

    static void jam(){
        map(false,false);
        Unit a=add(false,17,19,38),b=add(false,17,21,38);
        for(int x=15;x>=11;x-=2){add(false,x,19,38);add(false,x,21,38);}
        // Simulate pathfinder pushing into a wall before the next frame's steering.
        a.move(T,0);b.move(T,0);
        int crossed=0;
        while(clock<500 && crossed<8){
            step(safe);crossed=0;
            for(Unit u:units)if(u.x>24*T)crossed++;
        }
        assert crossed==8:"jam: "+crossed;
        System.out.println("jammed 8/8, ticks="+clock);
    }

    static void split(BattleTraffic.Risk risk,boolean wide,boolean manual){
        map(false,true);
        add(false,13,20,38);Unit b=add(false,12,20,38);
        if(manual)b.command().commandQueue.add(new Vec2(340,180));
        boolean diverted=false;
        while(clock<400 && b.x<25*T){
            step(risk);
            if(b.x>=18*T && b.x<=22*T && b.y>=22*T)diverted=true;
        }
        assert clock<400 && wide==diverted:"split="+diverted+" expected="+wide+" "+b.x+","+b.y;
        assert Math.abs(b.y-20*T)<T:"rejoin";
    }

    static void guarded(int x,int offset,boolean alternate){
        map(false,false);
        if(alternate)for(int i=18;i<=22;i++)for(int j=10;j<=12;j++)
            world.tiles.set(i,j,new Tile(i,j,Blocks.stone,Blocks.air,Blocks.air));
        var gun=Blocks.duo.newBuilding().create(Blocks.duo,Team.crux);
        gun.tile=world.tile(x,mid+offset);gun.tile.build=gun;gun.tile.updateBlockReference(Blocks.duo);
        gun.set(gun.tile.worldx(),gun.tile.worldy());gun.handleItem(gun,Items.copper);gun.efficiency=1;Groups.build.add(gun);
        var fire=new BattleFire();var edge=new BattleWall();fire.update(Team.sharded,0);
        var u=add(false,11,mid,46);float range=fire.guns().get(0).range()+u.hitSize/2;
        assert fire.danger(u,21*T,mid*T)>0&&u.dst(gun)>range&&u.command().targetPos.dst(gun)>range:
            "fixture: "+fire.danger(u,21*T,mid*T)+" dps, range="+range+", start="+u.dst(gun)+", end="+u.command().targetPos.dst(gun);
        boolean exposed=false;
        for(int tick=0;tick<1000&&!u.within(u.command().targetPos,T);tick++){
            u.moveAt(new Vec2(u.command().targetPos).sub(u.x,u.y).limit(u.speed()));
            traffic.steer(units,fire,tick);edge.steer(units,fire);
            u.move(u.vel.x,u.vel.y);u.vel.scl(1-u.type.drag);
            exposed|=u.dst(gun)<range;
            if(alternate)assert !exposed:"queue pushed through wall: "+tick+", "+u.dst(gun)+" / "+range;
        }
        assert exposed!=alternate&&u.within(u.command().targetPos,T):"guarded passage "+alternate+" at "+u.x+", "+u.y;
        Groups.build.clear();
    }

    static void ownership(){
        map(false,false);
        Unit a=add(false,4,20,38);a.vel.set(.4f,.25f);
        traffic.update(units,safe,1);assert a.vel.equals(new Vec2(.4f,.25f)):"open ground";
        a.set(13*T,19*T);a.vel.setZero();traffic.update(units,safe,10);assert a.vel.y>0;
        a.command().commandPosition(new Vec2(2*T,19*T));a.vel.setZero();traffic.update(units,safe,11);assert a.vel.isZero();
        a.command().commandPosition(new Vec2(38*T,20*T));a.command().stances.set(UnitStance.holdPosition.id);
        traffic.update(units,safe,12);assert a.vel.isZero();
        a.command().stances.clear();state.rules.fog=true;fogControl=null;traffic.update(units,safe,13);assert a.vel.isZero();
        state.rules.fog=false;a.dead=true;traffic.update(units,safe,22);assert a.vel.isZero();
        a.dead=false;a.controller(new LogicAI());traffic.update(units,safe,23);assert a.vel.isZero();
        world=null;traffic.steer(units,null,24);traffic.reset();
    }

    static class Room extends Net {
        boolean client,online=true;
        Room(){super(null);}
        @Override public boolean active(){return online;}
        @Override public boolean server(){return online;} // X can report a server even when connected
        @Override public boolean client(){return client;}
        @Override public void send(Object packet,boolean reliable){}
        @Override public void sendExcept(NetConnection except,Object packet,boolean reliable){}
    }
    static Player peer(Team team){
        Player p=Player.create();p.name=player.name;p.color.set(player.color);p.team(team);
        p.con=new NetConnection("fixture"){
            @Override public void send(Object packet,boolean reliable){}
            @Override public void close(){}
        };
        p.con.player=p;p.add();return p;
    }
    static void order(Player sender,Unit u,Building target){
        order(sender,u,target,target==null?new Vec2(38*T,mid*T):null,false);
    }
    static void order(Player sender,Unit u,Building target,Vec2 pos,boolean append){
        int[] ids={u.id};
        if(sender==player)Call.commandUnits(player,ids,target,null,pos,append,true);
        else{
            var rpc=new CommandUnitsCallPacket();
            rpc.player=player; // Only the connection identifies the sender on the server.
            rpc.unitIds=ids;rpc.buildTarget=target;rpc.posTarget=pos;rpc.queueCommand=append;rpc.finalBatch=true;
            rpc.handleServer(sender.con);
        }
    }
    static void advance(Unit u){
        // Exercise the game's actual package-private path completion, including Vec2 copies.
        try{
            var finish=CommandAI.class.getDeclaredMethod("finishPath");
            finish.setAccessible(true);finish.invoke(u.command());
        }catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }
    static void queued(BattleOrders orders,Player ally,Player other,Unit u,Building gun){
        Team us=u.team;CommandAI ai=u.command();
        Vec2 b=new Vec2(27*T,mid*T),c=new Vec2(28*T,mid*T),d=new Vec2(29*T,mid*T);
        order(ally,u,null);order(player,u,null,b,true);
        assert ai.commandQueue.size==1&&orders.current(us).isEmpty():"host cannot claim the teammate's A";
        advance(u);
        assert b.equals(ai.targetPos)&&b!=ai.targetPos&&orders.current(us).first()==u:"host owns B";
        order(player,u,null);order(ally,u,null,b,true);
        assert orders.current(us).first()==u:"teammate appending B must not revoke host A";
        advance(u);assert b.equals(ai.targetPos)&&orders.current(us).isEmpty();

        order(ally,u,null);order(ally,u,null,b,true);order(player,u,null,b.cpy(),true);
        assert ai.commandQueue.size==1&&orders.current(us).isEmpty():"rejected duplicate cannot adopt A";
        order(player,u,null,c,true);order(ally,u,null,c.cpy(),true);order(ally,u,null,d,true);
        order(player,u,gun,null,true);order(ally,u,gun,null,true);
        assert ai.commandQueue.size==4&&orders.current(us).isEmpty();
        advance(u);assert b.equals(ai.targetPos)&&orders.current(us).isEmpty():"pre-existing B";
        advance(u);assert c.equals(ai.targetPos)&&orders.current(us).first()==u:"host C survives duplicate";
        advance(u);assert d.equals(ai.targetPos)&&orders.current(us).isEmpty():"teammate D";
        advance(u);assert ai.attackTarget==gun&&orders.current(us).first()==u:"queued host attack";
        order(ally,u,gun,null,true);
        assert ai.commandQueue.size==1&&orders.current(us).first()==u:"can append the current target once";
        advance(u);assert ai.attackTarget==gun&&orders.current(us).isEmpty():"same attack target, new issuer";

        order(player,u,null);
        for(int i=0;i<50;i++)order(i%2==0?ally:player,u,null,new Vec2(100+i,160),true);
        order(ally,u,null,d,true);
        assert ai.commandQueue.size==50&&orders.current(us).first()==u:"full queue must keep host A";
        for(int i=0;i<50;i++){
            advance(u);
            assert ai.targetPos.x==100+i&&orders.current(us).contains(u,true)==(i%2==1):"wrong owner at "+i;
        }
        order(ally,u,null);
        for(int i=0;i<50;i++)order(ally,u,null,new Vec2(100+i,160),true);
        order(player,u,null,d,true);
        assert ai.commandQueue.size==50&&orders.current(us).isEmpty():"full queue cannot grant host ownership";
        order(player,u,null,c,false);assert ai.commandQueue.isEmpty()&&orders.current(us).first()==u;
        order(ally,u,null,b,true);order(player,u,null,d,true);order(ally,u,null);
        assert ai.commandQueue.isEmpty()&&orders.current(us).isEmpty():"replacement drops all old legs";
        ai.clearCommands();order(player,u,null,d,true);
        assert ai.commandQueue.isEmpty()&&orders.current(us).first()==u:"append to idle starts immediately";

        // Run real invalid-target pruning without the map's pathfinder thread.
        u.controller(new CommandAI(){@Override public void defaultBehavior(){}});
        order(player,u,null);order(ally,u,null,b,true);order(player,u,gun,null,true);order(player,u,null,d,true);
        Events.fire(Trigger.beforeGameUpdate);
        gun.tile.build=null;u.command().updateUnit();gun.tile.build=gun;
        assert u.command().commandQueue.size==2&&orders.current(us).first()==u:"removed attack is not a promotion";
        advance(u);assert orders.current(us).isEmpty():"B kept its owner";
        advance(u);assert d.equals(u.command().targetPos)&&orders.current(us).first()==u:"D kept its owner";
        u.controller(new CommandAI());

        Core.settings.put(Multiplayer.scope,2);
        order(ally,u,null);order(player,u,null,b,true);order(other,u,null,c,true);order(ally,u,null,d,true);
        Events.fire(new PlayerLeave(ally));
        assert orders.current(us).isEmpty():"departed head";
        advance(u);assert orders.current(us).first()==u:"host B retained";
        advance(u);assert orders.current(us).first()==u:"same-name peer C retained";
        advance(u);assert orders.current(us).isEmpty():"departed tail";
        order(player,u,null);order(ally,u,null,b,true);order(other,u,null,c,true);
        other.team(Team.crux);Events.fire(new PlayerLeave(ally));
        assert orders.current(us).first()==u:"departed queued owner cannot revoke host";
        other.team(us);advance(u);assert orders.current(us).isEmpty();
        advance(u);assert orders.current(us).isEmpty():"returning to team cannot revive queued ownership";
        Core.settings.put(Multiplayer.scope,1);
        System.out.println("PASS: native queue promotion, duplicate moves/attacks, 50 alternating legs, departures");
    }
    static void hosted(){
        map(false,false);
        var room=new Room();net=room;netServer=new NetServer();
        var battle=new Battle();battle.installMotion();
        var orders=battle.orders;
        Team us=Team.sharded;
        player.name="same";player.add();
        Player ally=peer(us),other=peer(us),enemy=peer(Team.crux);
        assert control==null&&ally.coloredName().equals(player.coloredName());
        Unit a=add(false,13,19,38),b=add(false,12,21,38);
        Groups.unit.add(a);Groups.unit.add(b);
        var gun=Blocks.duo.newBuilding().create(Blocks.duo,Team.crux);
        gun.tile=world.tile(35,mid);gun.tile.build=gun;gun.tile.updateBlockReference(Blocks.duo);gun.set(35*T,mid*T);

        assert Multiplayer.movement()==1;
        queued(orders,ally,other,a,gun);
        order(ally,a,null);assert orders.current(us).isEmpty();
        order(player,a,null);order(ally,a,null);
        assert orders.current(us).isEmpty():"same tick and name, teammate wins";
        order(ally,a,null);order(player,a,null);
        assert orders.current(us).first()==a:"host command without local input";
        order(enemy,a,null);assert orders.current(us).first()==a:"ignored by native team check";
        var veto=(mindustry.net.Administration.ActionFilter)action->action.player!=ally;
        netServer.admins.addActionFilter(veto);
        try{order(ally,a,gun);throw new AssertionError("expected native veto");}
        catch(ValidateException refused){assert refused.player==ally;}
        netServer.admins.actionFilters.remove(veto,true);
        assert orders.current(us).first()==a&&a.command().attackTarget==null:"veto cannot revoke a host order";
        order(ally,a,gun);assert orders.current(us).isEmpty()&&a.command().attackTarget==gun;
        order(player,a,null);
        InputHandler.setUnitStance(ally,new int[]{a.id},UnitStance.holdFire,true);
        assert orders.current(us).isEmpty():"stance following pending movement";
        order(player,a,null);
        InputHandler.setUnitCommand(ally,new int[]{a.id},mindustry.ai.UnitCommand.moveCommand);
        assert orders.current(us).isEmpty():"switching command type cannot grant assistance";

        Core.settings.put(Multiplayer.scope,2);
        Unit victim=add(false,33,19,4);victim.team=Team.crux;Groups.unit.add(victim);
        var attack=new CommandUnitsCallPacket();
        attack.unitIds=new int[]{a.id,b.id,victim.id,-1};attack.unitTarget=victim;attack.finalBatch=true;
        attack.handleServer(ally.con);
        assert orders.current(us).size==2&&a.command().attackTarget==victim&&b.command().attackTarget==victim;
        order(ally,a,null);order(other,b,gun);
        assert orders.current(us).size==2&&b.command().attackTarget==gun;
        Events.fire(new PlayerLeave(other));
        assert orders.current(us).size==1&&orders.current(us).first()==a:"same-name owner left";
        a.vel.setZero();Events.fire(Trigger.beforeGameUpdate);Events.fire(Trigger.afterGameUpdate);
        assert a.vel.y>0:"remote move should actually steer toward the gap";
        order(other,a,gun);Events.fire(new PlayerLeave(ally));
        assert orders.current(us).first()==a&&a.command().attackTarget==gun:"new issuer owns attack";
        other.team(Team.crux);assert orders.current(us).isEmpty();
        other.team(us);assert orders.current(us).isEmpty():"no revival after team change";
        order(ally,a,null);ally.con.hasDisconnected=true;assert orders.current(us).isEmpty();
        ally.con.hasDisconnected=false;order(ally,a,null);
        Events.fire(new UnitControlEvent(other,a));assert orders.current(us).isEmpty();
        order(ally,a,null);a.controller(new LogicAI());assert orders.current(us).isEmpty();

        order(ally,b,null);b.team=Team.crux;assert orders.current(us).isEmpty();b.team=us;
        state.set(GameState.State.paused);
        order(ally,b,null);Events.fire(Trigger.update);
        assert orders.current(us).first()==b:"pause preserves a live order";
        Core.settings.put(BattleSettings.wall,false);Events.fire(Trigger.update);
        Core.settings.put(BattleSettings.wall,true);Events.fire(Trigger.update);
        assert orders.current(us).isEmpty():"settings while paused must invalidate the old order";
        state.set(GameState.State.playing);
        order(ally,b,null);Core.settings.put(Multiplayer.scope,1);Events.fire(Trigger.beforeGameUpdate);
        assert orders.current(us).isEmpty();
        order(player,b,null);Core.settings.put(Multiplayer.scope,0);Events.fire(Trigger.afterGameUpdate);
        assert orders.current(us).isEmpty();
        order(player,b,gun);assert orders.current(us).isEmpty()&&b.command().attackTarget==gun;
        Core.settings.put(Multiplayer.scope,2);Events.fire(Trigger.beforeGameUpdate);
        assert orders.current(us).isEmpty():"no adoption after re-enabling";
        order(ally,b,null);room.client=true;Events.fire(Trigger.beforeGameUpdate);
        assert orders.current(us).isEmpty();
        order(player,b,null);assert orders.current(us).isEmpty():"client must never steer";
        room.client=false;order(player,b,null);player.team(Team.crux);Events.fire(Trigger.beforeGameUpdate);
        player.team(us);assert orders.current(us).isEmpty();
        order(player,b,null);state.rules.editor=true;Events.fire(Trigger.beforeGameUpdate);
        state.rules.editor=false;assert orders.current(us).isEmpty();
        order(player,b,null);state.gameOver=true;Events.fire(Trigger.beforeGameUpdate);
        state.gameOver=false;assert orders.current(us).isEmpty();
        Core.settings.put(Multiplayer.scope,1);order(player,b,null);
        room.online=false;Events.fire(Trigger.beforeGameUpdate);
        assert orders.current(us).isEmpty():"host to single-player, same numeric scope";
        System.out.println("PASS: host and remote RPCs, identity, actual steering, veto, takeover and scope");
    }

    public static void main(String[] args){
        headless=true;Core.graphics=new MockGraphics();Core.app=new MockApplication();Core.settings=new MockSettings();Core.files=new MockFiles();
        Groups.init();content=new ContentLoader();state=new GameState();world=new World();net=new Net(null);
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();collisions=new EntityCollisions();
        player=Player.create();player.team(Team.sharded);state.set(GameState.State.playing);Time.delta=1;
        mainExecutor=java.util.concurrent.Executors.newSingleThreadExecutor();
        try{
            column(false);column(true);capitalShips();mergeByArrival();opposing();vertical();jam();
            split(safe,true,false);split((u,x,y)->y>22*T?50:0,false,false);
            split((u,x,y)->10,false,false); // same peak, extra time in fire
            split((u,x,y)->y<=21*T?10:Math.abs(x-20*T)<1?11:0,false,false); // lower total, higher peak
            split((u,x,y)->Float.NaN,false,false);
            split(safe,false,true);
            for(boolean alternate:new boolean[]{false,true}){guarded(24,19,alternate);guarded(31,16,alternate);}
            hosted();ownership();
        }finally{mainExecutor.shutdown();}
        System.out.println("PASS: narrow passage, alternative risk/dose, manual orders, visibility and interruption");
    }
}
