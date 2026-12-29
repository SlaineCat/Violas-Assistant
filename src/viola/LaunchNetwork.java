package viola;

import java.util.*;
import mindustry.content.Planets;
import mindustry.type.*;
import static mindustry.Vars.*;
import static viola.LaunchLedger.*;

/** Serpulo's new pads use rates, not legacy core deliveries. Route the supply once per destination/item. */
final class LaunchNetwork {
    private LaunchNetwork(){}
    private record Sink(Sector dest,Item item){}
    private static final class Budget {
        float requested,fixed,limit,prior,used;
        final Sector dest;
        final Item item;
        Budget(Sector dest,Item item){this.dest=dest;this.item=item;limit=LaunchPorts.limit(dest,item);}
        float share(float request){
            return requested<=0?0:request*Math.min(1,Math.max(0,limit-fixed)/requested);
        }
        void start(){prior=dest.info.importCooldownTimers.get(item,0f);}
        void finish(float ticks){
            used=1;
            if(!dest.isBeingPlayed()||requested<=0||ticks<=0)return;
            // Native landing timers reset rather than carrying over excess progress. Do not keep
            // billing the sources once a batch is funded but the receiver is still busy.
            float progress=dest.info.importCooldownTimers.get(item,0f);
            // A zero offer normally erases the native timer. Keep only the fraction already
            // paid for when a configured port is temporarily dry or blocked. Never restore
            // a ready/queued batch, a rerouted supply, or a timer reset by an actual landing.
            if(progress==0&&prior>0&&prior<1&&limit==0&&fixed==0&&LaunchPorts.waiting(dest,item)
                &&dest.info.getImportRate(dest.planet,item)==0){
                dest.info.importCooldownTimers.put(item,prior);used=0;return;
            }
            float gain=progress<prior?0:Math.max(0,Math.min(1,progress)-Math.min(1,prior));
            float scheduled=dest.info.getImportRate(dest.planet,item)*ticks/60;
            used=scheduled<=0?0:Math.min(1,gain*mindustry.content.Blocks.landingPad.itemCapacity/scheduled);
            if(used>.999f)used=1;
        }
    }
    private static final Map<Sink,Budget> budgets=new HashMap<>();
    private static final List<Lane> lanes=new ArrayList<>();
    private static final Set<Sector> dirty=new HashSet<>();
    private static final Map<Item,Float> liveLimits=new IdentityHashMap<>();
    private static float elapsed,sinceSave;
    private static boolean updating,invalid=true;
    static void invalidate(){invalid=true;}
    static void clear(){
        LaunchBatch.reset();
        lanes.clear();dirty.clear();budgets.clear();liveLimits.clear();elapsed=sinceSave=0;invalid=true;updating=false;
    }
    static float allowance(Item item){return liveLimits.getOrDefault(item,0f);}
    private static Budget budget(Sector dest,Item item){
        return budgets.computeIfAbsent(new Sink(dest,item),key->new Budget(dest,item));
    }
    static float surplus(Sector s,Item item,Sample sample){
        float raw=mean(s.info.rawProduction,item);
        float imported=sample==null?mean(s.info.imports,item):sample.landed.get(item.name,0f);
        float net=sample==null?mean(s.info.production,item):sample.net.get(item.name,0f);
        float exported=sample==null?mean(s.info.export,item):sample.shipped.get(item.name,0f);
        return Math.max(0,Math.min(raw,net+exported)-imported);
    }
    static float projected(float verified,float supply,float withdrawal,double stock,int floor){
        if(stock<floor||verified<=0)return 0;
        // This is the maximum for the next game second. A shared belt is not a core unloader.
        double draw=Math.min(Math.max(0,withdrawal),Math.max(0,stock-Math.max(0,floor)));
        return (float)Math.min(verified,Math.max(0,supply)+draw);
    }
    private static final class Lane {
        final Sector source;
        final Sample sample;
        final Item item;
        final int floor;
        final float base,landed,supply;
        final boolean exporter;
        float request,fixed,actual,rate,balance,toCore;
        int prior;
        Budget budget;
        Lane(Sector s,Sample sample,Item item,int floor){
            source=s;this.sample=sample;this.item=item;this.floor=floor;
            String name=item.name;
            landed=sample.landed.get(name,0f);
            exporter=floor>=0&&sample.shipped.containsKey(name);
            float recorded=sample.net.get(name,0f)+(exporter?sample.shipped.get(name,0f):0);
            base=exporter?Math.min(recorded,mean(s.info.rawProduction,item)):recorded;
            supply=surplus(s,item,sample);
            if(!exporter)return;
            Sector dest=s.info.destination;
            if(!LaunchPorts.valid(s,dest)||s.isAttacked())return;
            float other=sample.other.get(name,0f),managed=sample.controlled.get(name,0f);
            double stock=(double)s.info.items.get(item)+sample.residual.get(name,0f);
            float draw=sample.withdraw.get(name,0f);
            fixed=projected(other,supply,draw,stock,-1);
            request=Math.max(0,projected(managed+fixed,supply,draw,stock,floor)-fixed);
            budget=budget(dest,item);
            budget.fixed+=fixed;budget.requested+=request;
        }
        void distribute(){
            if(!exporter)return;
            actual=fixed+(budget==null?0:budget.share(request));
            if(set(source.info.export,item,actual))dirty.add(source);
        }
        void balance(){
            float received=0;
            if(landed>0){
                float offered=LaunchWatch.available(source,item,source.info.getImportRate(source.planet,item));
                received=Math.min(landed,Math.min(LaunchPorts.limit(source,item),offered));
                if(set(source.info.imports,item,received))dirty.add(source);
            }
            // Imports may replace their own observed core contribution, never create re-export capacity.
            balance=base-Math.min(Math.max(0,base),landed-received);
            float observed=sample.net.get(item.name,0f);
            toCore=Math.max(Math.max(0,observed),sample.returnable.get(item.name,0f));
            rate=Math.min(balance-actual,toCore);
            if(!Float.isFinite(rate))rate=0;
            if(set(source.info.production,item,rate))dirty.add(source);
        }
        void advance(float seconds){
            if(source.isBeingPlayed()||!source.hasBase()||source.isAttacked())return;
            float spent=budget==null?actual:fixed+(actual-fixed)*budget.used;
            float delta=Math.min(balance-spent,toCore);
            if(!Float.isFinite(delta)||delta==0)return;
            int old=source.info.items.get(item),capacity=source.info.storageCapacity;
            if(old<0||capacity<=0||old>capacity)return;
            // Do not round the fractional carry to the precision of a full core on every tick.
            double value=(double)old+sample.residual.get(item.name,0f)+delta*(double)seconds;
            if(old>=floor&&value<floor||old<floor&&value>=floor||value<=0&&old>0||value>=capacity&&old<capacity)invalid=true;
            value=Math.max(0,Math.min(capacity,value));
            int next=(int)Math.floor(value+1e-6);
            sample.residual.put(item.name,(float)Math.max(0,value-next));
            if(next!=old)source.info.items.set(item,next);
            dirty.add(source);
        }
    }
    static void refresh(){
        LaunchBatch.clear();
        invalid=false;elapsed=0;lanes.clear();budgets.clear();liveLimits.clear();
        Planet planet=Planets.serpulo;
        if(!LaunchPlan.local()||planet.campaignRules.legacyLaunchPads)return;
        Sector here=LaunchPlan.current();
        // First reserve all independent (ordinary, uncontrolled) traffic in the receiver budget.
        for(Sector s:planet.sectors){
            if(!s.hasBase())continue;
            Sector dest=s.info.destination;
            boolean route=LaunchPorts.valid(s,dest);
            Sample data=sample(s);
            boolean managed=s==here?LaunchWatch.controlling(s):data!=null&&data.managed&&!LaunchPlan.gate(s).isEmpty();
            if(route&&managed)trackReceiver(dest);
            if(route){
                s.info.export.each((item,stat)->{
                    if(stat.mean>0&&(!managed||s!=here&&!data.shipped.containsKey(item.name)))budget(dest,item).fixed+=stat.mean;
                });
            }
        }
        for(Sector s:planet.sectors){
            if(!s.hasBase()||s.isBeingPlayed())continue;
            Sample data=sample(s);if(data==null||!data.managed&&!data.receiver)continue;
            int floor=LaunchPlan.threshold(LaunchPlan.gate(s),s.info.storageCapacity);
            if(data.managed&&floor>=0&&!data.first.isEmpty())LaunchBatch.schedule(s,data,floor);
            for(var entry:data.net){
                if(floor<0&&!data.landed.containsKey(entry.key))continue;
                Item item=content.item(entry.key);if(item!=null)lanes.add(new Lane(s,data,item,floor));
            }
            if(data.managed&&floor>=0){
                // A stale minute average is not authorization to run a disconnected or unproven pad.
                s.info.export.each((item,stat)->{
                    if(!data.shipped.containsKey(item.name)&&!data.other.containsKey(item.name)&&stat.mean!=0){
                        stat.mean=0;dirty.add(s);
                    }
                });
            }
        }
        if(here!=null&&LaunchWatch.controlling(here)&&LaunchPorts.valid(here,here.info.destination)){
            Sector target=here.info.destination;
            LaunchWatch.offers((item,request)->{
                var pool=budget(target,item);pool.requested+=request;liveLimits.merge(item,request,Float::sum);
            });
            liveLimits.replaceAll((item,request)->budget(target,item).share(request));
        }
        for(var lane:lanes)lane.distribute();
        for(Sector s:planet.sectors)if(s.hasBase()&&s.info.importRateCache!=null)s.info.refreshImportRates(planet);
        for(var lane:lanes)lane.balance();
    }
    static void before(){
        if(Planets.serpulo.campaignRules.legacyLaunchPads){updating=false;return;}
        if(invalid||elapsed>=30)refresh();
        for(var budget:budgets.values())budget.start();
        for(var lane:lanes)lane.prior=lane.source.info.items.get(lane.item);
        updating=true;
    }
    static void after(float ticks){
        if(!updating)return;
        updating=false;elapsed+=ticks;sinceSave+=ticks;
        for(var budget:budgets.values())budget.finish(ticks);
        for(var lane:lanes)lane.advance(ticks/60f);
        LaunchBatch.advance(ticks,dirty);
        if(sinceSave>=600)persist();
    }
    static void turn(){
        // Universe performs a 120 s lump addition between beforeGameUpdate and TurnEvent.
        // Our lanes already advance on game time. Suppress only that exact duplicate delta;
        // never overwrite an independent mutation, and never touch the live map.
        if(updating)for(var lane:lanes){
            Sector s=lane.source;
            if(!s.hasBase()||s.isBeingPlayed())continue;
            int expected=Math.max(0,Math.min(s.info.storageCapacity,lane.prior+(int)(lane.rate*(int)(turnDuration/60))));
            if(expected!=lane.prior&&s.info.items.get(lane.item)==expected){
                s.info.items.set(lane.item,lane.prior);dirty.add(s);
            }
        }
        invalidate();persist();
    }
    static void persist(){
        if(!LaunchPlan.local())return;
        for(Sector s:dirty){
            if(!s.hasBase()||s.isBeingPlayed())continue;
            Sample data=sample(s);if(data==null)continue;
            s.saveInfo();save(s,data);
        }
        dirty.clear();sinceSave=0;
    }
}
