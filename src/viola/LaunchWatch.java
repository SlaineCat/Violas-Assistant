package viola;

import arc.util.Time;
import java.util.*;
import mindustry.content.*;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.logic.LAccess;
import mindustry.type.*;
import mindustry.world.Block;
import mindustry.world.blocks.campaign.LaunchPad;
import mindustry.world.blocks.campaign.LaunchPad.LaunchPadBuild;
import mindustry.world.blocks.distribution.ItemBridge.ItemBridgeBuild;
import mindustry.world.blocks.distribution.Conveyor;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;
import mindustry.world.blocks.storage.Unloader.UnloaderBuild;
import mindustry.world.blocks.storage.StorageBlock.StorageBuild;
import static mindustry.Vars.*;

/** Observes only the loaded map. Never transfers an item or calls launch / land. */
final class LaunchWatch {
    private LaunchWatch(){}
    private static final Map<LaunchPadBuild,Boolean> links=new IdentityHashMap<>();
    private static final Map<LaunchPadBuild,Probe> probes=new IdentityHashMap<>();
    private static final Map<Item,Float> live=new IdentityHashMap<>();
    private static final Map<Item,Float> credits=new IdentityHashMap<>(),reserved=new IdentityHashMap<>();
    private static final List<LaunchPadBuild> order=new ArrayList<>();
    private static final Map<Item,Float> replenishment=new IdentityHashMap<>();
    private static final Comparator<LaunchPadBuild> oldest=Comparator.<LaunchPadBuild>comparingDouble(p->probes.get(p).launch).thenComparingInt(Building::pos);
    private static Sector here,lastTarget;
    private static double tick;
    private static Team team(){return state.rules.defaultTeam;}
    static boolean hasPads(){return !team().data().getBuildings(Blocks.advancedLaunchPad).isEmpty()||!team().data().getBuildings(Blocks.launchPad).isEmpty();}
    static boolean managed(){scan();return !links.isEmpty();}
    static void reset(){
        LaunchNetwork.persist();LaunchLedger.flush();LaunchNetwork.clear();LaunchPorts.clear();
        here=lastTarget=null;tick=0;links.clear();probes.clear();order.clear();live.clear();credits.clear();replenishment.clear();LaunchLedger.clear();
    }
    static boolean controlling(Sector s){return s==here&&!links.isEmpty()&&!LaunchPlan.gate(s).isEmpty();}
    static void offers(java.util.function.BiConsumer<Item,Float> accept){
        var core=team().core();if(core==null)return;
        int floor=LaunchPlan.threshold(LaunchPlan.gate(here),core.storageCapacity);
        links.forEach((pad,active)->{
            if(!active||!ready(pad)||pad.items.total()==0)return;
            Item item=pad.items.first();if(core.items.get(item)<floor)return;
            accept.accept(item,pad.block.itemCapacity*60f*pad.timeScale()/((LaunchPad)pad.block).launchTime);
        });
    }
    static void changed(Building b){
        if(here==null||b==null||b.team!=team()||probes.isEmpty())return;
        if(b.block.category==Category.power&&b.power!=null){
            probes.forEach((pad,p)->{if(pad.power!=null&&pad.power.graph==b.power.graph)p.invalidate();});
        }
        if(!transport(b))return;
        replenishment.clear();
        // Follow connected transport on edits, not on every tick. An unrelated belt across the map
        // cannot erase the last successful launch of a dormant pad.
        var seen=new HashSet<Building>();var queue=new ArrayDeque<Building>();queue.add(b);
        while(!queue.isEmpty()){
            var next=queue.removeFirst();
            if(!seen.add(next)||next.team!=team())continue;
            if(next instanceof LaunchPadBuild pad){var p=probes.get(pad);if(p!=null)p.invalidate();continue;}
            if(!transport(next))continue;
            for(var neighbor:next.proximity)if(!seen.contains(neighbor))queue.add(neighbor);
            if(next instanceof ItemBridgeBuild bridge&&bridge.link!=-1&&world.build(bridge.link)!=null)queue.add(world.build(bridge.link));
        }
        probes.forEach((pad,p)->{if(pad.proximity.contains(seen::contains))p.invalidate();});
    }
    private static boolean transport(Building b){
        return switch(b.block.category){
            case distribution,liquid,production,crafting -> true;
            default -> b.block==Blocks.unloader;
        };
    }
    private static void restore(Sector s){
        var sample=LaunchLedger.sample(s);if(sample==null||!sample.managed)return;
        sample.cargo.each((key,name)->{
            Item item=content.item(name);
            if(item==null||!(world.build(Integer.parseInt(key)) instanceof LaunchPadBuild pad)||pad.team!=team()
                ||pad.block!=Blocks.advancedLaunchPad||pad.items.total()>0&&pad.items.first()!=item)return;
            Probe p=new Probe(pad);p.cargo=item;p.launch=0;p.rate=sample.rates.get(key,0f);
            if(!links.containsKey(pad))p.deferred=sample.original.get(key);
            probes.put(pad,p);
        });
    }
    private static void scan(){
        links.clear();
        if(!hasPads()||player==null||player.team()!=team())return;
        for(Block b:new Block[]{Blocks.microProcessor,Blocks.logicProcessor,Blocks.hyperProcessor}){
            for(var build:team().data().getBuildings(b))if(build instanceof LogicBuild p&&LaunchProcessor.marked(p)&&p.isValid()){
                boolean active=LaunchProcessor.active(p);
                LaunchProcessor.links(p,pad->links.merge(pad,active,Boolean::logicalOr));
            }
        }
    }
    static void before(){
        Sector s=LaunchPlan.current();
        if(s==null){if(here!=null){release();reset();}return;}
        if(here!=s){
            reset();here=s;lastTarget=s.info.destination;
            scan();LaunchLedger.enter(s,links.keySet());restore(s);
        }
        if(lastTarget!=s.info.destination){
            LaunchPlan.locked(s);
            if(!links.isEmpty()){LaunchLedger.trackReceiver(lastTarget);LaunchLedger.trackReceiver(s.info.destination);}
            lastTarget=s.info.destination;credits.clear();LaunchNetwork.invalidate();
        }
        scan();
        LaunchPorts.observe(s,Time.delta);
        LaunchNetwork.before();
        reserved.clear();
        var core=team().core();
        int floor=links.isEmpty()?-1:LaunchPlan.threshold(LaunchPlan.gate(s),core==null?0:core.storageCapacity);
        probes.entrySet().removeIf(e->{
            var pad=e.getKey();
            if(!pad.isValid()||pad.team!=team())return true;
            if(!links.containsKey(pad)){
                e.getValue().release(pad);
                // LogicBuild can finish rebuilding its links during the first entity update.
                return links.isEmpty()&&tick>=60;
            }
            return false;
        });
        if(!links.isEmpty())for(Block block:new Block[]{Blocks.advancedLaunchPad,Blocks.launchPad}){
            for(var b:team().data().getBuildings(block))if(b instanceof LaunchPadBuild pad&&!links.containsKey(pad))
                probes.computeIfAbsent(pad,Probe::new).start(pad);
        }
        // Oldest launch first. Otherwise a low receiver cap lets the same pad monopolise
        // every batch and its neighbours can never prove a single real shipment.
        order.clear();
        for(var pad:links.keySet()){probes.computeIfAbsent(pad,Probe::new);order.add(pad);}
        order.sort(oldest);
        for(var pad:order){
            Probe probe=probes.get(pad);
            if(probe.deferred!=null){
                pad.control(LAccess.enabled,probe.deferred?1:0,0,0,0);probe.deferred=null;
            }
            if(state.updateId%60==0&&core!=null&&pad.items.total()>0){
                Item cargo=pad.items.first();
                if(core.items.get(cargo)<floor){
                    float inflow=LaunchLedger.mean(s.info.production,cargo)-LaunchLedger.mean(s.info.imports,cargo);
                    if(inflow>0)replenishment.merge(cargo,inflow,Math::max);
                }
            }
            if(floor<0)probe.release(pad);
            else{
                boolean open=links.get(pad)&&core!=null&&LaunchPorts.valid(here,lastTarget)&&ready(pad)
                    &&above(pad,item->core.items.get(item)>=floor)&&permit(pad,probe);
                probe.drive(pad,open);
            }
            probe.start(pad);
        }
        // When the source itself is being played, its native minute average can outlive a cut belt.
        // Limit only the unloaded receiver's prediction; keep the live export history untouched.
        if(!links.isEmpty()&&lastTarget!=null&&lastTarget!=here&&lastTarget.hasBase()&&!s.planet.campaignRules.legacyLaunchPads){
            live.clear();
            probes.forEach((pad,p)->{
                if((pad.enabled||p.waiting)&&ready(pad)&&p.proven(pad))live.merge(p.cargo,p.rate,Float::sum);
            });
        }else live.clear();
    }
    private static boolean permit(LaunchPadBuild pad,Probe probe){
        if(here.planet.campaignRules.legacyLaunchPads)return true;
        Item item=pad.items.first();float allowed=LaunchNetwork.allowance(item);
        if(allowed<=0){
            // An old destination without observations cannot authorise unlimited traffic. A single
            // native proof cycle allows commissioning before the player visits the receiving map.
            return probe.rate==0&&!probe.pending&&!probe.delivered&&LaunchPorts.unknown(lastTarget,item);
        }
        float batch=pad.block.itemCapacity;
        if(pad.items.total()<batch||pad.launchCounter+Math.max(1,Time.delta)*pad.timeScale()<((LaunchPad)pad.block).launchTime)return true;
        float taken=reserved.getOrDefault(item,0f);
        if(credits.getOrDefault(item,batch)-taken<batch){probe.waiting=true;return false;}
        reserved.put(item,taken+batch);return true;
    }
    static float available(Sector receiver,Item item,float total){
        if(here==null||here!=LaunchPlan.current()||links.isEmpty()||receiver!=here.info.destination)return total;
        var stat=here.info.export.get(item);
        return stat==null?total:Math.max(0,total-Math.max(0,stat.mean-live.getOrDefault(item,0f)));
    }
    private static void release(){probes.forEach((pad,p)->{if(pad.isValid())p.release(pad);});}
    static boolean above(LaunchPadBuild pad,arc.func.Boolf<Item> test){
        if(pad.items.total()==0)return false;
        if(!((LaunchPad)pad.block).acceptMultipleItems)return test.get(pad.items.first());
        for(Item item:content.items())if(pad.items.has(item)&&!test.get(item))return false;
        return true;
    }
    static boolean ready(LaunchPadBuild pad){
        // Disabled consumers themselves report zero efficiency. Check the underlying supply instead.
        if(pad.power==null||pad.power.status<=0||pad.power.graph==null||
            !(pad.power.graph.getLastPowerProduced()>0||pad.power.graph.getLastPowerStored()>0))return false;
        return pad.block!=Blocks.advancedLaunchPad||pad.liquids.get(Liquids.oil)>0;
    }
    static void after(){
        if(here==null||here!=LaunchPlan.current())return;
        tick+=Time.delta;
        probes.forEach((pad,p)->{if(pad.isValid())p.end(pad);});
        credits.replaceAll((item,value)->Math.min(Blocks.advancedLaunchPad.itemCapacity,value+LaunchNetwork.allowance(item)*Time.delta/60f));
        LaunchNetwork.after(Time.delta);
    }
    static void arrived(ItemStack stack){
        if(here==null||here!=LaunchPlan.current())return;
        // Native LaunchPayload.remove() fires once per stack. Match at most one pending full batch.
        Probe first=null;
        for(var entry:probes.entrySet()){
            Probe p=entry.getValue();
            if(p.pending&&p.cargo==stack.item&&entry.getKey().block.itemCapacity==stack.amount
                &&tick-p.launch<=180&&(first==null||first.launch>p.launch))first=p;
        }
        if(first!=null){first.pending=false;first.delivered=true;}
    }
    static void capture(){
        Sector s=LaunchPlan.current();if(s==null)return;
        if(s!=here){
            // Paused immediately after a load: settle a spent batch before a re-save can
            // change the slot stamp. Do not take a new measurement from uninitialised links.
            var old=LaunchLedger.sample(s);if(old!=null)LaunchBatch.reconcile(s,old);
            return;
        }
        scan();
        var sample=new LaunchLedger.Sample();sample.pads=hasPads();sample.managed=!links.isEmpty();
        LaunchPorts.observe(s,0);LaunchPorts.capture(sample);
        var previous=LaunchLedger.sample(s);
        if(sample.managed){
            var oil=new IdentityHashMap<Building,Float>();
            probes.forEach((pad,p)->{
                if(!pad.isValid()||pad.team!=team())return;
                if(p.driving)sample.original.put(Integer.toString(pad.pos()),p.original);
                if((p.driving||pad.enabled)&&links.getOrDefault(pad,pad.enabled)&&ready(pad)&&p.proven(pad)){
                    sample.add(p.cargo,p.rate,links.containsKey(pad));
                    String name=p.cargo.name;
                    if(fromCore(pad,p.cargo))sample.withdraw.put(name,p.rate+sample.withdraw.get(name,0f));
                    float refill=replenishment.getOrDefault(p.cargo,0f);
                    if(previous!=null&&previous.cargo.get(Integer.toString(pad.pos()),"").equals(name))
                        refill=Math.max(refill,previous.returnable.get(name,previous.net.get(name,0f)-previous.landed.get(name,0f)));
                    sample.returnable.put(name,Math.max(0,refill));
                    if(pad.block==Blocks.advancedLaunchPad){
                        String key=Integer.toString(pad.pos());sample.cargo.put(key,p.cargo.name);sample.rates.put(key,p.rate);
                    }
                }else if(links.getOrDefault(pad,false)&&p.rate==0&&p.feeder(pad)){
                    LaunchBatch.record(sample,pad,oil);
                }
            });
        }
        LaunchLedger.stage(s,sample);
    }
    // Positive structural evidence is required before a route can draw down historical stock.
    // Follow only directed belt/bridge segments back to a core or a core-linked vault unloader.
    static boolean fromCore(LaunchPadBuild pad,Item item){
        var queue=new ArrayDeque<Building>();var seen=new HashSet<Building>();queue.add(pad);
        while(!queue.isEmpty()&&seen.size()<1024){
            Building b=queue.remove();if(!seen.add(b))continue;
            if(b instanceof ItemBridgeBuild bridge)for(int i=0;i<bridge.incoming.size;i++){
                var source=world.build(bridge.incoming.get(i));
                if(source instanceof ItemBridgeBuild other&&other.link==b.pos()&&other.team==pad.team&&other.enabled)queue.add(other);
            }
            for(var other:b.proximity){
                if(other.team!=pad.team||!other.enabled||seen.contains(other))continue;
                if(other instanceof UnloaderBuild u&&(u.sortItem==null||u.sortItem==item)
                    &&u.proximity.contains(c->c.team==pad.team&&team().core()!=null&&(c==team().core()||c instanceof StorageBuild&&c.items==team().core().items)))return true;
                if(other.block instanceof Conveyor&&other.front()==b||other instanceof ItemBridgeBuild bridge&&bridge.link==-1)queue.add(other);
            }
        }
        return false;
    }
    static final class Probe {
        Boolean deferred;
        boolean original,driving,last,pending,delivered,waiting;
        Item cargo,before;
        float charge,rate;
        double launch=-1,previous=-1,refill=-1,idle,paused;
        Probe(LaunchPadBuild pad){original=pad.enabled;}
        void drive(LaunchPadBuild pad,boolean open){
            if(!driving)original=pad.enabled;
            driving=true;last=open;
            pad.control(LAccess.enabled,open?1:0,0,0,0);
            // 160.8 still calls updateTile on disabled pads; a fully charged pad otherwise fires at edelta=0.
            float limit=((LaunchPad)pad.block).launchTime;
            if(!open&&pad.launchCounter>=limit)pad.launchCounter=Math.nextDown(limit);
        }
        void release(LaunchPadBuild pad){
            if(driving&&pad.enabled==last)pad.control(LAccess.enabled,original?1:0,0,0,0);
            driving=false;
        }
        void invalidate(){cargo=null;launch=previous=refill=-1;rate=0;pending=delivered=false;idle=paused=0;}
        void start(LaunchPadBuild pad){charge=pad.launchCounter;before=pad.items.first();}
        void end(LaunchPadBuild pad){
            if(driving&&!last&&launch>=0)idle+=Time.delta;
            waiting=false;
            if(pad.enabled&&charge>0&&pad.launchCounter==0&&before!=null){
                if(driving)credits.put(before,0f);
                if(cargo!=before)invalidate();
                paused=idle;idle=0;
                previous=launch;cargo=before;launch=tick;pending=true;delivered=false;
            }
            if(cargo==null)return;
            if(refill<launch&&pad.items.get(cargo)>0&&feeder(pad))refill=tick;
            if(delivered&&refill>=launch){
                // Count this pad's own batches, never the whole sector's export once per pad.
                double period=((LaunchPad)pad.block).launchTime/Math.max(.001f,pad.timeScale());
                double interval=previous<0?Math.max(period,3600):Math.max(period,launch-previous-paused);
                rate=(float)(pad.block.itemCapacity*60/interval);delivered=false;
            }
        }
        boolean feeder(LaunchPadBuild pad){
            return pad.proximity.contains(b->b.team==pad.team&&b.enabled&&b.block.outputsItems()
                &&(!(b.block instanceof mindustry.world.blocks.distribution.Conveyor)||b.front()==pad));
        }
        boolean proven(LaunchPadBuild pad){
            if(cargo==null||rate<=0||!feeder(pad))return false;
            // A charged battery and oil left in the tank cannot support an indefinite offline route.
            if(pad.power.graph.getLastPowerProduced()<=0)return false;
            if(pad.block==Blocks.advancedLaunchPad&&!pad.proximity.contains(b->b.team==pad.team&&b.enabled
                &&b.block.outputsLiquid&&b.liquids!=null&&b.liquids.get(Liquids.oil)>0))return false;
            if(pad.items.total()>0&&pad.items.first()!=cargo)return false;
            float period=((LaunchPad)pad.block).launchTime;
            if(pad.items.total()<pad.block.itemCapacity&&tick-launch>period*2)return false;
            return true;
        }
    }
}
