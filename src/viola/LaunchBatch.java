package viola;

import arc.struct.ObjectMap;
import java.util.*;
import mindustry.content.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.blocks.campaign.*;
import mindustry.world.blocks.campaign.LandingPad.LandingPadBuild;
import mindustry.world.blocks.campaign.LaunchPad.LaunchPadBuild;
import mindustry.world.consumers.ConsumeLiquid;
import static mindustry.Vars.*;

/** Exceptional first load only. A saved, full pad can pay for one landing, never a standing rate. */
final class LaunchBatch {
    private LaunchBatch(){}
    public static final class Cargo {
        public String item;
        public int position,amount,destination=-1;
        public float progress,ticks;
        public boolean spent;
        public boolean landed;
        public ObjectMap<String,Float> oil=new ObjectMap<>();
    }
    private record Trip(Sector source,Sector target,LaunchLedger.Sample sample,Cargo cargo,Item item,int floor){}
    private static final List<Trip> active=new ArrayList<>();
    private static final Map<LandingPadBuild,Trip> arrivals=new IdentityHashMap<>();
    private static final Set<Item> dispatched=new HashSet<>();
    static void clear(){active.clear();}
    static void reset(){clear();arrivals.clear();}
    private static void confirm(){
        arrivals.entrySet().removeIf(e->{
            var pad=e.getKey();var trip=e.getValue();
            if(!pad.isValid()||pad.isFake()||trip.target!=LaunchPlan.current())return true;
            if(pad.arriving!=null)return pad.arriving!=trip.item;
            var stat=trip.target.info.imports.get(trip.item);
            if(stat!=null&&stat.counter>=trip.cargo.amount&&pad.liquidRemoved>=((LandingPad)pad.block).consumeLiquidAmount-.01f
                &&LaunchLedger.sample(trip.source)==trip.sample){
                trip.cargo.landed=true;LaunchLedger.save(trip.source,trip.sample);
                if(!headless&&ui!=null)ui.showInfoFade(Lang.t("首批已着陆：","First batch landed: ")+trip.item.localizedName+" × "+trip.cargo.amount);
            }
            return true;
        });
    }

    static void record(LaunchLedger.Sample sample,LaunchPadBuild pad,Map<Building,Float> reserved){
        if(pad.block!=Blocks.advancedLaunchPad||pad.items.total()!=pad.block.itemCapacity||!LaunchWatch.ready(pad)
            ||pad.power.graph.getLastPowerProduced()<=0||state.getPlanet().campaignRules.legacyLaunchPads)return;
        LaunchPad block=(LaunchPad)pad.block;
        ConsumeLiquid fuel=block.findConsumer(c->c instanceof ConsumeLiquid liq&&liq.liquid==Liquids.oil);
        if(fuel==null||!Float.isFinite(pad.launchCounter)||pad.launchCounter<0)return;
        var cargo=new Cargo();cargo.position=pad.pos();cargo.amount=pad.items.total();cargo.item=pad.items.first().name;
        cargo.progress=pad.launchCounter;
        float remaining=Math.max(0,block.launchTime-pad.launchCounter);
        float speed=pad.timeScale()*Math.min(pad.power.status,1);
        if(!Float.isFinite(speed)||speed<=0)return;
        cargo.ticks=remaining/speed+120f;
        // Reserve only already present oil. Two pads must not both count the same router.
        float need=remaining*fuel.amount;
        var held=new IdentityHashMap<Building,Float>();
        need=take(pad,need,reserved,held);
        for(var b:pad.proximity){
            if(need<=0)break;
            if(b.enabled&&b.team==pad.team&&b.block.outputsLiquid&&b.liquids!=null&&b.isValid())need=take(b,need,reserved,held);
        }
        if(need>.001f)return;
        held.forEach((b,n)->{reserved.merge(b,n,Float::sum);cargo.oil.put(String.valueOf(b.pos()),n);});
        sample.first.put(String.valueOf(pad.pos()),cargo);
    }
    private static float take(Building b,float need,Map<Building,Float> reserved,Map<Building,Float> held){
        float n=Math.min(need,b.liquids.get(Liquids.oil)-reserved.getOrDefault(b,0f));
        if(n>0){held.put(b,n);return need-n;}
        return need;
    }
    static void schedule(Sector s,LaunchLedger.Sample sample,int floor){
        Sector to=s.info.destination;
        if(s.isAttacked()||!LaunchPorts.valid(s,to)||to!=LaunchPlan.current()||sample.saved==0)return;
        for(var cargo:sample.first.values()){
            if(cargo.spent||cargo.amount!=Blocks.advancedLaunchPad.itemCapacity||!Float.isFinite(cargo.ticks)||cargo.item==null)continue;
            Item item=content.item(cargo.item);
            if(item!=null)active.add(new Trip(s,to,sample,cargo,item,floor));
        }
    }
    static void advance(float ticks,Set<Sector> dirty){
        if(!arrivals.isEmpty())confirm();
        if(active.isEmpty()||ticks<=0)return;
        dispatched.clear();
        for(var trip:active){
            var c=trip.cargo;var s=trip.source;var dest=trip.target;var item=trip.item;
            if(c.spent||s.isBeingPlayed()||!s.hasBase()||s.isAttacked()||s.info.destination!=dest||dest!=LaunchPlan.current()
                ||!dest.hasBase()||s.info.items.get(item)<trip.floor||s.save.meta==null||s.save.meta.timestamp!=trip.sample.saved
                ||LaunchPorts.limit(dest,item)<=0)continue;
            if(c.ticks>0){c.ticks=Math.max(0,c.ticks-ticks);dirty.add(s);}
            if(c.ticks>0||dispatched.contains(item))continue;
            // Native requests get first refusal. Never queue over a pending native landing.
            float progress=dest.info.importCooldownTimers.get(item,0f);
            if(progress>=1)continue;
            for(var b:state.rules.defaultTeam.data().getBuildings(Blocks.landingPad)){
                if(!(b instanceof LandingPadBuild pad)||pad.config!=item||!pad.enabled||!pad.isValid()||!pad.allowUpdate()
                    ||pad.isFake()||pad.arriving!=null||pad.cooldown>0||pad.items.total()!=0||pad.efficiency<=0)continue;
                LandingPad block=(LandingPad)pad.block;
                if(block.itemCapacity!=c.amount||pad.liquids.get(block.consumeLiquid)<block.consumeLiquidAmount)continue;
                Call.landingPadLanded(pad.tile);
                if(pad.arriving!=item)break;
                // The saved cargo pays this batch, not the core or the ordinary import stream.
                if(progress>0)dest.info.importCooldownTimers.put(item,progress);
                c.spent=true;c.destination=dest.id;arrivals.put(pad,trip);dispatched.add(item);LaunchLedger.save(s,trip.sample);break;
            }
        }
    }
    static void reconcile(Sector s,LaunchLedger.Sample sample){
        if(s!=LaunchPlan.current()||s.save==null||s.save.meta==null||sample.saved!=s.save.meta.timestamp)return;
        // Apply to this exact loaded save only, never open or patch a remote map. The receipt
        // stays with the old slot stamp in case it is loaded again before a successful save.
        for(var c:sample.first.values()){
            if(!c.spent||!(world.build(c.position) instanceof LaunchPadBuild pad)||pad.team!=state.rules.defaultTeam
                ||pad.block!=Blocks.advancedLaunchPad||pad.pos()!=c.position||pad.launchCounter!=c.progress
                ||c.amount!=pad.block.itemCapacity||pad.items.total()!=c.amount||!pad.items.first().name.equals(c.item))continue;
            pad.items.remove(pad.items.first(),c.amount);pad.launchCounter=0;
            c.oil.each((key,n)->{
                Building b=world.build(Integer.parseInt(key));
                if(b!=null&&b.team==pad.team&&b.liquids!=null&&(b==pad||pad.proximity.contains(b,true))&&n>0&&Float.isFinite(n))
                    b.liquids.remove(Liquids.oil,Math.min(n,b.liquids.get(Liquids.oil)));
            });
        }
    }
}
