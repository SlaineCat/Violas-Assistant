package viola;

import arc.Core;
import arc.files.Fi;
import arc.mock.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.io.SaveIO;
import static mindustry.Vars.*;

/** Real vanilla map generators, disposable settings and saves; no graphics or campaign profile. */
public final class ChallengeChecks {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static void init(Path directory){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();
        Core.graphics=new MockGraphics();Core.files=new MockFiles();tree=new FileTree();
        dataDirectory=new Fi(directory.toFile());
        saveDirectory=dataDirectory.child("saves");saveDirectory.mkdirs();
        customMapDirectory=dataDirectory.child("maps");mapPreviewDirectory=dataDirectory.child("previews");
        net=new mindustry.net.Net(null);mods=new mindustry.mod.Mods();maps=new mindustry.maps.Maps();
        Core.assets=new arc.assets.AssetManager(Core.files::internal,false);
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        logicVars=new mindustry.logic.GlobalVars();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();
        waves=new Waves();logic=new Logic();indexer=new mindustry.ai.BlockIndexer();
        spawner=new mindustry.ai.WaveSpawner();asyncCore=new mindustry.async.AsyncCore();
        player=mindustry.gen.Player.create();player.team(Team.sharded);universe=new Universe();
        mainExecutor=new ThreadPoolExecutor(0,1,1,TimeUnit.SECONDS,new LinkedBlockingQueue<>()){
            @Override public void execute(Runnable preview){}
        };
    }
    public static void main(String[] args)throws Exception{
        init(Files.createTempDirectory(Path.of("build"),"challenge-test-"));
        var saves=new Saves();ChallengeImports.install();
        ((mindustry.world.blocks.campaign.LandingPad)Blocks.landingPad).landSound=new arc.audio.Sound(){
            @Override public int at(float x,float y,float pitch,float volume){return -1;}
        };
        preferences();
        check(!((mindustry.world.blocks.campaign.LandingPad.LandingPadBuild)Blocks.landingPad.newBuilding().create(Blocks.landingPad,Team.sharded)).accessible(),"ordinary game pad unchanged");
        try(var maps=new ChallengeMaps()){
            for(var sector:List.of(SectorPresets.groundZero.sector,SectorPresets.onset.sector,Planets.serpulo.sectors.get(1),Planets.serpulo.sectors.get(0))){
                var original=state;var info=sector.info;info.wave=812;
                var preview=maps.preview(sector,128).get();
                check(Arrays.stream(preview).distinct().count()>3,"terrain thumbnail");
                var bytes=maps.fresh(sector).get();
                check(state==original&&info==sector.info&&info.wave==812&&sector.save==null,"generation isolated");
                SaveIO.load(new ByteArrayInputStream(bytes),world.context);
                check(!state.isCampaign()&&state.rules.planet==sector.planet&&state.rules.defaultTeam.core()!=null,"detached map");
                var plan=new ChallengePlan(sector);var planet=sector.planet;
                check(plan.valid(),"default core");
                plan.preset(true);plan.half();
                var stock=planet==Planets.serpulo?Items.copper:Items.beryllium;
                var best=planet==Planets.serpulo?Blocks.coreNucleus:Blocks.coreAcropolis;
                check(plan.core()==best&&plan.blueprint.tiles.size==1,"highest unlocked bare core");
                check(plan.amount(stock)==best.itemCapacity/2&&plan.amount(Items.sand)==0&&plan.amount(Items.coal)==0,"half capacity, no non-buildable");
                check(plan.amount(Items.blastCompound)==0&&plan.amount(Items.pyratite)==0,"no explosives by default");
                var cross=ChallengePlan.bare((mindustry.world.blocks.storage.CoreBlock)(planet==Planets.serpulo?Blocks.coreBastion:Blocks.coreShard));
                check(!plan.allowed(cross),"cannot launch a core from another planet");
                if(sector.id==1){
                    var launch=ChallengePlan.bare((mindustry.world.blocks.storage.CoreBlock)Blocks.coreNucleus);
                    launch.width=16;check(!plan.allowed(launch),"oversize blueprint");
                    launch.width=8;launch.tiles.add(new Schematic.Stile(Blocks.conveyor,3,0,null,(byte)0));
                    plan.select(launch);check(plan.amount(stock)==Blocks.coreNucleus.itemCapacity/2,"selected core half capacity");
                }
                plan.set(stock,Integer.MAX_VALUE);check(plan.amount(stock)==plan.core().itemCapacity,"cap per resource");
                plan.set(Items.sand,99);check(plan.amount(Items.sand)==99,"optional sand");
                plan.enabled.remove(Items.sand);plan.normalize();check(plan.amount(Items.sand)==0,"drop locked cargo");
                plan.empty();check(plan.amount(stock)==0,"zero preset");
                plan.set(stock,42);plan.enabled.remove(Blocks.duo);
                plan.enabled.remove(Blocks.breach);
                if(planet==Planets.serpulo){plan.setRate(Items.copper,200);plan.setRate(Items.lead,100);}
                int before=saves.getSaveSlots().size;
                var slot=ChallengeGame.start(plan,saves);
                check(!slot.isSector()&&saves.getCurrent()==slot&&saves.getSaveSlots().size==before+1,"new regular slot");
                slot.load();var restored=ChallengePlan.current();
                check(restored!=null&&restored.sector==sector&&info.wave==812&&sector.save==null,"detached after reload");
                check(state.rules.isBanned(Blocks.duo)&&state.rules.isBanned(Blocks.breach),"separate branches");
                check(state.rules.defaultTeam.core().items.get(stock)==42&&state.rules.defaultTeam.core().items.get(Items.sand)==0,"selected cargo");
                check(!restored.enabled.contains(Items.sand),"disabled item persisted");
                restored.preset(true);restored.apply(state.rules);
                check(!state.rules.isBanned(planet==Planets.serpulo?Blocks.duo:Blocks.breach),"unlock local branch");
                check(state.rules.isBanned(planet==Planets.serpulo?Blocks.breach:Blocks.duo),"other planet blocked");
                if(planet==Planets.serpulo){
                    if(sector.id==1){
                        var base=state.rules.defaultTeam.core();
                        check(base.block==Blocks.coreNucleus&&world.tile(base.tileX()+3,base.tileY()).block()==Blocks.conveyor,"schematic survives load");
                    }
                    check(Blocks.landingPad.isVisible()&&!state.rules.isBanned(Blocks.landingPad),"receiver buildable");
                    var pad=(mindustry.world.blocks.campaign.LandingPad.LandingPadBuild)Blocks.landingPad.newBuilding().create(Blocks.landingPad,Team.sharded);
                    check(pad.accessible(),"configure receiver outside campaign");
                    pad.tile=world.tile(10,10);pad.config=Items.copper;pad.efficiency=1;state.tick=0;
                    pad.updateTile();check(pad.arriving==null,"do not use vanilla free sources");
                    check(!ChallengeImports.claim(state.rules,Items.copper,0,100),"no initial burst");
                    check(ChallengeImports.claim(state.rules,Items.copper,1800,100)&&!ChallengeImports.claim(state.rules,Items.copper,1800,100),"shared import budget");
                    check(!ChallengeImports.claim(state.rules,Items.lead,1800,100),"lead has its own slower timer");
                    check(ChallengeImports.claim(state.rules,Items.lead,3600,100),"copper cannot starve lead");
                    check(!ChallengeImports.claim(state.rules,Items.thorium,9000,100),"unspecified material is off");
                    state.tick=1800;slot.save();slot.load();check(!ChallengeImports.claim(state.rules,Items.copper,state.tick,100),"cannot refill by reload");
                    var tile=world.tile(10,10);tile.setBlock(Blocks.landingPad,Team.sharded);
                    var receiver=(mindustry.world.blocks.campaign.LandingPad.LandingPadBuild)tile.build;
                    receiver.config=Items.copper;receiver.efficiency=1;receiver.liquids.add(Liquids.water,100);
                    state.tick+=3600*Blocks.landingPad.itemCapacity/200.;receiver.updateTile();
                    check(receiver.arriving==Items.copper,"paid native landing");
                    check(!ChallengeImports.claim(state.rules,Items.copper,state.tick,100),"native landing debited the same budget");
                }
                System.out.println("PASS challenge map "+sector.planet.name+" #"+sector.id+" wave="+state.wave+" "+world.width()+"x"+world.height());
                if(sector.id==0)abandon(saves,slot);
            }
        }
    }
    private static void abandon(Saves saves,Saves.SaveSlot slot)throws Exception{
        state.set(GameState.State.paused);
        var previous=saves.getSaveSlots().first();var untouched=previous.file.readBytes();
        var stale=ChallengeAbandon.prepare(saves);
        check(slot.file.exists()&&saves.getCurrent()==slot,"opening confirmation is read-only");
        state.wave++;slot.save();
        try{stale.remove(saves);throw new AssertionError("stale confirmation");}catch(IOException expected){}
        var ticket=ChallengeAbandon.prepare(saves);var rules=state.rules;
        state.rules=new Rules();
        try{ticket.remove(saves);throw new AssertionError("ordinary slot");}catch(IOException expected){}
        state.rules=rules;var net0=net;
        net=new mindustry.net.Net(null){@Override public boolean active(){return true;}};
        try{ticket.remove(saves);throw new AssertionError("online deletion");}catch(IOException expected){}finally{net=net0;}
        var file=slot.file;slot.file=previous.file;
        try{ticket.remove(saves);throw new AssertionError("slot changed");}catch(IOException expected){}finally{slot.file=file;}
        var backup=SaveIO.backupFileFor(file);var saved=backup.readBytes();
        ticket.remove(saves);
        check(!file.exists()&&saves.getCurrent()==null&&!saves.getSaveSlots().contains(slot,true),"only selected slot removed");
        check(Arrays.equals(saved,backup.readBytes())&&Arrays.equals(untouched,previous.file.readBytes()),"other slot and backup unchanged");
        check(!ChallengeGame.nextSlot().equals(file),"avoid orphan backup collision");
        System.out.println("PASS challenge abandon: stale, wrong world, online and swapped slot refused; backup intact");
    }
    private static void preferences(){
        var original=Core.settings;var library=schematics;
        var config=dataDirectory.child("launch-prefs");config.mkdirs();
        Core.settings=new arc.Settings();Core.settings.setDataDirectory(config);Core.settings.load();
        schematics=new Schematics();
        try{
            var late=SectorPresets.planetaryTerminal.sector;
            var p=new ChallengePlan(late);
            check(p.core()==Blocks.coreNucleus,"late default");
            var chosen=ChallengePlan.bare((mindustry.world.blocks.storage.CoreBlock)Blocks.coreFoundation);
            chosen.file=config.child("my-launch.msch");chosen.width=7;
            chosen.tiles.add(new Schematic.Stile(Blocks.conveyor,3,0,null,(byte)0));
            schematics.all().add(chosen);p.select(chosen);
            p.set(Items.copper,7000);p.set(Items.sand,20);p.setRate(Items.copper,121);p.setRate(Items.lead,72);
            var early=new ChallengePlan(SectorPresets.groundZero.sector);
            check(early.core()==Blocks.coreShard&&early.amount(Items.copper)==early.core().itemCapacity,"temporary downgrade and cap");
            check(early.rate(Items.lead)==0,"locked supply masked");
            var other=new ChallengePlan(SectorPresets.origin.sector);
            check(other.core()==Blocks.coreAcropolis&&other.amount(Items.sand)==0&&other.rate(Items.copper)==0,"per planet preferences");
            Core.settings.forceSave();Core.settings=new arc.Settings();Core.settings.setDataDirectory(config);Core.settings.load();
            var again=new ChallengePlan(late);
            check(again.blueprint==chosen,"reopen settings from disk and resolve blueprint");
            again.enabled.remove(Blocks.conveyor);again.normalize();
            check(again.blueprint!=chosen&&again.blueprint.tiles.size==1,"temporarily fall back to bare core");
            again.preset(false);check(again.blueprint==chosen,"restore schematic after technology recovers");
            check(again.core()==Blocks.coreFoundation&&again.amount(Items.copper)==7000&&again.amount(Items.sand)==20,"remember chosen core and cargo");
            check(again.rate(Items.copper)==121&&again.rate(Items.lead)==72,"remember individual rates");
            again.enabled.remove(Blocks.coreFoundation);again.enabled.remove(Blocks.coreShard);again.normalize();
            check(again.core()==Blocks.coreNucleus,"only higher tier remains manually enabled");
            again.empty();again.clearRates();again=new ChallengePlan(late);
            check(again.amount(Items.copper)==0&&again.rate(Items.copper)==0,"explicit zero persists");
            again.half();check(new ChallengePlan(late).amount(Items.copper)==again.core().itemCapacity/2,"half persists");
            var old=new Rules();old.tags.put(ChallengePlan.rateKey,"200");
            check(ChallengeImports.claim(old,Items.copper,1800,100)&&!ChallengeImports.claim(old,Items.lead,1800,100),"legacy shared rate preserved");
        }finally{Core.settings=original;schematics=library;}
    }
}
