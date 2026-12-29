package viola;

import arc.util.Time;
import java.util.*;
import mindustry.content.*;
import mindustry.core.GameState;
import mindustry.game.Team;
import mindustry.world.blocks.campaign.LandingPad;
import mindustry.world.blocks.campaign.LandingPad.LandingPadBuild;
import mindustry.world.blocks.campaign.LaunchPad.LaunchPadBuild;
import mindustry.world.blocks.logic.LogicBlock.*;
import mindustry.world.blocks.power.PowerGraph;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;
import static mindustry.Vars.*;
import static viola.LaunchChecks.*;

/** First load pays once from the actual pad. No real player profile, save files or client. */
public final class LaunchBatchChecks {
    private static void frames(LandingPadBuild port,int count){
        for(int frame=0;frame<count;frame++){
            state.updateId++;Time.delta=1;LaunchWatch.before();port.updateTile();LaunchWatch.after();
        }
    }
    public static void main(String[] args){
        LaunchChecks.init();var s=base(226);var dest=base(143);var cargo=Items.plastanium;
        state.rules.sector=s;state.rules.planet=s.planet;state.set(GameState.State.playing);
        s.planet.campaignRules.legacyLaunchPads=false;s.info.destination=dest;
        var core=(CoreBuild)add(Blocks.coreShard,25);Team.sharded.cores().add(core);core.storageCapacity=10000;
        core.items.set(cargo,9500);s.info.items.set(cargo,9500);
        var logic=(LogicBuild)add(Blocks.microProcessor,10);var pad=(LaunchPadBuild)add(Blocks.advancedLaunchPad,15);
        logic.links.add(new LogicLink(15,10,"pad1",true));assert LaunchProcessor.preview(logic).apply();
        pad.power.graph=new PowerGraph(false){public float getLastPowerProduced(){return 30;}};
        pad.power.status=1;pad.applyBoost(2.5f,10000);pad.items.add(cargo,99);pad.liquids.add(Liquids.oil,40);
        pad.launchCounter=1500;var belt=add(Blocks.router,17);pad.proximity.add(belt);
        var pipe=add(Blocks.conduit,18);pipe.liquids.add(Liquids.oil,8);pad.proximity.add(pipe);
        LaunchPlan.gate(s,"9000");LaunchWatch.before();capture(s);
        assert LaunchLedger.sample(s).first.isEmpty():"never fabricate the 100th item";
        pad.items.add(cargo,1);pad.power.status=0;capture(s);
        assert LaunchLedger.sample(s).first.isEmpty():"unpowered";
        pad.power.status=1;pipe.liquids.clear();capture(s);assert LaunchLedger.sample(s).first.isEmpty():"missing oil";
        pipe.liquids.add(Liquids.oil,8);capture(s);LaunchWatch.reset();
        var sample=LaunchLedger.sample(s);assert sample.first.size==1&&sample.controlled.isEmpty();
        var batch=sample.first.values().next();assert batch.ticks==240&&batch.amount==100;
        // Do not double-count a shared 8-unit conduit for two 5-unit shortfalls.
        var second=(LaunchPadBuild)add(Blocks.advancedLaunchPad,30);second.items.add(cargo,100);second.liquids.add(Liquids.oil,40);
        second.proximity.add(pipe);second.launchCounter=1500;second.power.graph=pad.power.graph;second.power.status=1;
        var pair=new LaunchLedger.Sample();var reservation=new IdentityHashMap<mindustry.gen.Building,Float>();
        LaunchBatch.record(pair,pad,reservation);LaunchBatch.record(pair,second,reservation);assert pair.first.size==1;
        Team.sharded.data().getBuildings(Blocks.advancedLaunchPad).clear();Team.sharded.data().getBuildings(Blocks.microProcessor).clear();
        state.rules.sector=dest;var port=(LandingPadBuild)add(Blocks.landingPad,50);port.config=cargo;
        ((LandingPad)port.block).landSound=new arc.audio.Sound(){@Override public int at(float x,float y,float pitch,float volume){return 0;}};
        frames(port,360);assert port.arriving==null&&port.items.total()==0;
        port.liquids.add(Liquids.water,3000);s.info.items.set(cargo,8999);frames(port,360);
        assert port.arriving==null&&port.items.total()==0:"reserve closed";
        s.info.items.set(cargo,9000);frames(port,120);LaunchWatch.reset();frames(port,119);assert port.arriving==null;
        frames(port,1);assert port.arriving==cargo&&port.items.total()==0:"native approach, not a core credit";
        assert !LaunchLedger.sample(s).first.values().next().landed:"not yet landed";
        frames(port,155);assert port.items.get(cargo)==100&&Math.abs(port.liquids.get(Liquids.water)-1500)<.1;
        assert LaunchLedger.sample(s).first.values().next().landed:"real arrival receipt";
        assert s.info.getExport(cargo)==0&&s.info.items.get(cargo)==9000&&dest.info.items.get(cargo)==0;
        port.items.clear();LaunchWatch.reset();frames(port,3600);assert port.items.total()==0&&port.arriving==null:"no replay";
        assert LaunchLedger.sample(s).first.values().next().spent;
        LaunchWatch.reset();state.rules.sector=s;
        long stamp=s.save.meta.timestamp;s.save.meta.timestamp++;LaunchWatch.capture();assert pad.items.total()==100:"another save";
        s.save.meta.timestamp=stamp;LaunchWatch.capture();assert pad.items.total()==0&&pad.launchCounter==0:"settle before paused re-save";
        assert core.items.get(cargo)==9500&&pad.liquids.get(Liquids.oil)==0&&Math.abs(pipe.liquids.get(Liquids.oil)-3)<.01;
        LaunchWatch.before();assert pad.items.total()==0&&Math.abs(pipe.liquids.get(Liquids.oil)-3)<.01;
        System.out.println("PASS: first batch, progress, fuel reservation, real native landing, no core draw or reload replay");
    }
}
