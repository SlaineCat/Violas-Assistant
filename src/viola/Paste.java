package viola;

import arc.Core;
import arc.math.geom.Point2;
import arc.struct.Seq;
import java.util.*;
import java.util.function.Predicate;
import mindustry.entities.units.BuildPlan;
import mindustry.input.Binding;
import mindustry.world.Block;
import mindustry.world.blocks.ConstructBlock.ConstructBuild;
import static mindustry.Vars.*;
import static viola.Flow.*;

/** DesktopInput moves the held plans in place, but flushPlans queues copies. */
final class Paste {
    private record Pending(BuildPlan plan,Block block,int group){}
    private final Groups groups;
    private final Set<Site> preview=Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<Integer,Pending> pending=new HashMap<>();
    private final Set<BuildPlan> previous=Collections.newSetFromMap(new IdentityHashMap<>());
    private BuildPlan first;
    private Boolean override;
    private boolean confirming;
    Predicate<Block> factory;

    Paste(Groups groups){this.groups=groups;}
    void clear(){
        preview.clear();pending.clear();previous.clear();first=null;override=null;confirming=false;
    }
    boolean unified(){return first!=null&&(override!=null?override:Core.settings.getBool("va-paste-group",false));}
    private void track(Seq<BuildPlan> held){
        BuildPlan next=held.isEmpty()?null:held.first();
        if(first!=next){first=next;override=null;confirming=false;previous.clear();preview.clear();}
    }
    boolean before(boolean join){
        return before(control.input.selectPlans,player.unit().plans(),join,Core.input.keyTap(Binding.select));
    }
    boolean before(Seq<BuildPlan> held,Iterable<BuildPlan> queue,boolean join,boolean click){
        track(held);
        if(join&&first!=null)override=!unified();
        confirming=click&&first!=null&&(unified()||override!=null);
        if(confirming){previous.clear();for(var plan:queue)previous.add(plan);}
        return join&&first!=null;
    }
    boolean after(){return after(control.input.selectPlans,player.unit().plans());}
    boolean after(Seq<BuildPlan> held,Iterable<BuildPlan> queue){
        boolean wasUnified=unified();track(held);
        boolean changed=wasUnified!=unified();
        if(confirming){
            confirming=false;
            var selected=new HashMap<Integer,BuildPlan>();
            for(var p:held)if(!p.breaking&&p.block!=null)selected.put(Point2.pack(p.x,p.y),p);
            int id=0;
            for(var plan:queue){
                if(plan.breaking||previous.contains(plan))continue;
                int key=Point2.pack(plan.x,plan.y);var source=selected.get(key);
                if(source==null||source.block!=plan.block||source.rotation!=plan.rotation)continue;
                if(id==0)id=groups.newId();
                if(wasUnified&&!groups.pins.containsKey(key)&&factory.test(plan.block))
                    pending.put(key,new Pending(plan,plan.block,id));
            }
            previous.clear();
            if(id!=0){override=null;changed=true;}
        }
        if(pending.isEmpty())return changed;
        // Only a completed factory gets a lasting anchor. Until then cancellation,
        // moving a queue entry or replacing it with a fresh plan must drop the pin.
        for(var plan:queue)previous.add(plan);
        var it=pending.entrySet().iterator();
        while(it.hasNext()){
            var entry=it.next();int key=entry.getKey();var p=entry.getValue();
            var b=world.build(key);
            if(b!=null&&b.pos()==key&&b.team==player.team()){
                if(b.block==p.block){groups.pins.putIfAbsent(key,p.group);it.remove();continue;}
                if(b instanceof ConstructBuild c&&c.current==p.block&&!c.activeDeconstruct)continue;
            }
            var plan=p.plan;
            if(!previous.contains(plan)||plan.breaking||plan.block!=p.block||Point2.pack(plan.x,plan.y)!=key){it.remove();changed=true;}
        }
        previous.clear();return changed;
    }
    void beginPreview(){preview.clear();}
    void preview(Site site){if(unified())preview.add(site);}
    Integer pin(Site site){
        if(!site.factory)return null;
        if(preview.contains(site))return 0;
        var p=pending.get(site.key());return p!=null&&p.block==site.block?p.group:null;
    }
    void forget(Site site){pending.remove(site.key());preview.remove(site);}
}
