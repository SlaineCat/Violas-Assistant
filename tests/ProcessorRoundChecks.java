package viola;

import arc.util.Time;
import java.io.ByteArrayInputStream;
import java.nio.file.*;
import java.util.*;
import mindustry.content.*;
import mindustry.core.GameState.State;
import mindustry.game.*;
import mindustry.io.SaveIO;
import mindustry.logic.LExecutor.WaitI;
import mindustry.type.Sector;
import mindustry.world.WorldParams;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;
import mindustry.world.blocks.storage.CoreBlock;
import static mindustry.Vars.*;
import static viola.ChallengeChecks.check;

/** Separate JVM. Compare the isolated challenge and disposable saves to native campaign loads. */
public final class ProcessorRoundChecks {
    private record Link(String name,int x,int y,boolean valid){}
    private record Program(String code,int instructions,List<Link> links,List<Integer> targets,
                           int ipt,boolean enabled,String tag,char icon){}
    private static Map<Integer,Program> programs(){
        var result=new TreeMap<Integer,Program>();
        for(var t:world.tiles)if(t.block()==Blocks.worldProcessor&&t.build instanceof LogicBuild p){
            var links=new ArrayList<Link>();
            for(var l:p.links)links.add(new Link(l.name,l.x,l.y,l.valid));
            var targets=new ArrayList<Integer>();
            for(var b:p.executor.links){
                check(world.build(b.pos())==b,"stale executor link");
                targets.add(b.pos());
            }
            result.put(t.pos(),new Program(p.code,p.executor.instructions.length,links,targets,p.ipt,p.enabled,p.tag,p.iconTag));
        }
        return result;
    }
    private static void compare(Map<Integer,Program> expected,String stage){
        var actual=programs();
        check(actual.keySet().equals(expected.keySet()),stage+" processor positions");
        expected.forEach((pos,p)->{
            var loaded=actual.get(pos);
            check(p.code.equals(loaded.code),stage+" code at "+world.tile(pos));
            check(p.equals(loaded),stage+" instructions, links or settings at "+world.tile(pos));
        });
    }
    private static void nativeSector(Sector sector){
        logic.reset();
        var planet=sector.planet;
        planet.applyDefaultRules(planet.campaignRules);
        universe.updateLoadout((CoreBlock)planet.defaultCore);
        var params=new WorldParams();params.saveInfo=false;
        world.loadSector(sector,params);
        check(state.rules.sector==sector,"native campaign reference");
        // Sector rules are reapplied after map read. The first update revalidates player links
        // (e.g. Basin's processor1) before executing any instructions on these fresh builds.
        for(var t:world.tiles)if(t.block()==Blocks.worldProcessor&&t.build instanceof LogicBuild p)p.updateTile();
    }
    // Origin has a flag-driven group of five fabricators, a timed script and an empty processor.
    private static LogicBuild controller(){return (LogicBuild)world.build(163,429);}
    private static WaitI timer(){return (WaitI)((LogicBuild)world.build(163,432)).executor.instructions[2];}
    private static void run(String stage){
        var p=controller();
        check(p.executor.links.length==5&&p.executor.privileged,stage+" privileged control");
        for(boolean on:new boolean[]{false,true}){
            if(on)state.rules.objectiveFlags.add("u1");else state.rules.objectiveFlags.remove("u1");
            for(var target:p.executor.links)target.enabled=!on;
            for(int i=0;i<8;i++)p.update();
            check(p.executor.optionalVar("u1").bool()==on,stage+" getflag");
            for(var target:p.executor.links)check(target.enabled==on,stage+" control "+target.tile);
        }
    }
    private record Progress(double counter,double flag,float waitTime,boolean objective,float hp){}
    private static Progress progress(){
        var e=controller().executor;
        return new Progress(e.counter.num(),e.optionalVar("u1").num(),timer().curTime,state.rules.objectiveFlags.contains("u1"),
            world.build(hpSite).health);
    }
    private static int hpSite;
    private static void round(Saves saves,SectorSnapshots manager,Saves.SaveSlot slot,Sector sector)throws Exception{
        String kind=sector==null?"ordinary":"campaign";
        state.set(State.paused);
        var p=controller();p.ipt=3;p.tag="round";p.iconTag='V';
        timer().curTime=37.5f;
        p.executor.counter.setnum(2);
        hpSite=-1;
        for(var t:world.tiles)if(t.block()==Blocks.reinforcedLiquidRouter){hpSite=t.pos();break;}
        check(hpSite!=-1,"Origin fluid router");
        world.build(hpSite).health=41;
        var before=programs();
        var scope=new SnapshotIndex.Scope(sector,SnapshotIndex.clean(state.map.name()),slot.file.nameWithoutExtension());
        var source=SectorFiles.save(scope,"processors",false);
        var bytes=Files.readAllBytes(source);
        slot.save();slot.load();
        compare(before,kind+" native save");
        var reference=programs();var saved=progress();
        check(saved.counter==2&&saved.flag==1&&saved.objective&&saved.waitTime==37.5f&&saved.hp==41&&controller().ipt==3,kind+" native state");
        controller().updateCode("");timer().curTime=0;state.rules.objectiveFlags.clear();
        manager.restoreWorld(saves,slot,source,sector);
        check(state.isPaused()&&state.rules.sector==sector&&saves.getCurrent()==slot,kind+" quick SL slot");
        compare(reference,kind+" quick SL");check(saved.equals(progress()),kind+" quick SL state");
        run(kind+" quick SL");
        if(sector==null){
            manager.restoreWorld(saves,null,source,null);
            compare(reference,"unslotted");check(saved.equals(progress())&&saves.getCurrent()==null,"unslotted state");
            run("unslotted");
        }
        copy(saves,SnapshotIndex.entry(source,SectorFiles.meta(source),null),reference,saved,kind);
        check(Arrays.equals(bytes,Files.readAllBytes(source)),kind+" read-only snapshot");
        if(sector!=null){
            var external=saves.new SaveSlot(saves.getNextSlotFile());
            external.file.writeBytes(bytes,false);
            external.meta=SaveIO.getMeta(external.file);
            saves.getSaveSlots().add(external);
            copy(saves,SnapshotIndex.entry(external.file.file().toPath(),external.meta,external),reference,saved,"numbered campaign");
            check(Arrays.equals(bytes,external.file.readBytes()),"read-only numbered campaign");
        }
        System.out.println("PASS "+kind+" processor quick SL and external copy: "+saved);
    }
    private static void copy(Saves saves,SnapshotIndex.Item item,Map<Integer,Program> reference,Progress saved,String kind)throws Exception{
        var copy=SectorSnapshots.copy(saves,item,"copy");
        copy.load();
        check(!state.isCampaign()&&!copy.file.file().toPath().toAbsolutePath().equals(item.path())&&saves.getCurrent()==copy,kind+" detached slot");
        compare(reference,kind+" copy");check(saved.equals(progress()),kind+" copy state");
        run(kind+" copy");copy.save();
    }
    public static void main(String[] args)throws Exception{
        ChallengeChecks.init(Files.createTempDirectory(Files.createDirectories(Path.of("build","logic")),"processors-"));
        arc.Core.settings.setJson(mindustry.io.JsonIO.json);
        Time.delta=1;
        var saves=new Saves();var manager=new SectorSnapshots();manager.hook();
        ErekirHealth.install();
        try(var generator=new ChallengeMaps()){
            boolean all=Arrays.asList(args).contains("all");
            for(var planet:List.of(Planets.erekir,Planets.serpulo))for(var sector:planet.sectors){
                var preset=sector.preset;
                boolean sample=preset==SectorPresets.onset||preset==SectorPresets.origin||preset==SectorPresets.basin;
                if(preset==null||!sample&&!all)continue;
                nativeSector(sector);
                var expected=programs();
                if(sample)check(expected.values().stream().anyMatch(p->!p.code.isBlank()&&p.instructions>0),"native scripts");
                if(preset==SectorPresets.origin){
                    run("campaign");
                    var slot=saves.new SaveSlot(saves.getSectorFile(sector));sector.save=slot;
                    round(saves,manager,slot,sector);
                }
                logic.reset();
                var plan=new ChallengePlan(sector);
                SaveIO.load(new ByteArrayInputStream(generator.fresh(sector).get()),world.context);
                compare(expected,preset.name+" generated");
                var slot=ChallengeGame.start(plan,saves);
                compare(expected,preset.name+" started");
                if(preset==SectorPresets.origin)run("challenge");
                slot.load();compare(expected,preset.name+" reloaded");
                if(preset==SectorPresets.origin){
                    run("challenge reload");
                    round(saves,manager,slot,null);
                }
                System.out.println("PASS "+preset.name+" challenge processors: "+expected.size());
            }
        }
    }
}
