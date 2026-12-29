package viola;

import arc.Core;
import java.io.*;
import mindustry.content.*;
import mindustry.entities.units.BuildPlan;
import mindustry.game.Saves;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.io.SaveIO;
import mindustry.net.*;
import mindustry.world.blocks.logic.LogicBlock.*;
import static mindustry.Vars.*;
import static viola.Checks.check;

/** Runs inside SectorRoundChecks' temporary profile. No sockets, user saves or UI. */
final class MultiplayerChecks {
    private static final class Room extends Net {
        int takes,drops;
        boolean guest;
        Room(){super(null);}
        @Override public boolean active(){return true;}
        @Override public boolean server(){return true;}
        @Override public boolean client(){return guest;}
        @Override public void send(Object packet,boolean reliable){
            if(packet instanceof TakeItemsCallPacket)takes++;
            if(packet instanceof TransferItemToCallPacket)drops++;
        }
    }
    private static byte[] chunks(boolean network)throws IOException{
        var bytes=new ByteArrayOutputStream();
        SaveIO.getSaveWriter().writeCustomChunks(new DataOutputStream(bytes),network);
        return bytes.toByteArray();
    }
    static void host(SectorSnapshots manager,Saves.SaveSlot slot)throws Exception{
        var room=new Room();net=room;
        check(Multiplayer.movement()==1&&Multiplayer.dispatch()&&QuickEntry.canShow(),"host defaults and SL");
        Core.settings.put(Multiplayer.scope,2);Core.settings.put(Multiplayer.delivery,false);
        check(Multiplayer.movement()==2&&!Courier.local(),"delivery opt-out");
        net=new Net(null);
        check(Multiplayer.movement()==1&&Courier.local(),"hosting preferences do not limit single-player");
        net=room;Multiplayer.defaults();
        check(Multiplayer.movement()==1&&Courier.local(),"reset host preferences");
        Core.settings.put(Courier.enabled,true);Core.settings.put("va-courier-stock",0);
        logicVars=new mindustry.logic.GlobalVars();logicVars.init();
        var courier=new Courier();courier.installMemory();
        var us=player.team();var item=Items.phaseFabric;
        world.tile(26,26).setBlock(Blocks.overdriveProjector,us);
        world.tile(29,26).setBlock(Blocks.microProcessor,us);
        var p=(LogicBuild)world.build(29,26);p.updateCode(CourierLogic.mark(""));
        p.links.add(new LogicLink(26,26,"projector1",true));p.efficiency=1;
        var u=UnitTypes.flare.spawn(us,us.core().x,us.core().y);
        us.core().items.set(item,100);state.teams.updateTeamStats();
        courier.tick(false,0);courier.tick(false,1);
        int load=u.stack.amount;
        check(room.takes==1&&load>0&&us.core().items.get(item)+load==100,"one host pickup");
        var remote=Player.create();remote.team(us);mindustry.gen.Groups.player.add(remote);
        remote.previewPlansCurrent=arc.struct.Seq.with(new BuildPlan(9,9,0,Blocks.router));
        check(CourierFleet.building(),"teammate build preview reserves builders");
        remote.team(Team.crux);check(!CourierFleet.building(),"enemy preview ignored");
        mindustry.gen.Groups.player.remove(remote);
        check(!CourierFleet.building(),"leave releases builders");
        byte[] network=chunks(true),disk=chunks(false);
        check(network.length==4&&disk.length>network.length,"joining clients get no private manifest");
        int unitId=u.id;
        var save=SectorFiles.save(new SnapshotIndex.Scope(null,"Co-op",slot.file.nameWithoutExtension()),"loaded",false);
        var reload=new WorldReloader();reload.begin();manager.load(slot,save,null);
        state.set(mindustry.core.GameState.State.playing);reload.end();
        state.teams.updateTeamStats();
        var restored=mindustry.gen.Groups.unit.getByID(unitId);
        check(restored!=null&&restored.stack.amount==load&&us.core().items.get(item)==100-load,"native host inventory after SL");
        p=(LogicBuild)world.build(29,26);p.efficiency=1;
        courier.tick(false,10);
        check(courier.owned(restored)&&room.takes==1,"resume without second pickup");
        restored.set(world.build(26,26));courier.tick(false,11);
        check(room.drops==0,"preserve cooldown");
        courier.tick(false,200);
        check(room.drops==1&&room.takes==1&&world.build(26,26).items.get(item)+us.core().items.get(item)+restored.stack.amount==100,
            "one host delivery, no lost inventory");
        // Roll the same world back again. A peer connects mid-flight and takes the aircraft.
        reload=new WorldReloader();reload.begin();manager.load(slot,save,null);
        state.set(mindustry.core.GameState.State.playing);reload.end();state.teams.updateTeamStats();
        ((LogicBuild)world.build(29,26)).efficiency=1;
        restored=mindustry.gen.Groups.unit.getByID(unitId);
        courier.tick(false,0);
        check(courier.owned(restored),"second reload replaces prior flight");
        var pilot=Player.create();pilot.team(us);pilot.name="guest";pilot.add();
        restored.set(world.build(26,26));pilot.unit(restored);
        check(CourierFleet.piloted(restored)&&!courier.owned(restored),"pilot takes priority");
        pilot.clearUnit();pilot.remove();
        check(!courier.owned(restored),"a save before the next tick must not reclaim a released aircraft");
        courier.tick(false,200);
        check(courier.recovery.held(restored)&&restored.stack.amount==load&&room.drops==1,"brief takeover keeps cargo");
        var reconnect=Player.create();reconnect.name="guest";reconnect.team(us);reconnect.add();
        courier.tick(false,300);
        check(courier.manifest(restored)==null&&restored.stack.amount==load,"reconnect does not replay interrupted jobs");
        restored.command().commandPosition(new arc.math.geom.Vec2(64,64));
        check(courier.recovery.choices(new arc.struct.Seq<>(),us).isEmpty()&&restored.command().hasCommand(),
            "host cannot clear a teammate's active order to resume deliveries");
        room.guest=true;
        check(!Courier.local()&&Multiplayer.movement()==0&&!courier.memory.shouldWrite()&&!QuickEntry.canShow(),
            "client wins even with simulated server flag");
        SaveIO.getSaveWriter().readCustomChunks(new DataInputStream(new ByteArrayInputStream(disk)));
        courier.tick(false,400);
        check(courier.active()==0&&room.takes==1&&room.drops==1,"client cannot run host jobs");
        System.out.println("PASS: host settings, builder priority, join data, loaded courier through native host SL and client isolation");
    }
}
