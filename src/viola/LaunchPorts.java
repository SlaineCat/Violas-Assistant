package viola;

import java.util.*;
import mindustry.content.Blocks;
import mindustry.type.*;
import mindustry.world.blocks.campaign.LandingPad;
import mindustry.world.blocks.campaign.LandingPad.LandingPadBuild;
import static mindustry.Vars.*;

/** Observe actual receiving facilities. Never synthesize a landing or change native cooldowns. */
final class LaunchPorts {
    private LaunchPorts(){}
    private static final Map<LandingPadBuild,Port> ports=new IdentityHashMap<>();
    private static final Set<Item> configured=Collections.newSetFromMap(new IdentityHashMap<>());
    private static Map<Item,Float> capacity=new IdentityHashMap<>(),prior=new IdentityHashMap<>();
    private static Sector receiver;
    private static double now;
    private static final class Port {
        Item item;
        double blocked=-1;
    }
    static void clear(){ports.clear();capacity.clear();prior.clear();configured.clear();receiver=null;now=0;}
    static boolean waiting(Sector s,Item item){return receiver==s&&configured.contains(item)&&!capacity.containsKey(item);}
    static void observe(Sector s,float delta){
        if(s!=receiver){clear();receiver=s;}
        now+=delta;
        var tmp=prior;prior=capacity;capacity=tmp;capacity.clear();
        configured.clear();
        ports.keySet().removeIf(b->!b.isValid()||b.team!=state.rules.defaultTeam);
        for(var build:state.rules.defaultTeam.data().getBuildings(Blocks.landingPad)){
            if(!(build instanceof LandingPadBuild b)||!b.isValid()||b.config==null||!b.enabled||!b.allowUpdate())continue;
            LandingPad block=(LandingPad)b.block;
            configured.add(b.config);
            var p=ports.computeIfAbsent(b,k->new Port());
            if(p.item!=b.config){p.item=b.config;p.blocked=-1;}
            boolean landing=b.arriving==b.config;
            float limit=60f*block.itemCapacity/(block.cooldownTime+block.arrivalDuration);
            // One timer per item, not per pad. A long interval between two landings at this pad
            // includes its siblings' turns. Account real throughput once in Budget.finish().
            if(b.items.total()==0)p.blocked=-1;
            else if(p.blocked<0)p.blocked=now;
            // Emptying a landed batch during normal cooldown isn't congestion.
            if(p.blocked>=0&&now-p.blocked>=block.cooldownTime)continue;
            // A recently landed pad can refill during cooldown. Test the next batch's water
            // requirement once cooldown expires; a fully dry pad stops immediately.
            float water=b.liquids.get(block.consumeLiquid);
            if(!landing&&water<block.consumeLiquidAmount&&(b.cooldown<=0||water<=0))continue;
            capacity.merge(p.item,limit,Float::sum);
        }
        // IdentityHashMap compares boxed values by reference, so compare rates numerically.
        if(prior.size()!=capacity.size())LaunchNetwork.invalidate();
        else for(var entry:capacity.entrySet())if(!entry.getValue().equals(prior.get(entry.getKey()))){LaunchNetwork.invalidate();break;}
    }
    static void capture(LaunchLedger.Sample out){
        out.inspected=true;
        capacity.forEach((item,rate)->out.service.put(item.name,rate));
    }
    static boolean valid(Sector source,Sector dest){
        return dest!=null&&source!=dest&&dest.planet==source.planet&&dest.hasBase();
    }
    static float limit(Sector dest,Item item){
        if(dest.isBeingPlayed())return dest==receiver?capacity.getOrDefault(item,0f):0;
        if(dest.isAttacked())return 0;
        var sample=LaunchLedger.sample(dest);
        float historical=sample==null?LaunchLedger.mean(dest.info.imports,item):sample.landed.get(item.name,0f);
        if(sample==null||!sample.inspected)return Math.max(0,historical);
        float port=sample.service.get(item.name,0f);
        return Math.min(port,Math.max(0,historical));
    }
    static boolean unknown(Sector dest,Item item){
        var sample=LaunchLedger.sample(dest);
        return !dest.isBeingPlayed()&&(sample==null||!sample.inspected||sample.service.get(item.name,0f)>0)&&limit(dest,item)<=0;
    }
}
