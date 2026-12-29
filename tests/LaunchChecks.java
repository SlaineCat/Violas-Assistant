package viola;

import arc.*;
import arc.mock.*;
import arc.util.Time;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.game.SectorInfo.ExportStat;
import mindustry.gen.*;
import mindustry.logic.GlobalVars;
import mindustry.type.*;
import mindustry.world.Block;
import mindustry.world.blocks.campaign.LandingPad.LandingPadBuild;
import mindustry.world.blocks.campaign.LaunchPad.LaunchPadBuild;
import mindustry.world.blocks.logic.LogicBlock.*;
import mindustry.world.blocks.power.PowerGraph;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;
import static mindustry.Vars.*;

/** No files: even the simulated campaign slots have a null file. Exercise the actual Universe and landing timers. */
public final class LaunchChecks {
    static Sector base(int id){
        var s=Planets.serpulo.sectors.get(id);s.save=new Saves().new SaveSlot(null);
        s.info.hasCore=true;s.info.storageCapacity=10000;s.info.waves=s.info.attack=false;return s;
    }
    static ExportStat stat(float mean){var stat=new ExportStat();stat.mean=mean;return stat;}
    static long stamp=100;
    static void commit(Sector s){
        s.save.meta=new mindustry.io.SaveMeta(1,++stamp,0,160,"test",1,state.rules,new arc.struct.StringMap());
        LaunchLedger.flush();
    }
    static void capture(Sector s){LaunchWatch.capture();commit(s);}
    static Building add(Block block,int x){
        var b=block.newBuilding().create(block,Team.sharded);
        b.tile=world.tile(x,10);b.tile.build=b;b.tile.updateBlockReference(block);
        b.x=b.tile.worldx();b.y=b.tile.worldy();b.enabled=true;b.efficiency=1;
        b.team.data().getBuildings(block).add(b);return b;
    }
    static void init(){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();Core.files=new MockFiles();Core.graphics=new MockGraphics();
        Core.assets=new arc.assets.AssetManager(Core.files::internal,false);
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();
        Core.settings.setJson(mindustry.io.JsonIO.json);
        logicVars=new GlobalVars();logicVars.init();world.resize(80,40).fill();player=Player.create();player.team(Team.sharded);
        net=new mindustry.net.Net(null);universe=new Universe();
    }
    public static void main(String[] args){
        init();
        var a=base(1);var b=base(2);var c=base(3);var d=base(4);var item=Items.copper;
        state.rules.sector=a;state.rules.planet=a.planet;state.set(GameState.State.playing);
        a.planet.campaignRules.legacyLaunchPads=false;
        a.info.destination=b;
        b.info.imports.put(item,stat(2));b.info.production.put(item,stat(3));
        var pad=(LaunchPadBuild)add(Blocks.advancedLaunchPad,15);
        var proc=(LogicBuild)add(Blocks.microProcessor,10);proc.links.add(new LogicLink(15,10,"pad1",true));
        assert LaunchProcessor.preview(proc).apply();
        var core=(CoreBuild)add(Blocks.coreShard,25);Team.sharded.cores().add(core);core.storageCapacity=10000;
        assert LaunchPlan.managed(a)&&LaunchPlan.eligible(a);
        assert !LaunchPlan.allowed(Planets.erekir.sectors.first());
        assert LaunchPlan.gate(a,"90%")&&LaunchPlan.threshold("90%",21300)==19170;
        for(String invalid:new String[]{"101%","2.1","-1","1e9","%","2147483648","90%%"})assert !LaunchPlan.gate(a,invalid);
        assert LaunchPlan.gate(a).equals("90%");
        pad.items.add(item,100);pad.launchCounter=1800;core.items.set(item,9001);
        LaunchWatch.before();assert !pad.enabled&&pad.launchCounter<1800;
        pad.efficiency=0;pad.updateTile();assert pad.items.total()==100;
        pad.power.graph=new PowerGraph(false){public float getLastPowerProduced(){return 10;}};pad.power.status=1;
        LaunchWatch.before();assert !pad.enabled:"no oil";
        pad.liquids.add(Liquids.oil,10);core.items.set(item,8999);LaunchWatch.before();assert !pad.enabled;
        core.items.set(item,9000);LaunchNetwork.invalidate();LaunchWatch.before();assert pad.enabled:"reserve reached";
        core.items.set(item,10000);LaunchPlan.gate(a,"100%");LaunchWatch.before();assert pad.enabled;
        LaunchPlan.gate(a,"90%");
        core.items.set(item,9001);LaunchWatch.before();assert pad.enabled;
        proc.enabled=false;LaunchWatch.before();assert !pad.enabled;
        proc.enabled=true;proc.links.first().valid=false;LaunchWatch.before();assert pad.enabled:"release";
        proc.links.first().valid=true;LaunchWatch.before();
        a.info.export.put(item,stat(2));a.info.rawProduction.put(item,stat(5));a.info.production.put(item,stat(2));
        LaunchWatch.capture();LaunchLedger.flush();assert LaunchLedger.sample(a)==null:"snapshot is not a campaign save";
        capture(a);assert LaunchLedger.sample(a).controlled.isEmpty():"preloaded is not a route";
        Events.on(EventType.LaunchItemEvent.class,e->LaunchWatch.arrived(e.stack));
        ((mindustry.world.blocks.campaign.LaunchPad)pad.block).launchSound=new arc.audio.Sound(){
            @Override public int at(float x,float y,float pitch){return 0;}
        };
        pad.efficiency=1;Time.delta=1;pad.updateTile();LaunchWatch.after();
        assert pad.items.total()==0&&pad.launchCounter==0;
        var payload=(LaunchPayload)mindustry.gen.Groups.all.find(e->e instanceof LaunchPayload);
        assert payload!=null&&payload.stacks.first().amount==100&&payload.lifetime==120;
        pad.items.add(item,100);Time.delta=120;LaunchWatch.before();LaunchWatch.after();
        capture(a);assert LaunchLedger.sample(a).controlled.isEmpty():"no connected feeder";
        var belt=add(Blocks.router,17);pad.proximity.add(belt);
        var pipe=add(Blocks.conduit,18);pipe.liquids.add(Liquids.oil,4);pad.proximity.add(pipe);
        capture(a);assert LaunchLedger.sample(a).controlled.isEmpty():"no launch completion";
        int prior=b.info.items.get(item);payload.remove();LaunchWatch.after();
        assert b.info.items.get(item)==prior:"no direct arrival";
        capture(a);assert LaunchLedger.sample(a).controlled.get(item.name)==100f/60;
        Time.delta=1;for(int i=0;i<2880;i++){LaunchWatch.before();LaunchWatch.after();}
        pad.launchCounter=1800;LaunchWatch.before();pad.items.clear();pad.launchCounter=0;Time.delta=1;LaunchWatch.after();
        pad.items.add(item,100);LaunchWatch.arrived(new ItemStack(item,100));Time.delta=120;LaunchWatch.before();LaunchWatch.after();
        capture(a);assert LaunchLedger.sample(a).controlled.get(item.name)==6000f/3121;
        core.items.set(item,8700);LaunchWatch.before();assert !pad.enabled;capture(a);
        LaunchWatch.reset();proc.links.first().valid=false;Time.delta=1;LaunchWatch.before();LaunchWatch.after();
        proc.links.first().valid=true;LaunchWatch.before();assert !pad.enabled;
        LaunchWatch.changed(add(Blocks.router,48));capture(a);
        assert LaunchLedger.sample(a).controlled.get(item.name)==6000f/3121:"short closed visit retained evidence";
        var pump=add(Blocks.oilExtractor,44);pump.proximity.add(pipe);LaunchWatch.changed(pump);capture(a);
        assert LaunchLedger.sample(a).controlled.isEmpty():"upstream removed with residual oil";
        core.items.set(item,9001);pad.launchCounter=1800;LaunchNetwork.invalidate();LaunchWatch.before();pad.items.clear();pad.launchCounter=0;LaunchWatch.after();
        pad.items.add(item,100);LaunchWatch.arrived(new ItemStack(item,100));LaunchWatch.before();LaunchWatch.after();
        capture(a);assert !LaunchLedger.sample(a).controlled.isEmpty();
        var supply=pad.power.graph;pad.power.graph=new PowerGraph(false){public float getLastPowerStored(){return 200;}};
        capture(a);assert LaunchLedger.sample(a).controlled.isEmpty():"battery only";pad.power.graph=supply;
        pad.power.status=0;capture(a);assert LaunchLedger.sample(a).controlled.isEmpty();
        pad.power.status=1;capture(a);LaunchWatch.changed(belt);LaunchWatch.before();capture(a);
        assert LaunchLedger.sample(a).controlled.isEmpty():"broken logistics";
        a.info.export.get(item).mean=2;a.info.production.get(item).mean=2;
        var verified=new LaunchLedger.Sample();verified.managed=verified.pads=true;verified.add(item,2,true);
        LaunchLedger.stage(a,verified);commit(a);LaunchWatch.reset();
        state.rules.sector=c;a.info.items.set(item,8999);
        assert LaunchPlan.managed(a)&&LaunchLedger.sample(a).controlled.get(item.name)==2:"persisted proof";
        LaunchLedger.sync();assert a.info.getExport(item)==0&&b.info.production.get(item).mean==1;
        Events.on(EventType.TurnEvent.class,e->LaunchLedger.sync());
        prior=b.info.items.get(item);universe.runTurn();assert a.info.items.get(item)==9239&&a.info.getExport(item)==2;
        assert b.info.items.get(item)==prior+120&&b.info.getImportRate(a.planet,item)==2;
        LaunchPlan.lock(a,true);assert LaunchPlan.locked(a)&&LaunchPlan.redirect(c)==0;
        LaunchPlan.lock(a,false);assert LaunchPlan.redirect(c)==1&&a.info.destination==c&&d.info.destination==null;
        assert b.info.getImportRate(a.planet,item)==0&&c.info.getImportRate(a.planet,item)==0:"no receiving pad";
        assert LaunchPlan.redirect(c)==0&&c.info.items.get(item)==0;
        var landing=(LandingPadBuild)add(Blocks.landingPad,35);landing.config=item;
        landing.liquids.add(Liquids.water,2000);LaunchPorts.observe(c,1);LaunchLedger.sync();
        assert c.info.getImportRate(a.planet,item)==2;
        state.updateId++;Time.delta=60;landing.updateTimers();float progress=c.info.importCooldownTimers.get(item,0);
        assert progress>0&&progress<1&&landing.items.total()==0;
        LaunchLedger.sync();LaunchLedger.sync();assert c.info.importCooldownTimers.get(item,0)==progress;
        assert LaunchPlan.gate(a,"9999");state.updateId++;landing.updateTimers();assert c.info.importCooldownTimers.get(item,0)==0;
        assert LaunchPlan.gate(a,"")&&a.info.getExport(item)==2;
        assert LaunchPlan.gate(a,"90%");
        a.info.waves=true;LaunchLedger.sync();assert a.info.getExport(item)==0;
        assert LaunchNetwork.projected(3,0,3,9001,9000)==1;
        assert LaunchNetwork.projected(3,2,0,9500,9000)==2;
        assert LaunchNetwork.projected(3,2,1,9000,9000)==2;
        a.info.waves=false;a.info.items.set(item,9120);a.info.rawProduction.get(item).mean=0;
        a.info.production.get(item).mean=-1;a.info.export.get(item).mean=1;
        var draw=new LaunchLedger.Sample();draw.pads=draw.managed=true;draw.add(item,3,true);
        draw.withdraw.put(item.name,1f);
        LaunchLedger.stage(a,draw);commit(a);assert LaunchPlan.gate(a,"90%");
        assert a.info.getExport(item)==1&&a.info.production.get(item).mean==-1;
        universe.runTurn();assert a.info.items.get(item)==9000&&a.info.getExport(item)==0;
        universe.runTurn();assert a.info.items.get(item)==9000&&c.info.getImportRate(a.planet,item)==0;
        // 10/s raw, 9.9/s consumed locally. Neither the factory total nor pad speed is a surplus.
        a.info.items.set(item,9500);a.info.rawProduction.get(item).mean=10;a.info.production.get(item).mean=.1f;
        var scarce=new LaunchLedger.Sample();scarce.managed=scarce.pads=true;scarce.add(item,100f/30,true);
        LaunchLedger.stage(a,scarce);commit(a);LaunchLedger.sync();
        assert a.info.getExport(item)==.1f&&a.info.production.get(item).mean==0;
        universe.runTurn();assert a.info.items.get(item)==9500;
        a.info.production.get(item).mean=-100f/30;a.info.export.get(item).mean=100f/30;
        var drain=new LaunchLedger.Sample();drain.managed=drain.pads=true;drain.add(item,100f/30,true);
        drain.withdraw.put(item.name,100f/30);
        LaunchLedger.stage(a,drain);commit(a);LaunchLedger.sync();assert a.info.getExport(item)>3;
        a.info.destination=d;d.info.hasCore=false;LaunchLedger.sync();
        assert a.info.getExport(item)==0&&a.info.production.get(item).mean==0:"lost destination";
        universe.runTurn();assert a.info.items.get(item)==9500;
        a.info.destination=c;LaunchPlan.gate(a,"100%");universe.runTurn();assert a.info.items.get(item)==9500;
        a.info.production.get(item).mean=-2;a.info.export.get(item).mean=2;
        var cut=new LaunchLedger.Sample();cut.managed=cut.pads=true;LaunchLedger.stage(a,cut);commit(a);
        LaunchLedger.sync();universe.runTurn();assert a.info.items.get(item)==9500&&a.info.getExport(item)==0;
        a.save.meta.timestamp++;assert LaunchLedger.sample(a)==null:"stale sample after save replacement";
        System.out.println("PASS: advanced pad control, evidence, routes, native turns and landing timers");
    }
}
