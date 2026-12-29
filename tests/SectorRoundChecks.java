package viola;

import arc.Core;
import arc.files.Fi;
import arc.mock.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.Arrays;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.Saves;
import mindustry.io.SaveIO;
import mindustry.world.Tiles;
import static mindustry.Vars.*;
import static viola.Checks.check;

/** Run in a separate JVM: real game load/reset events with an entirely artificial profile. */
public final class SectorRoundChecks {
    public static void main(String[] args)throws Exception{
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();
        Core.graphics=new MockGraphics();Core.files=new MockFiles();
        dataDirectory=new Fi(Files.createTempDirectory(Path.of("build"),"sector-test-").toFile());
        saveDirectory=dataDirectory.child("saves");saveDirectory.mkdirs();
        customMapDirectory=dataDirectory.child("maps");mapPreviewDirectory=dataDirectory.child("previews");
        net=new mindustry.net.Net(null);mods=new mindustry.mod.Mods();maps=new mindustry.maps.Maps();
        Core.assets=new arc.assets.AssetManager(Core.files::internal,false);
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();
        waves=new mindustry.game.Waves();logic=new Logic();indexer=new mindustry.ai.BlockIndexer();
        spawner=new mindustry.ai.WaveSpawner();asyncCore=new mindustry.async.AsyncCore();
        player=mindustry.gen.Player.create();player.team(mindustry.game.Team.sharded);
        world.tiles=new Tiles(36,36);Checks.ground(Blocks.stone,Blocks.air);
        var s=Planets.serpulo.sectors.get(226);var other=Planets.serpulo.sectors.get(225);
        other.info.wave=77;state.map=new mindustry.maps.Map(new arc.struct.StringMap());
        state.rules.sector=s;state.rules.planet=s.planet;state.rules.winWave=45;state.wave=5;
        state.set(GameState.State.paused);world.tile(8,8).setBlock(Blocks.coreShard,state.rules.defaultTeam);
        state.rules.defaultTeam.core().items.add(Items.copper,51);
        var g=new Groups();var panelMemory=new PanelMemory(g);
        mindustry.io.SaveVersion.addCustomChunk("violas-assistant-panels-v1",panelMemory);
        arc.Events.on(mindustry.game.EventType.WorldLoadBeginEvent.class,e->panelMemory.discard());
        arc.Events.on(mindustry.game.EventType.ResetEvent.class,e->panelMemory.discard());
        arc.Events.on(mindustry.game.EventType.WorldLoadEvent.class,e->panelMemory.reset());
        world.tile(16,15).setBlock(Blocks.graphitePress,state.rules.defaultTeam);
        world.tile(26,15).setBlock(Blocks.multiPress,state.rules.defaultTeam);
        var factorySites=java.util.List.of(new Flow.Site(16,15,0,Blocks.graphitePress,world.build(16,15)),
            new Flow.Site(26,15,0,Blocks.multiPress,world.build(26,15)));
        panelMemory.apply(factorySites,player.team().id);g.join(g.group(factorySites,3).get(0),factorySites.get(1));
        panelMemory.remember(g.group(factorySites,3).get(0),20,36);
        var snapshot=SectorFiles.save(s,"226-test");var detached=SectorFiles.detached(snapshot,s);
        var saves=new Saves();var original=saves.getSectorFile(s);var slot=saves.new SaveSlot(original);s.save=slot;
        var manager=new SectorSnapshots();manager.hook();
        // No preview texture in an atlas-free JVM.
        mainExecutor=new ThreadPoolExecutor(0,1,1,TimeUnit.SECONDS,new LinkedBlockingQueue<>()){
            @Override public void execute(Runnable preview){}
        };
        state.wave=29;state.rules.defaultTeam.core().items.set(Items.copper,2);slot.save();
        check(SaveIO.getMeta(slot.file).wave==29,"verify native primary campaign stream");
        var rollback=SectorFiles.save(s,"回退前");
        check(s.info.wave==29 && s.info.items.get(Items.copper)==2,"stale sector fixture");
        manager.load(slot,snapshot,s);
        check(state.isPaused()&&slot.file==original&&saves.getCurrent()==slot&&slot.meta.wave==5,"official slot and pause");
        check(state.wave==5&&state.rules.defaultTeam.core().items.get(Items.copper)==51&&state.rules.sector==s,"restore campaign inventory and wave");
        check(SaveIO.getMeta(original).wave==29,"no implicit overwrite on load");
        var restored=java.util.List.of(new Flow.Site(26,15,0,Blocks.multiPress,world.build(26,15)),
            new Flow.Site(16,15,0,Blocks.graphitePress,world.build(16,15)));
        panelMemory.apply(restored,state.rules.defaultTeam.id);
        var joined=g.group(restored,3);var point=panelMemory.position(joined.get(0));
        check(joined.size()==1&&point!=null&&point.x==20&&point.y==36,"campaign load restores manual panel and position");
        state.wave=8;saves.getCurrent().save();
        check(SaveIO.getMeta(original).wave==8&&SectorFiles.meta(snapshot).wave==5,"subsequent save goes to canonical slot");
        manager.load(slot,rollback,s);
        check(state.wave==29&&state.rules.defaultTeam.core().items.get(Items.copper)==2&&other.info.wave==77,"safety copy and other sector");
        SaveIO.load(new Fi(detached.toFile()));
        check(!state.isCampaign()&&state.wave==5&&state.rules.defaultTeam.core().items.get(Items.copper)==51,"independent test game");
        SectorFiles.discard(detached,s);check(!Files.exists(detached),"discard staging only");
        System.out.println("PASS: real campaign round-trip, safety snapshot, canonical save, detached test world");
        library(manager,saves,snapshot,original);
    }
    private static void library(SectorSnapshots manager,Saves saves,Path source,Fi original)throws Exception{
        var item=SnapshotIndex.entry(source,SectorFiles.meta(source),null);
        var originalBytes=Files.readAllBytes(source);
        var map=mindustry.io.MapIO.createMap(new Fi(source.toFile()),true);
        var preview=mindustry.io.MapIO.generatePreview(map);
        check(preview.width==36&&preview.height==36,"snapshot preview dimensions");preview.dispose();
        var imported=SectorSnapshots.copy(saves,item,item.group());
        check(imported.getName().equals("Serpulo · #226")&&!imported.isSector()&&!imported.isHidden(),"independent library slot");
        check(imported.meta.timePlayed==item.played()&&imported.meta.wave==item.wave(),"playtime and wave");
        imported.load();check(!state.isCampaign()&&state.wave==5,"launch copy");
        state.wave=20;imported.save();check(Arrays.equals(originalBytes,Files.readAllBytes(source)),"copy saves cannot alter snapshot");
        check(SaveIO.getMeta(imported.file).wave==20,"verify native primary ordinary stream");
        var scope=new SnapshotIndex.Scope(null,SnapshotIndex.clean(state.map.name()),imported.file.nameWithoutExtension());
        var normal=SectorFiles.save(scope,"回退前",false);
        state.wave=34;var auto=SectorFiles.save(scope,"回退前",true);
        var list=new SnapshotIndex();list.scan(scope,false);
        check(list.items.size()==2&&list.items.stream().filter(SnapshotIndex.Item::passive).count()==1,"passive distinct from named manual");
        check(!new SnapshotIndex.Scope(null,scope.map(),"99").accepts(list.items.get(0)),"other slot");
        var manual=SnapshotIndex.entry(normal,SectorFiles.meta(normal),null);
        manager.load(imported,normal,null);check(state.wave==20&&!state.isCampaign()&&saves.getCurrent()==imported,"ordinary restore");
        var exported=SectorSnapshots.copy(saves,manual,"test copy");
        check(!exported.isSector()&&Arrays.equals(Files.readAllBytes(normal),exported.file.readBytes()),"ordinary byte-for-byte");
        check(!SnapshotIndex.managed(original.file().toPath())&&!SnapshotIndex.managed(imported.file.file().toPath()),"official files excluded");
        var passive=SnapshotIndex.entry(auto,SectorFiles.meta(auto),null);
        Files.setLastModifiedTime(auto,java.nio.file.attribute.FileTime.fromMillis(1));
        try{SnapshotIndex.delete(passive);throw new AssertionError("stale selection deleted");}catch(java.io.IOException expected){}
        SnapshotIndex.delete(SnapshotIndex.entry(auto,SectorFiles.meta(auto),null));
        check(!Files.exists(auto)&&Files.exists(source)&&Files.exists(normal)&&original.exists(),"delete only one selected managed fixture");
        System.out.println("PASS: snapshot library, ordinary rollback, cleanup isolation, stale selection");
        saves.resetSave();int before=saves.getSaveSlots().size;
        var fresh=new SnapshotIndex.Scope(null,scope.map(),"");
        var first=SectorFiles.save(fresh,"新局",false);state.wave=37;
        var safety=SectorFiles.save(fresh,"回退前",true);
        manager.restoreWorld(saves,null,first,null);
        check(state.wave==20&&saves.getCurrent()==null&&saves.getSaveSlots().size==before,"fresh restore without orphan slot");
        list.scan(fresh,false);check(list.items.size()==2&&list.items.stream().allMatch(scope::accepts),"first manual save retains fresh history");
        manager.restoreWorld(saves,null,safety,null);check(state.wave==37,"fresh safety restore");
        host(manager,imported,normal);
    }
    private static void host(SectorSnapshots manager,Saves.SaveSlot slot,Path source)throws Exception{
        int[] sent={0};
        net=new mindustry.net.Net(null){
            @Override public boolean active(){return true;}
            @Override public boolean server(){return true;}
            @Override public void send(Object o,boolean reliable){}
        };
        netServer=new NetServer(){
            @Override public void sendWorldAndAssets(mindustry.gen.Player remote){
                check(state.wave==20&&remote.con!=null,"sync restored world");sent[0]++;
            }
        };
        for(int i=0;i<2;i++){
            var remote=mindustry.gen.Player.create();remote.team(mindustry.game.Team.sharded);
            remote.con=new mindustry.net.NetConnection("test"){
                @Override public void send(Object o,boolean reliable){}
                @Override public void close(){}
            };
            remote.add();
        }
        var reload=new mindustry.net.WorldReloader();reload.begin();manager.load(slot,source,null);
        state.set(GameState.State.playing);reload.end();check(sent[0]==2,"resend to each remote");
        System.out.println("PASS: native WorldReloader, two simulated remote players");
        MultiplayerChecks.host(manager,slot);
    }
}
