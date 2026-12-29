package viola;

import arc.Core;
import arc.mock.*;
import arc.struct.Seq;
import arc.util.Time;
import java.util.*;
import mindustry.ai.UnitCommand;
import mindustry.ai.types.CommandAI;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.logic.GlobalVars;
import mindustry.net.Net;
import mindustry.type.UnitType;
import mindustry.world.Block;
import mindustry.world.blocks.logic.LogicBlock.*;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;
import static mindustry.Vars.*;
import static viola.CourierPlan.*;

/** Native inventory transfers, flight steering and processor links on a temporary in-memory world. */
public final class CourierChecks {
    static final Team us=Team.sharded;
    static final class Flyer extends UnitEntity {
        Flyer(UnitType type){set(type,new CommandAI());team=us;elevation=1;health=maxHealth=100;}
        @Override public boolean isAdded(){return true;}
    }
    static Building block(Block type,int x){return block(type,x,10);}
    static Building block(Block type,int x,int y){
        var b=type.newBuilding().create(type,us);b.tile=world.tile(x,y);b.tile.build=b;b.tile.updateBlockReference(type);
        b.x=b.tile.worldx();b.y=b.tile.worldy();b.enabled=true;b.efficiency=1;if(b.power!=null)b.power.status=1;
        us.data().getBuildings(type).add(b);return b;
    }
    static void fleet(){
        assert !Core.settings.getBool(Courier.enabled,false);
        assert CourierFleet.limit(UnitTypes.flare,24,false)==24;
        assert CourierFleet.limit(UnitTypes.poly,6,false)==0&&CourierFleet.limit(UnitTypes.poly,24,false)==6;
        CourierSettings.defaults();assert Core.settings.getInt("va-courier-stock")==2000;
        assert CourierFleet.limit(UnitTypes.mega,24,false)==6;
        Core.settings.put("va-courier-reserve",10);
        for(var type:new UnitType[]{UnitTypes.poly,UnitTypes.mega}){
            Core.settings.put("va-courier-"+type.name,24);
            assert CourierFleet.limit(type,24,false)==14&&CourierFleet.limit(type,10,false)==0;
            assert CourierFleet.limit(type,48,false)==24&&CourierFleet.limit(type,48,true)==0;
        }
        CourierSettings.defaults();
        assert CourierFleet.limit(UnitTypes.mega,24,true)==0;
        assert CourierFleet.limit(UnitTypes.antumbra,24,false)==0&&CourierFleet.limit(UnitTypes.eclipse,24,false)==0;
        var u=new Flyer(UnitTypes.flare);assert CourierFleet.idle(u,us);
        u.flag=1;assert !CourierFleet.idle(u,us);u.flag=0;
        u.command().commandPosition(new arc.math.geom.Vec2(60,60));assert !CourierFleet.idle(u,us);
        var poly=new Flyer(UnitTypes.poly);poly.command().command(UnitCommand.assistCommand);assert !CourierFleet.idle(poly,us);
        assert CourierGoods.supports(Blocks.overdriveDome,Items.silicon)&&CourierGoods.supports(Blocks.overdriveDome,Items.phaseFabric);
        assert CourierGoods.supports(Blocks.mender,Items.silicon)&&!CourierGoods.supports(Blocks.mender,Items.phaseFabric);
        assert CourierGoods.supports(Blocks.mendProjector,Items.phaseFabric)&&CourierGoods.supports(Blocks.forceProjector,Items.phaseFabric);
        assert !CourierGoods.supports(Blocks.overdriveProjector,Items.silicon)&&!CourierGoods.supports(Blocks.vault,Items.silicon);
    }
    static void metrics(Building core,Building a,Building b){
        var outage=new CourierRates.History();outage.add(2,2,5);assert outage.percent().equals("0%");
        var h=new CourierRates.History();h.add(1,0,30);assert h.percent().equals("100%"):"no padding";
        h.add(2,1,15);assert h.percent().equals("75%"):"customer time weighting";
        h.add(1,1,0);assert h.percent().equals("75%"):"pause";
        h.add(0,0,100);assert h.percent().equals("75%"):"no clients is not downtime";
        h.add(2,0,CourierRates.window-101);assert !h.percent().equals("100%"):"short outage must remain visible";
        h.add(2,0,1);assert h.percent().equals("100%"):"expire partial span";
        var s=new CourierSupply();var key=new Key(a,Items.phaseFabric);var l=s.ledger(key);
        l.observe(4,0);l.observe(0,60);l.observe(0,75);assert l.risk==1;
        l.observe(1,100);l.observe(0,120);assert l.risk==2;
        l.observe(2,120+CourierRates.window);assert l.risk==1;
        l.arrivals.add(new CourierSupply.Arrival(70,5));l.arrivals.add(new CourierSupply.Arrival(2500,5));
        assert l.covered(1,10,300,0)==6:"late cargo cannot fill earlier gap";
        assert l.horizon(1,10,300,0)==4000;
        s.clear();var n=new Need(key,0,10,300,core,-300);
        s.ledger(key).observe(0,0);s.check(n,0,false);s.finish(10);
        assert s.report(10).contains("库存不足");
        s.begin(Set.of(a),List.of(),20);s.check(n,10,true);s.finish(20);
        assert s.report(20).contains("无可派单位")&&s.report(20).contains("库存不足");
        s.begin(Set.of(a),List.of(),21+CourierRates.window);assert s.report(21+CourierRates.window).isEmpty();
        var rescue=new CourierResume();var u=new Flyer(UnitTypes.flare);var v=new Flyer(UnitTypes.flare);
        us.data().updateCount(u.type,2);Core.settings.put(Courier.enabled,true);
        rescue.hold(new Trip(u,n));rescue.hold(new Trip(v,n));
        var selected=Seq.<Unit>with(u);assert rescue.choices(selected,us).size()==1;
        u.lastCommanded=player.coloredName();var old=rescue.choices(selected,us).get(0);
        u.lastCommanded=player.coloredName();assert !rescue.release(old,us,true):"a new order invalidates the confirmation";
        assert rescue.release(rescue.choices(selected,us).get(0),us,false)&&rescue.held(v);
        us.data().updateCount(u.type,-2);Core.settings.put(Courier.enabled,false);
        System.out.println("PASS: partial window, simulation time, diagnosis, risk, arrivals and explicit resume");
    }
    static void routes(Building core,Building a,Building b){
        var flyer=new Flyer(UnitTypes.flare);flyer.set(core);
        var first=new Need(new Key(a,Items.phaseFabric),0,10,300,core,-120);
        var near=new Need(new Key(b,Items.phaseFabric),0,10,300,core,-100);
        var other=new Need(new Key(a,Items.silicon),0,10,300,core,-110);
        var reserved=new HashSet<Key>();
        var trip=route(flyer,first,List.of(first,near,other),10,reserved);
        assert trip.stops.size()==2&&trip.load==10&&reserved.size()==2&&!reserved.contains(other.key());
        assert trip.stops.getFirst().amount()==5&&trip.stops.getLast().amount()==5;
        assert dispatch(other,List.of(trip),0,new HashMap<>()):"urgent second material";
        var work=new HashMap<Trip,Float>();var batch=new Need(other.key(),5,5,500,core,1800);
        assert !dispatch(batch,List.of(trip),0,work):"reuse busy unit before deadline";
        boolean additional=false;
        for(int i=0;i<20;i++)if(dispatch(batch,List.of(trip),0,work)){additional=true;break;}
        assert additional:"a single aircraft cannot cover unlimited concurrent demand";
        assert !dispatch(new Need(other.key(),9,1,500,core,3800),List.of(),0,new HashMap<>()):"wait to consolidate";
        var partial=route(flyer,first,List.of(first,near),3,new HashSet<>());assert partial.load==3;
        var item=Items.phaseFabric;core.items.set(item,2000);assert Courier.pickup(flyer,core,item,10)==0;
        Core.settings.put("va-courier-stock",10000);core.items.set(item,10000);
        assert Courier.pickup(flyer,core,item,10)==0;
        core.items.set(item,12);Core.settings.put("va-courier-stock",8);
        assert Courier.pickup(flyer,core,item,10)==4&&core.items.get(item)==8&&flyer.stack.amount==4;
        assert Courier.deliver(flyer,b,item,4)==0:"not in transfer range";
        flyer.set(b);b.items.set(item,9);assert Courier.deliver(flyer,b,item,4)==1&&flyer.stack.amount==3&&b.items.get(item)==10;
        b.team=Team.crux;assert Courier.deliver(flyer,b,item,3)==0;b.team=us;
        flyer.set(core);state.rules.coreIncinerates=true;((CoreBuild)core).storageCapacity=8;
        assert Courier.deliver(flyer,core,item,3)==0&&flyer.stack.amount==3:"never incinerate returns";
        ((CoreBuild)core).storageCapacity=100;
        assert Courier.deliver(flyer,core,item,3)==3&&core.items.get(item)==11;
        b.items.clear();core.items.clear();Core.settings.put("va-courier-stock",0);
    }
    static void simulate(Building core,Building a,Building b){
        var proc=(LogicBuild)block(Blocks.microProcessor,51);
        proc.updateCode(CourierLogic.mark(""));
        var la=new LogicLink(48,10,"overdrive1",true);proc.links.add(la);proc.links.add(new LogicLink(54,10,"overdrive2",true));
        var list=new Seq<Building>();CourierProcessors.targets(us,list);assert list.size==2:"linked targets: "+list;
        var u=new Flyer(UnitTypes.flare);u.set(core);var controller=u.controller();
        us.data().units.add(u);us.data().updateCount(u.type,1);
        var item=Items.phaseFabric;core.items.set(item,30);
        var c=new Courier();var input=new mindustry.input.DesktopInput();var selected=input.selectedUnits;Core.settings.put(Courier.enabled,true);
        input.commandMode=true;selected.add(u);
        Time.delta=1;int last=-100;int drops=0;
        for(int i=0;i<600;i++){
            state.tick=i;int before=u.stack.amount;c.tick(false,state.tick);
            if(i==0)assert c.active()==1:c.status();
            if(before!=u.stack.amount){assert i-last>=delay:"cooldown";last=i;if(before>u.stack.amount)drops++;}
            assert u.controller()==controller&&!u.command().hasCommand();
            assert core.items.get(item)+a.items.get(item)+b.items.get(item)+u.stack.amount==30:"conservation";
            u.x+=u.vel.x;u.y+=u.vel.y;u.vel.scl(.95f);
            if(drops==2)break;
        }
        assert drops==2&&a.items.get(item)==5&&b.items.get(item)==5:"multi-stop delivery: "+u+" "+c.status();
        a.items.clear();b.items.clear();u.set(core);u.vel.setZero();state.tick=1200;c.tick(false,state.tick);
        assert c.active()==1;state.tick++;c.tick(false,state.tick);assert u.stack.amount==10;
        assert selected.contains(u,true);state.tick++;c.tick(false,state.tick);assert c.active()==1&&u.stack.amount==10:"selection is not a command";
        u.command().commandPosition(new arc.math.geom.Vec2(100,100));state.tick++;c.tick(false,state.tick);assert c.active()==0&&u.stack.amount==10:"player takeover keeps cargo";
        assert c.recovery.held(u);var choice=c.recovery.choices(selected,us).get(0);
        assert !c.resume(choice,false)&&u.command().hasCommand():"no clearing orders without confirmation";
        selected.clear();assert c.resume(c.recovery.choices(selected,us).get(0),true)&&!u.command().hasCommand();
        assert !c.resume(choice,true):"cannot repeat resume";
        u.set(core);u.vel.setZero();state.tick=1400;c.tick(false,state.tick);assert u.stack.amount==0&&core.items.get(item)==20;
        var poly=new Flyer(UnitTypes.poly);poly.set(core);poly.command().command(UnitCommand.moveCommand);
        us.data().units.add(poly);us.data().updateCount(poly.type,12);
        Core.settings.put("va-courier-flare",false);
        state.tick=2200;c.tick(true,state.tick);assert c.active()==0:"builder reserve during construction";
        assert c.status().contains("无可派单位")&&c.status().contains("最近耗尽"):c.status();
        a.efficiency=0;a.power.status=0;Core.settings.put("va-courier-stock",20);
        c.tick(true,2250);assert c.status().contains("客户无电")&&c.status().contains("库存不足"):c.status();
        a.efficiency=a.power.status=1;Core.settings.put("va-courier-stock",0);
        state.tick=2500;c.tick(false,state.tick);assert c.active()==1;
        state.tick++;c.tick(false,state.tick);assert poly.stack.amount==20:"large carrier consolidates";
        state.tick++;c.tick(true,state.tick);assert c.active()==0&&poly.stack.amount==20;
        state.tick=2800;c.tick(false,state.tick);assert poly.stack.amount==0&&core.items.get(item)==20:"resume by returning paused cargo";
        Core.settings.put("va-courier-flare",true);state.tick=3100;c.tick(false,state.tick);state.tick++;c.tick(false,state.tick);
        assert u.stack.amount==10;
        Core.settings.put("va-courier-flare",false);c.tick(false,3102);
        assert u.stack.amount==10&&c.recovery.held(u)&&c.recovery.choices(selected,us).isEmpty();
        Core.settings.put("va-courier-flare",true);u.controller(new mindustry.ai.types.LogicAI());
        assert c.recovery.choices(selected,us).isEmpty():"never take over a logic unit";
        u.controller(controller);assert c.resume(c.recovery.choices(selected,us).get(0),false);
        proc.enabled=false;((CoreBuild)core).storageCapacity=10;state.tick=3200;c.tick(false,state.tick);
        assert u.stack.amount==10&&c.active()==0:"full core parks the manifest";
        ((CoreBuild)core).storageCapacity=100;state.tick=3300;c.tick(false,state.tick);
        assert u.stack.amount==0&&a.items.get(item)==0&&b.items.get(item)==0:"disabled processor cancels all stops";
        proc.enabled=true;state.tick=3500;c.tick(false,state.tick);assert c.active()>0;
        net=new Net(null){@Override public boolean active(){return true;}};assert !Courier.local();
        c.tick(false,state.tick);assert c.active()==0&&core.items.get(item)==20:"joining network cancels before taking";
        net=new Net(null);state.rules.logicUnitControl=false;assert !Courier.local();
    }
    private static void sustained(boolean scattered,int fleet,boolean sync,boolean traffic){
        state=new GameState();state.set(GameState.State.playing);world=new World();world.resize(360,240).fill();
        var core=(CoreBuild)block(Blocks.coreShard,scattered?95:5);us.cores().add(core);core.storageCapacity=5000;
        if(scattered)core.y=145*tilesize;
        var goods=new mindustry.type.Item[]{Items.phaseFabric,Items.silicon};
        for(var item:goods)core.items.set(item,4000);
        var targets=new Building[scattered?36:12];
        for(int i=0;i<targets.length;i++){
            int x=scattered?10+i%6*36:42+i*26;
            int y=scattered?10+i/6*36:10;
            var p=(LogicBuild)block(Blocks.microProcessor,x-4,y);p.updateCode(CourierLogic.mark(""));
            targets[i]=block(Blocks.overdriveDome,x,y);p.links.add(new LogicLink(x,y,"dome1",true));
        }
        for(int i=0;i<fleet;i++){
            var u=new Flyer(UnitTypes.flare);u.set(core);us.data().units.add(u);us.data().updateCount(u.type,1);
        }
        var c=new Courier();var consumed=new int[2];
        int period=(int)CourierGoods.period(targets[0],goods[0]);assert period>0;
        int empty=0;int warmup=period*20,rounds=period*100,miss=0,peak=0;long total=0;
        for(int tick=0;tick<rounds;tick++){
            state.tick=tick;
            if(traffic){
                us.data().tree().clear();for(var unit:us.data().units)us.data().tree().insert(unit);
            }
            for(var b:targets){
                b.efficiency=b.items.has(goods[0])&&b.items.has(goods[1])?1:0;
                if(tick>=warmup&&b.efficiency==0)empty++;
            }
            c.tick(false,state.tick);
            for(var u:us.data().units){u.x+=u.vel.x;u.y+=u.vel.y;u.vel.scl(.95f);}
            if(tick>=warmup){int active=c.active();total+=active;peak=Math.max(peak,active);}
            for(var b:targets){
                var dome=(mindustry.world.blocks.defense.OverdriveProjector.OverdriveBuild)b;
                if(sync){
                    if(tick%period==period-1){
                        if(b.efficiency==0){if(tick>=warmup)miss++;continue;}
                        for(int i=0;i<2;i++){b.items.remove(goods[i],1);consumed[i]++;}
                    }
                    continue;
                }
                if(b.efficiency==0){if(tick>=warmup&&tick%period==0)miss++;continue;}
                if(++dome.useProgress>=period){
                    dome.useProgress-=period;
                    for(int i=0;i<2;i++){b.items.remove(goods[i],1);consumed[i]++;}
                }
            }
        }
        for(int i=0;i<2;i++){
            int amount=core.items.get(goods[i])+consumed[i];
            for(var u:us.data().units)if(u.stack.item==goods[i])amount+=u.stack.amount;
            for(var b:targets)amount+=b.items.get(goods[i]);
            assert amount==4000:"map-wide conservation";
        }
        double mean=(double)total/(rounds-warmup);
        System.out.println("Traffic="+traffic+" "+targets.length+" domes, "+fleet+" Flares, empty ticks="+empty+", period="+period+", steady mean="+mean+", peak="+peak+", missed cycles="+miss);
        assert miss==0&&empty==0:"no interruptions after warmup";
    }
    static void retirement(){
        state=new GameState();state.set(GameState.State.playing);world=new World();world.resize(100,100).fill();
        var core=(CoreBuild)block(Blocks.coreShard,50,50);us.cores().add(core);core.storageCapacity=50;
        var u=new Flyer(UnitTypes.flare);u.set(core);u.addItem(Items.silicon,8);us.data().units.add(u);us.data().updateCount(u.type,1);
        var c=new Courier();c.tick(false,0);assert u.stack.amount==8&&c.active()==0:"do not take unowned cargo";
        var pick=CourierDepot.candidate(u,us);assert pick!=null;
        u.command().commandPosition(new arc.math.geom.Vec2(25,25));assert !c.reclaim(pick):"order during confirmation";
        u.command().clearCommands();u.lastCommanded=player.coloredName();assert !c.reclaim(pick);
        core.items.set(Items.silicon,50);state.rules.coreIncinerates=true;
        assert c.reclaim(CourierDepot.candidate(u,us));
        for(int i=1;i<=210;i++){
            c.tick(false,i);u.x+=u.vel.x;u.y+=u.vel.y;u.vel.scl(.95f);
        }
        assert u.stack.amount==8&&core.items.get(Items.silicon)==50&&u.dst(core)>9*tilesize:"hold outside a full core";
        core.items.set(Items.silicon,30);
        for(int i=211;i<550;i++){
            c.tick(false,i);u.x+=u.vel.x;u.y+=u.vel.y;u.vel.scl(.95f);
        }
        assert u.stack.amount==0&&core.items.get(Items.silicon)==38&&u.dst(core)>9*tilesize:"deposit then disperse";
        var d=new CourierDepot();var air=new CourierAirspace();air.update(us,1);u.set(core);u.vel.setZero();d.park(u,0);
        u.controller(new mindustry.ai.types.LogicAI());d.update(us,1,false,air);
        assert !d.active()&&u.vel.isZero()&&CourierDepot.candidate(u,us)==null:"native logic takes precedence";
        var p=(LogicBuild)block(Blocks.microProcessor,42,50);
        var other=(LogicBuild)block(Blocks.microProcessor,46,50);
        var ai=(mindustry.ai.types.LogicAI)u.controller();ai.controller=p;
        var marked="set lease 77\nucontrol flag lease 0 0 0 0\n";
        p.updateCode(marked);p.executor.optionalVar("lease").setnum(77);u.flag=77;
        var leases=CourierDepot.claims(p);assert leases.size()==1;
        p.updateCode(CourierLogic.mark(marked));ai.controller=other;
        assert !leases.get(0).release(p)&&u.flag==77&&ai.controlTimer>0:"other processor now owns carrier";
        ai.controller=p;assert leases.get(0).release(p)&&u.flag==0&&ai.controlTimer==0:"only confirmed carrier and flag released";
        System.out.println("PASS: verified returns, no incineration, parking and priority");
    }
    static void relay(){
        state=new GameState();state.set(GameState.State.playing);world=new World();world.resize(1170,30).fill();
        var core=(CoreBuild)block(Blocks.coreShard,5);us.cores().add(core);core.storageCapacity=5000;
        var p=(LogicBuild)block(Blocks.microProcessor,1101);p.updateCode(CourierLogic.mark(""));
        var dome=(mindustry.world.blocks.defense.OverdriveProjector.OverdriveBuild)block(Blocks.overdriveDome,1105);
        p.links.add(new LogicLink(1105,10,"dome1",true));
        for(var item:new mindustry.type.Item[]{Items.phaseFabric,Items.silicon})core.items.set(item,500);
        for(int i=0;i<10;i++){
            var u=new Flyer(UnitTypes.flare);u.set(core);us.data().units.add(u);us.data().updateCount(u.type,1);
        }
        var c=new Courier();int empty=0,peak=0;
        for(int now=0;now<45000;now++){
            state.tick=now;dome.efficiency=dome.items.has(Items.silicon)&&dome.items.has(Items.phaseFabric)?1:0;
            if(dome.efficiency>0&&++dome.useProgress>=300){
                dome.useProgress=0;dome.items.remove(Items.phaseFabric,1);dome.items.remove(Items.silicon,1);
            }
            if(now>=9000&&dome.efficiency==0)empty++;
            c.tick(false,now);int carried=0;
            for(var u:us.data().units){
                u.x+=u.vel.x;u.y+=u.vel.y;u.vel.scl(.95f);
                if(u.stack.amount>0&&u.stack.item==Items.phaseFabric&&u.vel.x>0)carried++;
            }
            peak=Math.max(peak,carried);
        }
        System.out.println("1100 tiles, simultaneous phase deliveries="+peak+", empty ticks="+empty);
        assert peak==2&&empty==0:"long-haul relay";
    }
    private static byte[] snapshot(Courier c)throws java.io.IOException{
        var buf=new java.io.ByteArrayOutputStream();c.memory.write(new java.io.DataOutputStream(buf));return buf.toByteArray();
    }
    private static Courier restore(byte[] data)throws java.io.IOException{
        CourierCargo.clear();var c=new Courier();
        c.memory.read(new java.io.DataInputStream(new java.io.ByteArrayInputStream(data)),data.length);return c;
    }
    static void loadedNetwork()throws java.io.IOException{
        state=new GameState();state.set(GameState.State.playing);world=new World();world.resize(355,170).fill();
        var core=(CoreBuild)block(Blocks.coreShard,320,85);us.cores().add(core);core.storageCapacity=5000;
        var goods=new mindustry.type.Item[]{Items.silicon,Items.phaseFabric};for(var item:goods)core.items.set(item,4000);
        var sites=new ArrayList<Building>();
        for(int i=0;i<27;i++){
            int x=34+i%9*21,y=30+i/9*52;
            var processor=(LogicBuild)block(Blocks.microProcessor,x+3,y);processor.updateCode(CourierLogic.mark(""));
            sites.add(block(Blocks.overdriveDome,x,y));processor.links.add(new LogicLink(x,y,"dome1",true));
        }
        Core.settings.put("va-courier-poly",4);var units=us.data().units;
        for(int i=0;i<26;i++){
            var u=new Flyer(i<22?UnitTypes.flare:UnitTypes.poly);u.set(core);u.id=100+i;units.add(u);
            u.command().command(UnitCommand.moveCommand);us.data().updateCount(u.type,1);
        }
        us.data().updateCount(UnitTypes.poly,16);var first=units.first();first.flag=37030;first.addItem(Items.silicon,7);
        var c=new Courier();c.tick(false,0);assert !c.owned(first):"do not automatically claim old cargo";
        assert CourierCargo.oldRoute(first,us)&&c.adopt(first,true)&&first.flag==37030;
        byte[] original=snapshot(c);assert original.length>8;var bad=original.clone();bad[6]^=1;
        assert Arrays.equals(original,snapshot(restore(original))):"quick resave before first simulation tick";
        var damaged=restore(bad);damaged.tick(false,0);assert !damaged.owned(first):"ignore damaged manifest";
        // Invalid replays must not run other valid orders against the shared fixture.
        var savedUnits=units.copy();units.clear();units.add(first);
        first.id++;var changed=restore(original);changed.tick(false,0);assert !changed.owned(first);first.id--;
        first.x+=40;changed=restore(original);changed.tick(false,0);assert !changed.owned(first);first.x-=40;
        units.clear();units.addAll(savedUnits);
        c=restore(original);c.tick(false,0);assert c.owned(first)&&first.stack.amount==7&&first.flag==37030;
        int empty=0,cycles=0;
        for(int tick=1;tick<=19500;tick++){
            if(tick==10317||tick==12888||tick==14715||tick==17601){
                var saved=snapshot(c);units.reverse();c=restore(saved);
            }
            us.data().tree().clear();for(var unit:units)us.data().tree().insert(unit);
            for(var b:sites){
                var dome=(mindustry.world.blocks.defense.OverdriveProjector.OverdriveBuild)b;
                dome.efficiency=b.items.has(goods[0])&&b.items.has(goods[1])?1:0;
                if(dome.efficiency>0&&++dome.useProgress>=300){dome.useProgress=0;cycles++;for(var g:goods)b.items.remove(g,1);}
                if(tick>6000&&dome.efficiency==0)empty++;
            }
            c.tick(false,tick);for(var unit:units){unit.x+=unit.vel.x;unit.y+=unit.vel.y;unit.vel.scl(.95f);}
            if(tick==10317)assert c.lines.owns(first)&&first.flag==37030:"resume route after reload";
        }
        for(var g:goods){
            int sum=core.items.get(g)+cycles;for(var b:sites)sum+=b.items.get(g);
            for(var u:units)if(u.stack.item==g)sum+=u.stack.amount;
            assert sum==(g==Items.silicon?4007:4000):"loaded network conservation";
        }
        assert empty==0:"outages across reload: "+empty;
        assert !c.memory.writeNet();
        // Force two returning jobs with surplus. Neither a build interruption nor losing the
        // remaining destinations may make the cargo owner disappear from the manifest.
        var poly=units.get(23);var plane=units.get(8);
        for(var u:new Unit[]{poly,plane}){
            var trip=c.manifest(u);assert trip!=null;
            u.stack.item=trip.item;u.stack.amount=2;trip.load=10;trip.carried=2;trip.picked=false;trip.line=true;
            if(u==plane)for(var stop:trip.stops)stop.key().target().enabled=false;
            u.set(100*tilesize,80*tilesize);
        }
        c.tick(true,19501);
        assert c.owned(poly)&&c.manifest(poly).paused&&poly.stack.amount==2;
        assert c.owned(plane)&&c.manifest(plane).stops.isEmpty()&&plane.stack.amount==2;
        c.tick(false,19700);assert c.owned(poly)&&!c.manifest(poly).paused;
        Core.settings.remove("va-courier-poly");CourierCargo.clear();
        System.out.println("PASS: high-load paired runs, flagged cargo, corrupt and stale manifests, mid-flight reload, conservation");
    }
    private static byte[] legacy(int version,Unit u,Building target)throws java.io.IOException{
        var bytes=new java.io.ByteArrayOutputStream();var out=new java.io.DataOutputStream(bytes);
        out.writeInt(version);out.writeByte(us.id);out.writeInt(u.id);out.writeByte(1);out.writeByte(2);
        out.writeInt(u.stack.amount);out.writeFloat(u.x);out.writeFloat(u.y);out.writeDouble(u.flag);
        if(version==2){out.writeInt(target.pos());out.writeBoolean(true);}
        var crc=new java.util.zip.CRC32();crc.update(bytes.toByteArray());out.writeInt((int)crc.getValue());return bytes.toByteArray();
    }
    private static void orders()throws java.io.IOException{
        state=new GameState();state.set(GameState.State.playing);world=new World();world.resize(180,70).fill();
        var core=(CoreBuild)block(Blocks.coreShard,10);us.cores().add(core);core.storageCapacity=4000;
        var a=block(Blocks.overdriveProjector,72);var b=block(Blocks.overdriveProjector,76);
        var p=(LogicBuild)block(Blocks.microProcessor,74);p.updateCode(CourierLogic.mark(""));
        p.links.add(new LogicLink(72,10,"projector1",true));p.links.add(new LogicLink(76,10,"projector2",true));
        var u=new Flyer(UnitTypes.flare);u.set(350,80);us.data().units.add(u);us.data().updateCount(u.type,1);
        core.items.set(Items.phaseFabric,100);var c=new Courier();c.tick(false,10);
        var t=c.manifest(u);assert t!=null&&!t.picked&&t.stops.size()==2&&!t.line;
        var stops=List.copyOf(t.stops);t.ready=77;
        var pending=snapshot(c);var copy=restore(pending);copy.tick(false,1000);var again=copy.manifest(u);
        assert again!=null&&!again.picked&&again.item==Items.phaseFabric&&List.copyOf(again.stops).equals(stops);
        assert again.ready==1067&&core.items.get(Items.phaseFabric)==100:"relative cooldown and no double pickup";
        u.set(core);copy.tick(false,1068);assert u.stack.amount==10;
        var loaded=snapshot(copy);var resumed=restore(loaded);resumed.tick(false,2);again=resumed.manifest(u);
        assert again!=null&&again.picked&&List.copyOf(again.stops).equals(stops)&&again.ready==92;
        assert u.stack.amount+core.items.get(Items.phaseFabric)==100;
        for(int version:new int[]{1,2}){
            var older=restore(legacy(version,u,b));older.tick(false,2);
            assert older.owned(u)&&older.manifest(u).picked&&u.stack.amount==10;
            if(version==2)assert older.manifest(u).stops.peek().key().target()==b;
        }
        u.command().commandPosition(new arc.math.geom.Vec2(100,200));resumed=restore(loaded);resumed.tick(false,3);
        assert resumed.manifest(u)==null&&u.command().hasCommand():"do not take over active commands";
        u.command().clearCommands();p.links.first().valid=false;resumed=restore(loaded);resumed.tick(false,4);
        assert resumed.manifest(u).stops.size()==1&&resumed.manifest(u).stops.peek().key().target()==b;
        assert a.items.total()==0&&b.items.total()==0;
        System.out.println("PASS: exact empty and loaded multi-stop orders, cooldown, command and link changes");
    }
    private static void standby(){
        state=new GameState();state.set(GameState.State.playing);world=new World();world.resize(330,160).fill();
        var core=(CoreBuild)block(Blocks.coreShard,310,80);us.cores().add(core);core.storageCapacity=20000;
        core.items.set(Items.silicon,15000);core.items.set(Items.phaseFabric,15000);
        Core.settings.put("va-courier-stock",10000);
        for(int i=0;i<12;i++){
            int x=35+20*(i%4),y=35+40*(i/4);
            var proc=(LogicBuild)block(Blocks.microProcessor,x+3,y);proc.updateCode(CourierLogic.mark(""));
            var dome=block(Blocks.overdriveDome,x,y);proc.links.add(new LogicLink(x,y,"dome1",true));
            dome.items.set(Items.silicon,10);dome.items.set(Items.phaseFabric,10);
        }
        for(int i=0;i<16;i++){
            var type=i<12?UnitTypes.flare:UnitTypes.poly;
            var u=new Flyer(type);u.id=500+i;u.set(core);u.command().command(UnitCommand.moveCommand);
            us.data().units.add(u);us.data().updateCount(type,1);
        }
        us.data().updateCount(UnitTypes.poly,16);var c=new Courier();c.tick(false,0);
        var primary=us.data().units.get(12);assert c.lines.owns(primary);
        var earlier=new Flyer(UnitTypes.poly);earlier.id=1;earlier.set(core);earlier.command().command(UnitCommand.moveCommand);
        us.data().units.insert(0,earlier);us.data().updateCount(earlier.type,1);
        var before=new IdentityHashMap<Unit,mindustry.type.Item>();
        for(var u:us.data().units)if(c.lines.owns(u))before.put(u,c.lines.item(u));
        c.tick(false,1);
        var roster=new ArrayList<Unit>(before.keySet());var kept=new ArrayList<Unit>(roster);
        kept.remove(2);kept.add(0,earlier);CourierLines.keepSlots(kept,roster);
        for(int j=0;j<roster.size();j++)assert kept.get(j)==(j==2?earlier:roster.get(j));
        var group=new java.util.HashSet<Building>();for(var b:us.data().getBuildings(Blocks.overdriveDome))group.add(b);
        c.lines.plan(us,group,Map.of(),c.recovery,false);
        for(var u:before.keySet())assert before.get(u)==c.lines.item(u):"new candidate reassigned existing route";
        var item=c.lines.item(primary);var target=us.data().getBuildings(Blocks.overdriveDome).find(b->c.lines.covers(new Key(b,item)));
        assert target!=null;target.items.set(item,2);primary.x=12;primary.y=10;
        c.tick(false,15);
        int extra=0;
        for(var u:us.data().units){var trip=c.manifest(u);if(trip!=null&&!trip.line&&trip.item==item&&trip.stops.peek().key().target()==target)extra++;}
        assert extra==1:"one spare for a late fixed route: "+extra;
        core.items.set(item,10000);c.tick(false,16);assert core.items.get(item)==10000:"reserve at pickup";
        System.out.println("PASS: reserve-first limits and independent emergency run for fixed line");
    }
    public static void main(String[] args)throws Exception{
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();Core.files=new MockFiles();
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();net=new Net(null);
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();logicVars=new GlobalVars();logicVars.init();
        world.resize(100,40).fill();player=Player.create();player.team(us);state.set(GameState.State.playing);
        var core=(CoreBuild)block(Blocks.coreShard,5);us.cores().add(core);
        var a=block(Blocks.overdriveProjector,48);var b=block(Blocks.overdriveProjector,54);
        fleet();metrics(core,a,b);routes(core,a,b);simulate(core,a,b);
        for(boolean traffic:new boolean[]{false,true})for(boolean sync:new boolean[]{false,true}){
            sustained(true,24,sync,traffic);sustained(false,24,sync,traffic);
        }
        relay();retirement();loadedNetwork();orders();standby();
        System.out.println("PASS: courier fleet, rates, routes, native inventory, cooldown, player priority and offline guard");
    }
}
