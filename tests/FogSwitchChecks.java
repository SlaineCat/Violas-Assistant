package viola;

import arc.Events;
import arc.files.Fi;
import arc.struct.*;
import arc.util.io.*;
import mindustry.content.*;
import mindustry.core.GameState;
import mindustry.game.*;
import mindustry.gen.SetRulesCallPacket;
import mindustry.io.*;
import mindustry.net.Net;
import mindustry.world.Tiles;
import java.io.*;
import java.nio.file.*;
import static mindustry.Vars.*;

public final class FogSwitchChecks {
    static final Team us=Team.sharded;
    static final long flag=1L<<us.id;
    static void load(Fi file){
        SaveIO.load(file);
        state.set(GameState.State.paused);
        FogSwitch.changed();
    }
    static void verify(Bits expected){
        Bits bits=fogControl.getDiscovered(us);
        assert bits!=null;
        for(int i=0;i<world.width()*world.height();i++)assert bits.get(i)==expected.get(i):"exploration at "+i;
    }
    static void checkNetwork()throws Exception{
        var single=net;
        var packets=new java.util.ArrayList<SetRulesCallPacket>();
        net=new Net(null){
            public boolean server(){return true;}
            public boolean active(){return true;}
            public void send(Object packet,boolean reliable){
                assert reliable;
                packets.add((SetRulesCallPacket)packet);
            }
        };
        assert FogSwitch.toggle()&&packets.size()==1;
        var bytes=new ByteArrayOutputStream();
        packets.get(0).write(new Writes(new DataOutputStream(bytes)));
        var rpc=new SetRulesCallPacket();
        rpc.read(new Reads(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))),bytes.size());
        rpc.handled();
        net=new Net(null){public boolean client(){return true;}public boolean active(){return true;}};
        var host=state.rules;
        state.rules=new Rules();
        state.rules.fog=!host.fog;
        assert !FogSwitch.toggle()&&state.rules.fog!=host.fog;
        rpc.handleClient();
        assert state.rules.fog==host.fog&&state.rules.staticFog==host.staticFog;
        net=single;state.rules=host;
    }
    public static void main(String[] args)throws Exception{
        new ChallengeGenerator();
        dataDirectory=new Fi(Files.createTempDirectory(Files.createDirectories(Path.of("build","fog-tests")),"mock-").toFile());
        saveDirectory=dataDirectory.child("saves");saveDirectory.mkdirs();
        fogControl=new FogControl();FogSwitch.install();
        assert !FogSwitch.toggle();
        world.tiles=new Tiles(36,36);Checks.ground(Blocks.stone,Blocks.air);
        state.map=new mindustry.maps.Map(StringMap.of("name","test","width","36","height","36"));
        state.rules.planet=Planets.serpulo;
        state.rules.fog=state.rules.staticFog=false;
        state.set(GameState.State.paused);
        world.tile(4,4).setBlock(Blocks.coreShard,us);
        world.tile(25,25).setBlock(Blocks.duo,Team.crux);
        world.tile(30,30).setBlock(Blocks.duo,Team.crux);
        world.tile(26,25).setBlock(Blocks.conveyor,Team.crux);
        world.tile(31,30).setBlock(Blocks.conveyor,Team.crux);
        Events.fire(new EventType.WorldLoadEvent());
        assert fogControl.getDiscovered(us)==null;
        assert state.isPaused()&&FogSwitch.toggle()&&state.rules.staticFog;
        var belt=world.build(26,25);var hidden=world.build(31,30);
        arc.util.Time.delta=1;
        for(int i=0;i<61;i++){belt.sleep();hidden.sleep();}
        assert !belt.isAdded()&&!hidden.isAdded()&&belt.isValid();
        belt.visibleFlags=flag;
        var seen=fogControl.getDiscovered(us);
        assert seen!=null;
        seen.set(25*36+25);
        seen.clear(30*36+30);
        world.build(25,25).visibleFlags=flag;
        var expected=new Bits(seen.numBits());expected.set(seen);
        var s=Planets.serpulo;var e=Planets.erekir;
        s.campaignRules.fog=e.campaignRules.fog=true;
        assert FogSwitch.toggle()&&!state.rules.fog&&!state.rules.staticFog;
        world.build(30,30).wasVisible=true;world.build(30,30).visibleFlags=flag;
        hidden.wasVisible=true;hidden.visibleFlags=flag;
        assert FogSwitch.toggle()&&state.rules.fog&&state.rules.staticFog;
        assert belt.wasVisible&&!hidden.wasVisible&&hidden.visibleFlags==0;
        verify(expected);
        assert world.build(25,25).wasVisible&&!world.build(30,30).wasVisible;
        assert FogSwitch.toggle();
        world.build(30,30).visibleFlags=flag;
        var off=saveDirectory.child("off.msav");
        SaveIO.save(off);
        assert !SaveIO.getMeta(off).rules.fog;
        load(off);
        assert !state.rules.fog;
        verify(expected);
        var again=saveDirectory.child("again.msav");
        SaveIO.save(again);load(again);
        assert !state.rules.fog&&FogSwitch.toggle()&&state.rules.staticFog;
        verify(expected);
        assert world.build(25,25).visibleFlags==flag&&world.build(30,30).visibleFlags==0;
        assert world.build(26,25).visibleFlags==flag&&world.build(31,30).visibleFlags==0;
        SaveIO.save(again);load(again);
        assert state.rules.fog&&state.rules.staticFog;
        verify(expected);
        assert world.build(25,25).visibleFlags==flag;
        state.rules.staticFog=false;
        assert FogSwitch.toggle();
        SaveIO.save(again);load(again);
        assert FogSwitch.toggle()&&state.rules.fog&&!state.rules.staticFog;
        assert s.campaignRules.fog&&e.campaignRules.fog;
        state.rules.staticFog=true;
        state.rules.sector=SectorPresets.groundZero.sector;
        var campaign=saveDirectory.child("campaign.msav");
        SaveIO.save(campaign);
        var before=JsonIO.write(s.campaignRules);
        assert FogSwitch.toggle()&&!s.campaignRules.fog&&e.campaignRules.fog;
        s.loadRules();assert !s.campaignRules.fog;
        SaveIO.load(campaign,world.makeSectorContext(SectorPresets.groundZero.sector));
        state.set(GameState.State.paused);
        assert state.isCampaign()&&!state.rules.fog;
        world.build(30,30).visibleFlags=flag;
        assert FogSwitch.toggle()&&before.equals(JsonIO.write(s.campaignRules));
        assert world.build(25,25).visibleFlags==flag&&world.build(30,30).visibleFlags==0;
        assert FogSwitch.toggle();
        SaveIO.save(campaign);
        s.campaignRules.fog=true;s.saveRules();
        SaveIO.load(campaign,world.makeSectorContext(SectorPresets.groundZero.sector));
        state.set(GameState.State.paused);
        Events.fire(EventType.Trigger.update);
        assert state.rules.fog&&world.build(25,25).wasVisible&&!world.build(30,30).wasVisible;
        state.rules.sector=SectorPresets.onset.sector;
        assert FogSwitch.toggle()&&!e.campaignRules.fog&&s.campaignRules.fog;
        assert FogSwitch.toggle();
        state.rules.sector=null;
        state.rules.editor=true;assert !FogSwitch.toggle();state.rules.editor=false;
        checkNetwork();
        logic.reset();
        System.out.println("PASS fog: native discovery, building flags, off/on saves, planet isolation, host RPC");
    }
}
