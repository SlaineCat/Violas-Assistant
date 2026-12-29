package viola;

import arc.Events;
import arc.util.Time;
import java.util.*;
import mindustry.content.*;
import mindustry.core.GameState;
import mindustry.game.*;
import mindustry.gen.LaunchPayload;
import mindustry.type.*;
import mindustry.world.blocks.campaign.LandingPad;
import mindustry.world.blocks.campaign.LandingPad.LandingPadBuild;
import mindustry.world.blocks.campaign.LaunchPad;
import mindustry.world.blocks.campaign.LaunchPad.LaunchPadBuild;
import mindustry.world.blocks.logic.LogicBlock.*;
import mindustry.world.blocks.power.PowerGraph;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;
import mindustry.world.blocks.storage.Unloader.UnloaderBuild;
import static mindustry.Vars.*;
import static viola.LaunchChecks.*;

/** Synthetic campaign. No map or player data is read. Compare real pad updates with away rates. */
public final class LaunchNetworkChecks {
    private static final int initial=18746,reserve=20000,cap=21300;
    private static final float supply=1645f/60;
    private static Item alloy;
    private static Sector home,target;
    private static LandingPadBuild port;
    private static int shipments;
    private static float proven;
    private static final arc.audio.Sound silent=new arc.audio.Sound(){
        @Override public int at(float x,float y,float pitch){return 0;}
        @Override public int at(float x,float y,float pitch,float volume){return 0;}
    };
    private static void step(boolean runTurn){
        state.updateId++;Time.delta=1;
        LaunchWatch.before();
        if(runTurn)universe.runTurn();
        LaunchWatch.after();
    }
    static int loaded(){
        var core=(CoreBuild)add(Blocks.coreNucleus,50);core.storageCapacity=cap;Team.sharded.cores().add(core);
        core.items.set(alloy,initial);
        var controller=(LogicBuild)add(Blocks.logicProcessor,20);if(controller.power!=null)controller.power.status=1;
        var pads=new ArrayList<LaunchPadBuild>();
        var graph=new PowerGraph(false){public float getLastPowerProduced(){return 500;}};
        var belt=add(Blocks.router,7);var pipe=add(Blocks.conduit,8);pipe.liquids.add(Liquids.oil,8);
        for(int i=0;i<5;i++){
            var pad=(LaunchPadBuild)add(Blocks.advancedLaunchPad,21+i);
            pad.power.graph=graph;pad.power.status=1;pad.applyBoost(2.5f,100000);
            pad.items.add(alloy,100);pad.liquids.add(Liquids.oil,40);pad.proximity.add(belt);pad.proximity.add(pipe);
            pad.launchCounter=new float[]{599,1799,1371,1799,1209}[i];pads.add(pad);
            controller.links.add(new LogicLink(21+i,10,"pad"+(i+1),true));
        }
        assert LaunchProcessor.preview(controller).apply();
        assert LaunchPlan.gate(home,"20000");
        Events.on(EventType.LaunchItemEvent.class,e->{LaunchWatch.arrived(e.stack);shipments+=e.stack.amount;});
        var flying=new ArrayList<LaunchPayload>();
        int produced=0,burned=0,first=-1;
        for(int frame=1;frame<=36000;frame++){
            Time.delta=1;state.updateId++;LaunchWatch.before();
            int next=frame*1645/3600,goods=next-produced;produced=next;
            // Real pad timing, synthetic steady belt, oil, power and output sink.
            for(var pad:pads){
                int amount=Math.min(goods,100-pad.items.total());goods-=amount;pad.items.add(alloy,amount);
                pad.efficiency=pad.enabled?1:0;pad.updateTile();
            }
            int inc=Math.min(goods,cap-core.items.get(alloy));core.items.add(alloy,inc);burned+=goods-inc;
            flying.clear();mindustry.gen.Groups.all.each(e->{if(e instanceof LaunchPayload pod)flying.add(pod);});
            for(var pod:flying)pod.update();
            LaunchWatch.after();
            if(shipments>0&&first<0)first=frame;
            if(frame<=2700)assert shipments==0;
        }
        int cached=pads.stream().mapToInt(p->p.items.total()).sum();
        int pending=mindustry.gen.Groups.all.count(e->e instanceof LaunchPayload)*100;
        assert initial+500+produced==core.items.get(alloy)+shipments+pending+cached+burned:"loaded conservation";
        assert first>2700&&first<3100:"first launch after replenishment, not after two minutes: "+first;
        assert core.items.get(alloy)==cap;
        home.info.rawProduction.put(alloy,stat(supply));home.info.production.put(alloy,stat(supply-20));
        home.info.export.put(alloy,stat(20));capture(home);
        var evidence=LaunchLedger.sample(home);
        proven=evidence.controlled.get(alloy.name,0f);
        assert evidence.rates.size==5&&proven>35&&proven<=5*500/60f+.01f:"actual overdrive evidence "+evidence.rates;
        System.out.println("Loaded 600s: launched="+(shipments+pending)+", stored="+core.items.get(alloy)+", cached="+cached+", burned="+burned);
        var u=(UnloaderBuild)add(Blocks.unloader,41);u.proximity.add(core);u.sortItem=Items.copper;
        var pad=pads.get(0);pad.proximity.add(u);assert !LaunchWatch.fromCore(pad,alloy);
        u.sortItem=alloy;assert LaunchWatch.fromCore(pad,alloy);
        LaunchWatch.reset();
        Team.sharded.data().getBuildings(Blocks.advancedLaunchPad).clear();
        Team.sharded.data().getBuildings(Blocks.logicProcessor).clear();
        return shipments+pending;
    }
    private static void source(Sector s,float output,int stock){
        s.info.storageCapacity=cap;s.info.items.set(alloy,stock);s.info.destination=target;
        s.info.production.put(alloy,stat(output));s.info.rawProduction.put(alloy,stat(output));s.info.export.put(alloy,stat(0));
        var observed=new LaunchLedger.Sample();observed.pads=observed.managed=true;observed.add(alloy,proven,true);
        LaunchLedger.stage(s,observed);commit(s);assert LaunchPlan.gate(s,"20000");
    }
    static void away(int real){
        state.rules.sector=target;source(home,supply,initial);
        port=(LandingPadBuild)add(Blocks.landingPad,60);port.config=alloy;
        ((LandingPad)port.block).landSound=silent;port.liquids.add(Liquids.water,3000);
        int landed=0,first=-1;double sent=0;
        for(int frame=1;frame<=36000;frame++){
            Time.delta=1;state.updateId++;LaunchWatch.before();
            if(frame%7200==0)universe.runTurn();
            float rate=home.info.getExport(alloy);
            if(rate>0&&first<0)first=frame;
            sent+=rate/60d;
            port.updateTile();
            if(port.items.total()>0){landed+=port.items.total();port.items.clear();}
            port.liquids.add(Liquids.water,3000-port.liquids.get(Liquids.water));
            LaunchWatch.after();
            if(frame==1800)assert Math.abs(home.info.items.get(alloy)-19568)<=1;
            if(frame%600==0&&frame<=7200){
                double accounted=home.info.items.get(alloy)+landed+(port.arriving==null?0:100)
                    +100*Math.min(1,target.info.importCooldownTimers.get(alloy,0));
                assert Math.abs(accounted-initial-frame*1645d/3600)<1.01:"two-minute balance "+accounted;
            }
        }
        System.out.printf(Locale.ROOT,"Away 600s: offered=%.1f, native landed=%d, stored=%d, first offer=%.2fs%n",sent,landed,home.info.items.get(alloy),first/60d);
        assert first>2700&&first<2800;
        assert home.info.items.get(alloy)==cap&&Math.abs(real-sent)<=200;
        assert landed>0&&landed<=sent+1&&sent-landed<sent*.05+100:"native receiver drift";
        // No speculative imports: the real receiver was emptied into a counter, not the core.
        assert target.info.items.get(alloy)==0;
    }
    static void limits(){
        // Reproduce the observed end-of-landing dip below 1,500 while water is refilling.
        port.arriving=null;port.cooldown=.8f;port.liquids.clear();port.liquids.add(Liquids.water,1300);
        LaunchPorts.observe(target,1);assert LaunchPorts.limit(target,alloy)==20:"normal cooldown is not a supply outage";
        port.arriving=null;port.cooldown=0;port.liquids.clear();
        target.info.importCooldownTimers.put(alloy,.2f);
        for(int i=0;i<60;i++){
            state.updateId++;LaunchWatch.before();port.updateTimers();LaunchWatch.after();
        }
        assert home.info.getExport(alloy)==0:"dry";
        assert target.info.importCooldownTimers.get(alloy,0)==.2f:"paid progress lost during water outage";
        port.liquids.add(Liquids.water,1500);
        state.updateId++;LaunchWatch.before();port.updateTimers();LaunchWatch.after();
        assert Math.abs(target.info.importCooldownTimers.get(alloy,0)-(.2f+1f/300))<.0001f:"resume exactly once";
        for(int i=0;i<60;i++)step(false);
        assert home.info.getExport(alloy)==20:"resume";
        port.items.add(alloy,100);for(int i=0;i<240;i++)step(false);
        assert home.info.getExport(alloy)==0:"backed up";
        port.items.clear();for(int i=0;i<60;i++)step(false);
        assert home.info.getExport(alloy)==20;
        var second=base(225);source(second,20,21000);
        assert home.info.getExport(alloy)==10&&second.info.getExport(alloy)==10:"shared receiver budget";
        var ordinary=base(224);ordinary.info.destination=target;ordinary.info.export.put(alloy,stat(6));LaunchLedger.sync();
        assert home.info.getExport(alloy)==7&&second.info.getExport(alloy)==7&&ordinary.info.getExport(alloy)==6;
        second.info.items.set(alloy,15000);LaunchLedger.sync();assert second.info.getExport(alloy)==0;
        assert home.info.getExport(alloy)==14:"reserve ordinary traffic";
        port.config=Items.silicon;for(int i=0;i<60;i++)step(false);assert home.info.getExport(alloy)==0;
        port.config=alloy;for(int i=0;i<60;i++)step(false);assert home.info.getExport(alloy)==14;
        int amount=second.info.items.get(alloy);LaunchWatch.reset();step(false);
        assert Math.abs(second.info.items.get(alloy)-amount)<=1:"short switch replayed production";
    }
    private static double pending(){return (port.arriving==null?0:100)+100d*Math.min(1,target.info.importCooldownTimers.get(alloy,0));}
    static void longRun(){
        // No burning and no other consumers: the discrepancy must stay below one item, not
        // one extra frame of nominal dispatch every time the native cooldown rolls over.
        source(home,20,reserve);double start=pending();int received=0;
        for(int i=1;i<=108000;i++){
            state.updateId++;Time.delta=1;LaunchWatch.before();
            if(i%7200==0)universe.runTurn();
            port.updateTile();received+=port.items.total();port.items.clear();
            port.liquids.add(Liquids.water,3000-port.liquids.get(Liquids.water));
            LaunchWatch.after();
            if(i%3600==0){
                double drift=home.info.items.get(alloy)-reserve+received+pending()-start-i/3d;
                assert Math.abs(drift)<1.1:"long-term drift: "+drift;
            }
        }
        System.out.println("1800s: native received="+received+", retained="+(home.info.items.get(alloy)-reserve)+", balanced within one item");
    }
    static void boundaries(){
        // Same production, different physical provenance. A direct belt must not draw from storage.
        source(home,5,reserve+100);assert home.info.getExport(alloy)==5;
        var link=LaunchLedger.sample(home);link.withdraw.put(alloy.name,20f);LaunchLedger.sync();
        assert home.info.getExport(alloy)==20;
        for(int i=0;i<1200;i++){
            state.updateId++;LaunchWatch.before();port.updateTile();port.items.clear();
            port.liquids.add(Liquids.water,3000-port.liquids.get(Liquids.water));LaunchWatch.after();
            assert home.info.items.get(alloy)>=reserve;
        }
        assert home.info.items.get(alloy)<=reserve+1&&home.info.getExport(alloy)<5.1f;
        // A construction order takes 5000 once. Below the reserve the measured full refill
        // returns, rather than freezing the previously observed partial inflow forever.
        home.info.items.set(alloy,15000);home.info.rawProduction.get(alloy).mean=100;
        link.net.put(alloy.name,60f);link.shipped.put(alloy.name,40f);link.returnable.put(alloy.name,100f);
        LaunchLedger.sync();assert home.info.getExport(alloy)==0&&home.info.production.get(alloy).mean==100;
        for(int i=1;i<=3000;i++)step(i==1800);
        assert Math.abs(home.info.items.get(alloy)-reserve)<=1;step(false);assert home.info.getExport(alloy)>0;
        // An import which vanilla counts in raw production must not finance an export loop.
        link.landed.put(alloy.name,100f);link.withdraw.clear();LaunchLedger.sync();
        assert home.info.getExport(alloy)==0&&home.info.production.get(alloy).mean==0;
        // Replace the synthetic slot: no network work should use stale proof.
        home.save.meta.timestamp++;LaunchLedger.sync();assert LaunchLedger.sample(home)==null;
        source(home,20,cap);
    }
    static void rotatingPads(){
        // Three silicon pads share ONE timer. Ten seconds between ships means thirty seconds
        // per pad even with unlimited water and an empty output. That's not congestion.
        Item si=Items.silicon;
        var second=(LandingPadBuild)add(Blocks.landingPad,64);
        var third=(LandingPadBuild)add(Blocks.landingPad,68);
        var pads=List.of(port,second,third);
        for(var p:pads){p.config=si;p.arriving=null;p.items.clear();p.liquids.clear();p.liquids.add(Liquids.water,3000);}
        target.info.getImportRates(target.planet)[si.id]=10;
        for(int i=0;i<9;i++){
            var next=pads.get(i%3);next.arriving=si;LaunchPorts.observe(target,600);
            next.arriving=null;LaunchPorts.observe(target,0);
            assert LaunchPorts.limit(target,si)==60:"round-robin throttled as blocked: "+LaunchPorts.limit(target,si);
        }
        second.liquids.clear();third.items.add(si,100);LaunchPorts.observe(target,1);LaunchPorts.observe(target,151);
        assert LaunchPorts.limit(target,si)==20:"one wet, two unavailable";
        third.items.clear();second.liquids.add(Liquids.water,1600);LaunchPorts.observe(target,1);
        assert LaunchPorts.limit(target,si)==60:"recovery";
    }
    public static void main(String[] args){
        LaunchChecks.init();alloy=Items.surgeAlloy;home=base(226);target=base(143);
        state.rules.sector=home;state.rules.planet=home.planet;state.set(GameState.State.playing);
        home.planet.campaignRules.legacyLaunchPads=false;home.info.destination=target;
        target.info.imports.put(alloy,stat(20));target.info.production.put(alloy,stat(20));
        ((LaunchPad)Blocks.advancedLaunchPad).launchSound=silent;
        Events.on(EventType.TurnEvent.class,e->LaunchNetwork.turn());
        int real=loaded();away(real);longRun();boundaries();limits();rotatingPads();
        System.out.println("PASS: launch network comparison, native turns, wet/dry, congestion, shared capacity and re-entry");
    }
}
