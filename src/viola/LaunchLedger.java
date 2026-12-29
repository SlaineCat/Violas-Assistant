package viola;

import arc.Core;
import arc.struct.ObjectMap;
import java.util.*;
import mindustry.game.SectorInfo.ExportStat;
import mindustry.type.*;
import mindustry.world.blocks.campaign.LaunchPad.LaunchPadBuild;
import static mindustry.Vars.*;

/** Evidence collected in the loaded map. Never infer a launch from nominal pad capacity. */
final class LaunchLedger {
    private LaunchLedger(){}
    public static final class Sample {
        public boolean pads,managed,receiver;
        public long saved;
        public ObjectMap<String,Boolean> original=new ObjectMap<>();
        public ObjectMap<String,String> cargo=new ObjectMap<>();
        public ObjectMap<String,Float> rates=new ObjectMap<>(),shipped=new ObjectMap<>();
        public ObjectMap<String,Float> controlled=new ObjectMap<>(),other=new ObjectMap<>(),net=new ObjectMap<>(),landed=new ObjectMap<>();
        public boolean inspected;
        public ObjectMap<String,Float> service=new ObjectMap<>(),withdraw=new ObjectMap<>(),returnable=new ObjectMap<>();
        public ObjectMap<String,Float> residual=new ObjectMap<>();
        public ObjectMap<String,LaunchBatch.Cargo> first=new ObjectMap<>();
        void add(Item item,float rate,boolean managedPad){
            if(!(rate>0&&Float.isFinite(rate)))return;
            var map=managedPad?controlled:other;
            map.put(item.name,map.get(item.name,0f)+rate);
        }
    }
    private static final Map<Sector,Sample> cache=new IdentityHashMap<>();
    static void clear(){cache.clear();}
    static void forget(Sector s){cache.remove(s);}
    static Sample sample(Sector s){
        String key=LaunchPlan.key(s,"sample");
        if(!Core.settings.has(key))return null;
        var sample=cache.computeIfAbsent(s,k->Core.settings.getJson(key,Sample.class,Sample::new));
        return sample.saved!=0&&(s.save==null||s.save.meta==null||sample.saved!=s.save.meta.timestamp)?null:sample;
    }
    static void save(Sector s,Sample sample){
        if(s.save!=null&&s.save.meta!=null)sample.saved=s.save.meta.timestamp;
        cache.put(s,sample);Core.settings.putJson(LaunchPlan.key(s,"sample"),sample);
    }
    // SaveWriteEvent also fires for previews, checkpoints and failed writes. Only publish after the
    // campaign slot actually received new metadata. No file reads, including during a world switch.
    private static Runnable pending;
    static void flush(){
        Runnable action=pending;pending=null;
        if(action!=null)action.run();
    }
    static void stage(Sector s,Sample sample){
        flush();
        var previous=sample(s);
        sample.receiver=sample.receiver||previous!=null&&previous.receiver;
        if(sample.managed||sample.receiver)baseline(s,sample);
        if(previous!=null)previous.residual.each((name,fraction)->{
            if(sample.net.containsKey(name)&&fraction>0&&fraction<1)sample.residual.put(name,fraction);
        });
        if(!sample.pads&&!sample.receiver&&previous==null&&!s.info.anyExports()&&!sample.inspected)return;
        var slot=s.save;if(slot==null)return;
        var meta=slot.meta;
        pending=()->{if(s.save==slot&&slot.meta!=null&&slot.meta!=meta)save(s,sample);};
    }
    private static void baseline(Sector s,Sample sample){
        s.info.imports.each((item,stat)->{if(stat.mean>0)sample.landed.put(item.name,stat.mean);});
        s.info.production.each((item,stat)->{
            float verified=sample.controlled.get(item.name,0f)+sample.other.get(item.name,0f);
            // A broken route can still have a negative rolling core delta. Stop the observed drain,
            // but never turn an unverified route's history into positive production or new shipments.
            float measured=Math.max(0,mean(s.info.export,item));
            if(verified>0)sample.shipped.put(item.name,Math.min(verified,measured));
            else if(sample.managed&&stat.mean<0&&measured>0)sample.shipped.put(item.name,Math.min(-stat.mean,measured));
            if(verified>0){
                float local=Math.max(0,stat.mean-sample.landed.get(item.name,0f));
                if(sample.withdraw.containsKey(item.name))local+=Math.min(sample.withdraw.get(item.name),sample.shipped.get(item.name,0f));
                sample.returnable.put(item.name,Math.max(local,sample.returnable.get(item.name,0f)));
            }
            if(sample.landed.containsKey(item.name)||sample.shipped.containsKey(item.name))sample.net.put(item.name,stat.mean);
        });
        for(var batch:sample.first.values()){
            Item item=content.item(batch.item);if(item==null)continue;
            if(!sample.shipped.containsKey(batch.item))sample.shipped.put(batch.item,0f);
            if(!sample.net.containsKey(batch.item))sample.net.put(batch.item,mean(s.info.production,item));
        }
    }
    static void trackReceiver(Sector s){
        if(!LaunchPlan.allowed(s)||s.planet.campaignRules.legacyLaunchPads)return;
        Sample sample=sample(s);
        if(sample==null){sample=new Sample();sample.pads=s.info.anyExports();}
        if(!sample.receiver){sample.receiver=true;if(!sample.managed)baseline(s,sample);save(s,sample);}
    }
    static void enter(Sector s,Set<LaunchPadBuild> linked){
        var sample=sample(s);if(sample==null)return;
        LaunchBatch.reconcile(s,sample);
        // The building's enabled flag is serialized by vanilla. Restore prior ownership before re-evaluating links.
        sample.original.each((pos,on)->{
            if(world.build(Integer.parseInt(pos)) instanceof LaunchPadBuild pad&&linked.contains(pad)&&pad.team==state.rules.defaultTeam)
                pad.control(mindustry.logic.LAccess.enabled,on?1:0,0,0,0);
        });
        restoreRates(s,sample);
    }
    static void releaseProjection(Sector s){
        Sample data=sample(s);if(data==null||!data.managed)return;
        restoreRates(s,data);s.saveInfo();
    }
    private static void restoreRates(Sector s,Sample sample){
        sample.net.each((name,value)->{
            var item=content.item(name);if(item!=null&&s.info.production.containsKey(item))s.info.production.get(item).mean=value;
        });
        sample.shipped.each((name,value)->{
            var item=content.item(name);if(item!=null)set(s.info.export,item,value);
        });
        sample.landed.each((name,value)->{
            var item=content.item(name);if(item!=null)set(s.info.imports,item,value);
        });
    }
    static float mean(ObjectMap<Item,ExportStat> map,Item item){
        var stat=map.get(item);return stat==null?0:stat.mean;
    }
    static void sync(){
        if(!LaunchPlan.local())return;
        LaunchNetwork.refresh();LaunchNetwork.persist();
    }
    static boolean set(ObjectMap<Item,ExportStat> map,Item item,float value){
        if(!Float.isFinite(value)||mean(map,item)==value)return false;
        map.get(item,ExportStat::new).mean=value;return true;
    }
}
