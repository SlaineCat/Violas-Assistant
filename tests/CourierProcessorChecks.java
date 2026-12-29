package viola;

import arc.Core;
import arc.mock.*;
import arc.struct.Seq;
import arc.util.io.*;
import java.io.*;
import java.util.Arrays;
import mindustry.ai.types.LogicAI;
import mindustry.content.Blocks;
import mindustry.content.UnitTypes;
import mindustry.core.*;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.logic.*;
import mindustry.net.Administration.ActionType;
import mindustry.net.Net;
import mindustry.world.Block;
import mindustry.world.blocks.logic.LogicBlock.*;
import static mindustry.Vars.*;

/** Run alone; isolated content, synthetic tiles and native processor configs only. */
public final class CourierProcessorChecks {
    private static final String route="""
        ubind @flare
        ulocate building core false @copper cx cy found core
        ucontrol itemTake core @phase-fabric 10 0 0
        ucontrol itemDrop dome1 10 0 0 0
        """;
    private static final String moving="""
        ubind @poly
        ulocate building core false @copper cx cy found core
        sensor n @unit @totalItems
        jump 7 greaterThan n 0
        ucontrol approach cx cy 4 0 0
        ucontrol itemTake core @silicon 10 0 0
        jump 0 always 0 0
        sensor x dome1 @x
        sensor y dome1 @y
        ucontrol move x y 0 0 0
        ucontrol itemDrop dome1 10 0 0 0
        end
        """;
    private static Building add(Block block,int x){
        var b=block.newBuilding().create(block,Team.sharded);
        b.tile=world.tile(x,10);b.tile.build=b;b.tile.updateBlockReference(block);
        b.x=b.tile.worldx();b.y=b.tile.worldy();b.enabled=true;b.efficiency=1;
        if(b.power!=null)b.power.status=1;
        b.team.data().getBuildings(block).add(b);
        return b;
    }
    private static final class Host extends Net {
        TileConfigCallPacket sent;
        int checks,events;
        boolean allow;
        Host(){super(null);}
        @Override public boolean active(){return true;}
        @Override public boolean server(){return true;}
        @Override public void send(Object packet,boolean reliable){
            assert reliable&&sent==null&&packet instanceof TileConfigCallPacket;
            sent=(TileConfigCallPacket)packet;
            assert sent.player==player&&events==1;
        }
        // Decode against a separate processor at the same tile, using just the stock client handler.
        void replay(LogicBuild p,LogicBuild peer,boolean link){
            assert checks==1&&events==1&&sent.build==p;
            assert link?sent.value instanceof Integer:Arrays.equals((byte[])sent.value,p.config());
            var bytes=new ByteArrayOutputStream();
            sent.write(new Writes(new DataOutputStream(bytes)));
            net=new Net(null){
                @Override public boolean active(){return true;}
                @Override public boolean client(){return true;}
                @Override public void send(Object packet,boolean reliable){throw new AssertionError("client rebroadcast");}
            };
            p.tile.build=peer;
            try{
                var received=new TileConfigCallPacket();
                received.read(new Reads(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))),bytes.size());
                received.handled();
                assert received.build==peer&&received.player==player;
                received.handleClient();
                assert Arrays.equals(peer.config(),p.config())&&peer.executor.links.length==p.executor.links.length;
                var targets=new Seq<Building>();CourierProcessors.targets(player.team(),targets);
                assert targets.isEmpty()&&CourierProcessors.preview(peer,false)==null;
            }finally{
                net=this;p.tile.build=p;sent=null;checks=events=0;
            }
        }
    }
    private static void hosted(){
        state.rules.sector=mindustry.content.Planets.serpulo.sectors.first();
        var launch=(LogicBuild)add(Blocks.microProcessor,70);
        assert LaunchProcessor.preview(launch).apply()&&LaunchProcessor.active(launch);
        var launchRestore=LaunchProcessor.preview(launch);
        var p=(LogicBuild)add(Blocks.logicProcessor,55);
        var dome=add(Blocks.overdriveDome,60);
        var speed=add(Blocks.overdriveProjector,51);
        p.links.add(new LogicLink(60,10,"dome1",true));
        p.links.add(new LogicLink(56,10,"sorter1",false));
        p.updateCode(route);
        var peer=(LogicBuild)p.block.newBuilding().create(p.block,p.team);
        peer.tile=p.tile;peer.set(p);peer.readCompressed(p.config(),true);
        var solo=CourierProcessors.preview(p,true);
        Core.settings.put(Multiplayer.delivery,true);
        var host=new Host();net=host;netServer=new NetServer();mindustry.gen.Groups.sync.add(player);
        CourierProcessors.install(new Courier());
        var guest=Player.create();guest.team(p.team);guest.name=player.name;
        var replies=new Seq<TileConfigCallPacket>();
        guest.con=new mindustry.net.NetConnection("peer"){
            @Override public void send(Object o,boolean reliable){
                assert reliable;replies.add((TileConfigCallPacket)o);
            }
            @Override public void close(){}
        };
        guest.con.player=guest;
        byte[] marked=mindustry.world.blocks.logic.LogicBlock.compress(CourierLogic.mark(route),p.relativeConnections());
        assert netServer.admins.allowAction(guest,ActionType.placeBlock,p.tile,a->{a.block=p.block;a.config=p.config();});
        assert !netServer.admins.allowAction(guest,ActionType.placeBlock,p.tile,a->{a.block=p.block;a.config=marked;});
        assert !netServer.admins.allowAction(guest,ActionType.configure,p.tile,a->a.config=marked);
        assert netServer.admins.allowAction(guest,ActionType.configure,p.tile,a->a.config=speed.pos());
        Core.settings.put(Multiplayer.delivery,false);
        assert !netServer.admins.allowAction(guest,ActionType.placeBlock,p.tile,a->{a.block=p.block;a.config=marked;});
        guest.team(Team.crux);
        assert netServer.admins.allowAction(guest,ActionType.placeBlock,p.tile,a->{a.block=p.block;a.config=marked;});
        guest.team(p.team);Core.settings.put(Multiplayer.delivery,true);
        var ai=new LogicAI();
        var carrier=new UnitEntity(){@Override public boolean isAdded(){return true;}};
        carrier.set(UnitTypes.flare,ai);carrier.team=p.team;carrier.health=100;
        ai.controller=p;p.team.data().units.add(carrier);
        assert CourierDepot.claims(p).size()==1;
        netServer.admins.addActionFilter(a->{
            if(a.player==guest)return true;
            assert a.type==ActionType.configure&&a.tile==p.tile&&a.player==player;
            assert a.config instanceof byte[]||a.config instanceof Integer;
            host.checks++;return host.allow;
        });
        arc.Events.on(mindustry.game.EventType.ConfigEvent.class,e->{
            if(e.tile==p&&e.player!=guest){assert e.player==player;host.events++;}
        });
        assert !LaunchPlan.local()&&!LaunchProcessor.active(launch)&&!launchRestore.apply();
        assert LaunchProcessor.preview(p)==null&&CourierProcessors.preview(launch,false)==null;
        assert !solo.apply();
        var migrate=CourierProcessors.preview(p,true);assert migrate!=null;
        net=new Net(null){
            @Override public boolean active(){return true;}
            @Override public boolean server(){return true;}
            @Override public boolean client(){return true;}
        };
        assert !migrate.apply()&&CourierProcessors.preview(p,false)==null;
        net=host;
        Core.settings.put(Multiplayer.delivery,false);assert !migrate.apply();Core.settings.put(Multiplayer.delivery,true);
        state.rules.logicUnitControl=false;assert !migrate.apply();state.rules.logicUnitControl=true;
        player.team(Team.crux);assert !migrate.apply();player.team(Team.sharded);
        dome.team=Team.crux;assert !migrate.apply();dome.team=Team.sharded;
        p.links.add(new LogicLink(60,10,"dome2",true));assert CourierProcessors.preview(p,false)==null;p.links.pop();
        p.links.first().name="other1";assert CourierProcessors.preview(p,false)==null;p.links.first().name="dome1";
        assert host.checks==0&&!migrate.apply();
        assert host.checks==1&&host.events==0&&host.sent==null&&p.code.equals(route)&&ai.controlTimer>0;
        host.checks=0;host.allow=true;
        assert migrate.apply()&&!migrate.apply()&&ai.controlTimer==0;
        assert route.equals(CourierLogic.restore(p.code))&&p.links.size==2&&!p.links.peek().valid;
        host.replay(p,peer,false);
        // The client's optimistic link toggle arrives after the host enrolled the processor.
        var request=new TileConfigCallPacket();request.build=p;request.value=speed.pos();
        try{request.handleServer(guest.con);throw new AssertionError("remote delivery edit accepted");}
        catch(mindustry.net.ValidateException denied){assert denied.player==guest;}
        assert replies.size==1&&replies.first().build==p&&Arrays.equals((byte[])replies.first().value,p.config());
        assert p.links.size==2&&host.events==0&&host.sent==null;
        assert !netServer.admins.allowAction(guest,ActionType.configure,p.tile,a->a.config=marked);
        var restore=CourierProcessors.preview(p,false);
        host.allow=false;assert !restore.apply()&&p.code.equals(restore.before());
        assert host.checks==1&&host.events==0&&host.sent==null;
        host.allow=true;host.checks=0;
        p.onConfigureBuildTapped(speed);host.replay(p,peer,true);
        assert !restore.apply();
        var targets=new Seq<Building>();CourierProcessors.targets(p.team,targets);
        assert targets.contains(dome,true)&&targets.contains(speed,true);
        p.onConfigureBuildTapped(dome);host.replay(p,peer,true);
        targets.clear();CourierProcessors.targets(p.team,targets);
        assert !targets.contains(dome,true)&&targets.contains(speed,true);
        assert CourierProcessors.preview(p,false).apply()&&p.code.equals(route)&&p.links.peek().x==51;
        host.replay(p,peer,false);
        assert CourierProcessors.preview(p,false).apply()&&CourierLogic.marked(p.code);
        host.replay(p,peer,false);
        var bad=CourierLogic.mark("print \"unterminated");
        p.updateCode(bad);
        assert !CourierProcessors.preview(p,false).apply()&&bad.equals(p.code);
        assert host.checks==0&&host.events==0&&host.sent==null;
        // An empty processor can opt in before its first native link, then restore to empty.
        p.links.clear();p.updateCode("");peer.links.clear();peer.updateCode("");
        assert CourierProcessors.preview(p,false).apply()&&CourierLogic.marked(p.code);
        host.replay(p,peer,false);
        p.onConfigureBuildTapped(dome);host.replay(p,peer,true);
        assert CourierProcessors.preview(p,false).apply()&&p.code.isEmpty()&&p.links.first().x==60;
        host.replay(p,peer,false);
        mindustry.input.InputHandler.tileConfig(guest,p,speed.pos());
        assert p.links.size==2&&replies.size==2&&Arrays.equals((byte[])replies.peek().value,p.config());
        peer.readCompressed((byte[])replies.peek().value,true);
        assert Arrays.equals(peer.config(),p.config()):"link edit crossed the host's restore";
        var ordinary=mindustry.world.blocks.logic.LogicBlock.compress(route,p.relativeConnections());
        mindustry.input.InputHandler.tileConfig(guest,p,ordinary);
        assert p.code.equals(route)&&replies.size==3&&Arrays.equals((byte[])replies.peek().value,p.config());
        peer.readCompressed((byte[])replies.peek().value,true);
        assert Arrays.equals(peer.config(),p.config()):"full program edit crossed the host's restore";
    }
    public static void main(String[] args){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();Core.files=new MockFiles();
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();
        logicVars=new GlobalVars();logicVars.init();world.resize(80,40).fill();player=Player.create();player.team(Team.sharded);
        net=new mindustry.net.Net(null);state.set(GameState.State.paused);state.rules.logicUnitControl=true;
        var p=(LogicBuild)add(Blocks.logicProcessor,10);
        var dome=add(Blocks.overdriveDome,15);
        var link=new LogicLink(15,10,"dome1",true);p.links.add(link);
        for(String good:new String[]{route,moving,route+route.replace("phase-fabric","silicon"),"# 注释\r\n"+route+"end\n"}){
            p.updateCode(good);assert CourierLogic.delivery(p)!=null:good;
        }
        for(String bad:new String[]{"",route.replace("@flare","@unknown"),route.replace("false","true"),
            route.replace("core @phase","bin1 @phase"),route.replace("@phase-fabric","@copper"),
            route.replace("dome1","other1"),route.replace("@phase-fabric","item"),route.replace("cx","dome1"),
            route.replace("cx","@counter"),route.replace("cy","cx"),route.replace("10 0","0 0"),
            route+"ucontrol mine 1 2 0 0 0",route+"control enabled dome1 1 0 0 0",route+"set foo 1",route+"print 1",
            route+"jump 2 always 0 0",route+"end\n"+route,route+"end junk",route+"end\nprint 1",route+"; stop",route+"bad",route+"sensor x dome1 @x",
            moving.replace("sensor n","sensor core"),moving.replace("sensor x","sensor dome1"),
            moving.replace("jump 7","jump 6"),moving.replace("move x y","move cx cy"),moving.replace("@totalItems","@health"),
            moving.replace("x dome1","x other1"),moving.replace("@silicon","@lead")}){
            p.code=bad;assert CourierLogic.delivery(p)==null:bad;
        }
        String dynamic="""
            ubind @flare
            getlink dst 0
            sensor x dst @x
            sensor y dst @y
            set product @phase-fabric
            sensor stock dst @silicon
            jump 7 greaterThan stock 3
            set product @silicon
            ulocate building core false @copper cx cy found base
            ucontrol approach cx cy 4 0 0
            ucontrol itemTake base product 10 0 0
            ucontrol approach x y 2 0 0
            ucontrol itemDrop dst 10 0 0 0
            end
            """;
        p.updateCode(dynamic);var stale=new LogicLink(11,10,"sorter1",false);p.links.add(stale);
        var auto=CourierProcessors.preview(p,true);assert auto!=null&&auto.label().contains("15");
        assert auto.apply()&&CourierLogic.restore(p.code).equals(dynamic)&&p.links.size==2;
        assert CourierProcessors.preview(p,false).apply();p.links.pop();
        var targets1=java.util.Map.of("dome1",Blocks.overdriveDome);
        assert CourierLogic.delivery(dynamic,targets1)!=null;
        for(var extra:new String[]{"control enabled dome1 0 0 0 0", "ucontrol mine 1 1 0 0 0", "set dst base", "set x 4",
            "write 1 cell1 0", "ucontrol target x y 1 0 0", "ucontrol move 1 2 0 0 0", "printflush other1", "set @counter 0"})
            assert CourierLogic.delivery(dynamic+extra+"\n",targets1)==null:extra;
        assert CourierLogic.delivery(dynamic,java.util.Map.of("dome1",Blocks.overdriveDome,"sorter2",Blocks.sorter))==null;
        assert CourierLogic.delivery(dynamic.replace("itemTake base", "itemTake dst"),targets1)==null;
        var speed=add(Blocks.overdriveProjector,18);
        p.links.add(new LogicLink(18,10,"projector1",true));
        String both=route+route.replace("dome1","projector1");
        p.updateCode(both);assert CourierLogic.delivery(p)!=null;
        p.updateCode(both.replace("@phase-fabric","@silicon"));assert CourierLogic.delivery(p)==null;
        p.updateCode(route);assert CourierLogic.delivery(p)==null;
        p.links.pop();assert CourierProcessors.usable(p,player.team());
        state.rules.bannedBlocks.add(p.block);assert !CourierProcessors.usable(p,player.team());state.rules.bannedBlocks.remove(p.block);
        assert !CourierProcessors.usable(p,Team.crux);
        p.enabled=false;assert !CourierProcessors.usable(p,player.team());p.enabled=true;
        assert !CourierProcessors.usable((LogicBuild)add(Blocks.worldProcessor,30),player.team());
        var plan=CourierProcessors.preview(p,true);assert plan!=null;
        link.valid=false;assert CourierProcessors.preview(p,true)==null;link.valid=true;
        dome.team=Team.crux;assert CourierProcessors.preview(p,true)==null;dome.team=Team.sharded;
        dome.x+=2000;assert CourierProcessors.preview(p,true)==null;dome.x-=2000;
        p.links.add(new LogicLink(16,10,"other1",false));assert CourierProcessors.preview(p,true)==null;p.links.pop();
        p.updateCode(moving);assert !plan.equals(CourierProcessors.preview(p,true));assert !plan.apply();assert p.code.equals(moving);
        assert CourierProcessors.preview(p,true).apply();
        var second=(LogicBuild)add(Blocks.microProcessor,14);
        second.links.add(new LogicLink(15,10,"dome1",true));second.updateCode(CourierLogic.mark(""));
        var targets=new Seq<Building>();CourierProcessors.targets(Team.sharded,targets);
        assert targets.size==1&&targets.first()==dome;
        targets.clear();CourierProcessors.targets(Team.crux,targets);assert targets.isEmpty();
        state.rules.logicUnitControl=false;CourierProcessors.targets(Team.sharded,targets);assert targets.isEmpty();
        state.rules.logicUnitControl=true;
        p.enabled=false;second.enabled=false;CourierProcessors.targets(Team.sharded,targets);assert targets.isEmpty();
        assert CourierProcessors.preview(p,false)!=null;
        var hyper=(LogicBuild)add(Blocks.hyperProcessor,20);
        hyper.links.add(new LogicLink(18,10,"projector1",true));hyper.efficiency=0;
        if(hyper.power!=null)hyper.power.status=0;
        assert CourierProcessors.preview(hyper,false).apply();
        CourierProcessors.targets(Team.sharded,targets);assert targets.isEmpty();
        hyper.efficiency=1;
        // Both shipped hyper processors use liquid, so exercise a power requirement in isolation too.
        var oldConsumer=hyper.block.consPower;var oldPower=hyper.power;
        try{
            hyper.block.consPower=new mindustry.world.consumers.ConsumePower(1,0,false);
            hyper.power=new mindustry.world.modules.PowerModule();hyper.power.status=0;
            CourierProcessors.targets(Team.sharded,targets);assert targets.isEmpty();
            assert CourierProcessors.preview(hyper,false)!=null;
            hyper.power.status=1;CourierProcessors.targets(Team.sharded,targets);assert targets.size==1;targets.clear();
        }finally{hyper.block.consPower=oldConsumer;hyper.power=oldPower;}
        if(hyper.power!=null)hyper.power.status=1;
        CourierProcessors.targets(Team.sharded,targets);assert targets.size==1&&targets.first()==speed;
        p.enabled=true;
        assert CourierProcessors.preview(p,false).apply();assert p.code.equals(moving);
        link.name="dome2";assert CourierProcessors.preview(p,true)==null;link.name="dome1";
        for(String original:new String[]{"",route,"# 备份\r\n"+moving+"# Привет🙂".repeat(64)}){
            p.updateCode(original);var save=CourierProcessors.preview(p,false);assert save!=null;
            assert save.apply();assert p.links.first()==link;
            String marker=p.code;assert marker.startsWith("stop\n");
            assert LAssembler.write(LAssembler.read(marker,false)).equals(marker);
            assert original.equals(CourierLogic.restore(marker));
            assert CourierLogic.restore(marker+"print 1\n")==null;
            assert CourierLogic.restore(marker.substring(0,marker.lastIndexOf("set")))==null;
            var copy=(LogicBuild)add(Blocks.logicProcessor,40);add(Blocks.overdriveDome,45);
            copy.readCompressed(p.config(),true);assert copy.code.equals(marker);assert copy.links.first().x==45;
            assert CourierProcessors.preview(p,true)==null;
            var out=new Seq<Building>();CourierProcessors.collect(p,out);CourierProcessors.collect(p,out);
            assert out.size==1&&out.first()==dome;
            link.valid=false;out.clear();CourierProcessors.collect(p,out);assert out.isEmpty();link.valid=true;
            assert CourierProcessors.preview(p,false).apply();assert p.code.equals(original)&&p.links.first()==link;
        }
        assert CourierLogic.mark("#"+"界".repeat(40000))==null;
        assert CourierLogic.mark("\ud801")==null;
        hosted();
        System.out.println("PASS: courier grammar, ownership, host permissions, migration, native config and link replay");
    }
}
