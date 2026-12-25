package viola;

import arc.math.geom.Rect;
import java.util.IdentityHashMap;
import mindustry.content.*;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.world.blocks.defense.*;
import mindustry.world.blocks.defense.MendProjector.MendBuild;
import mindustry.world.blocks.defense.OverdriveProjector.OverdriveBuild;
import mindustry.world.blocks.defense.RegenProjector.RegenProjectorBuild;
import mindustry.world.consumers.ConsumeItems;
import static mindustry.Vars.tilesize;

/** Live buildings only. A source describes its current capacity, never a target's actual scale. */
final class CoverageMap {
    final IdentityHashMap<Building,Source> sources=new IdentityHashMap<>(),best=new IdentityHashMap<>();
    private final RepairRates repairs=new RepairRates();
    float repair(Building b){return b.isHealSuppressed()?0:repairs.get(b);}
    private final Rect bounds=new Rect();
    float normal,phase,dome;
    float low,high;
    int total,gaps,pending;

    record Source(Building owner,float radius,float boost,boolean running,boolean noFabric){
        boolean square(){return owner instanceof RegenProjectorBuild;}
        boolean suppressed(){return !(owner instanceof OverdriveBuild)&&owner.isHealSuppressed();}
        boolean idle(){return owner instanceof RegenProjectorBuild r&&!r.anyTargets&&!running;}
        boolean unpowered(){
            return !running&&owner.enabled&&!suppressed()&&!idle()&&owner.power!=null&&owner.block.consPower!=null&&owner.power.status<=0;
        }
        String status(){return status(true);}
        String status(boolean showFabric){
            String text;
            if(!owner.enabled)text=Lang.t("已禁用","Disabled");
            else if(suppressed())text=Lang.t("治疗受抑制","Repair suppressed");
            else if(idle())text=Lang.t("待机 · 无损伤目标","Idle · No damage in range");
            else if(unpowered())text=Lang.t("断电","No power");
            else if(!running&&owner.efficiency>0&&boost<=1&&owner instanceof OverdriveBuild)text=Lang.t("效能不足 · 无加速","Efficiency too low to boost");
            else text=running?Lang.t("运行中","Active"):Lang.t("未运行","Inactive");
            return showFabric&&noFabric?text+Lang.t(" · 无相织布"," · No phase fabric"):text;
        }
    }
    private static boolean missingFabric(Building b){
        if(b.items==null||b.cheating())return false;
        for(var c:b.block.consumers)if(c instanceof ConsumeItems items){
            for(var stack:items.items)if(stack.item==Items.phaseFabric&&b.items.get(stack.item)<stack.amount)return true;
        }
        return false;
    }
    private static Source describe(Building b,boolean heal){
        boolean active=b.enabled&&b.efficiency>0;
        if(!heal){
            if(!(b instanceof OverdriveBuild drive)||!(b.block instanceof OverdriveProjector p))return null;
            float boost=drive.realBoost();
            return new Source(b,p.range+drive.phaseHeat*p.phaseRangeBoost,boost,active&&boost>1,missingFabric(b));
        }
        if(b instanceof MendBuild mend&&b.block instanceof MendProjector p){
            return new Source(b,p.range+mend.phaseHeat*p.phaseRangeBoost,0,active&&!b.isHealSuppressed(),missingFabric(b));
        }
        if(b instanceof RegenProjectorBuild&&b.block instanceof RegenProjector p){
            return new Source(b,p.range*tilesize/2f,0,active&&!b.isHealSuppressed(),missingFabric(b));
        }
        return null;
    }
    static boolean eligible(Building b,boolean heal){return !(b instanceof mindustry.world.blocks.ConstructBlock.ConstructBuild)&&!b.block.privileged&&(heal||b.block.canOverdrive);}
    boolean healing(Building b){
        return b.damaged()&&repair(b)>0;
    }
    boolean residual(Building b){
        Source s=best.get(b);
        return b.timeScale()>1&&(s==null||!s.running||b.timeScale()>s.boost+.001f);
    }
    boolean waiting(Building b){
        Source s=best.get(b);
        return b.timeScale()<=1&&s!=null&&s.running&&s.boost>1;
    }
    private int nativeTier(float scale){
        if(scale<=1)return 0;
        if(scale>=normal-.001f&&scale<=normal+.001f)return 1;
        if(scale>=phase-.001f&&scale<=phase+.001f)return 2;
        if(scale>=dome-.001f&&scale<=dome+.001f)return 3;
        return -1;
    }
    // Preserve vanilla anchors, spread all other observed speeds over five swatches.
    int tier(float scale){
        int tier=nativeTier(scale);
        if(tier>=0)return tier;
        return high<=low?6:4+Math.max(0,Math.min(4,Math.round(4*(scale-low)/(high-low))));
    }
    void clear(){sources.clear();best.clear();repairs.clear();low=Float.POSITIVE_INFINITY;high=0;total=gaps=pending=0;}
    // Between team summaries, revisit only projector groups that can reach visible footprints.
    void local(Team team,boolean heal,Rect view){
        sources.clear();best.clear();repairs.clear();
        var data=team.data();if(data.buildingTree==null)return;
        for(var group:data.buildingTypes){
            var block=group.key;
            float range;
            if(!heal&&block instanceof OverdriveProjector p)range=p.range+Math.max(0,p.phaseRangeBoost);
            else if(heal&&block instanceof MendProjector p)range=p.range+Math.max(0,p.phaseRangeBoost);
            else if(heal&&block instanceof RegenProjector p)range=p.range*tilesize/2f;
            else continue;
            float reach=range+mindustry.Vars.maxBlockSize*tilesize;
            for(int i=0;i<group.value.size;i++){
                Building b=group.value.get(i);
                if(b.team==team&&view.overlaps(b.x-reach,b.y-reach,reach*2,reach*2))index(b,heal);
            }
        }
    }
    private void index(Building b,boolean heal){
        Source s=describe(b,heal);if(s==null)return;
        sources.put(b,s);
        float rate=heal?RepairRates.live(b):0;
        // BlockIndexer.eachBlock: strict footprint intersection, then circular distance.
        bounds.setCentered(b.x,b.y,s.radius*2);
        b.team.data().buildingTree.intersect(bounds,t->{
            if(t.team!=b.team||!eligible(t,heal)||(!s.square()&&!t.within(b.x,b.y,s.radius+t.hitSize()/2)))return;
            if(rate>0)repairs.add(t,s.square(),rate);
            Source old=best.get(t);
            if(old==null||s.running&&(!old.running||s.boost>old.boost))best.put(t,s);
        });
    }
    void refresh(Team team,boolean heal){
        clear();var data=team.data();
        var p=(OverdriveProjector)Blocks.overdriveProjector;
        normal=p.speedBoost;phase=normal+p.speedBoostPhase;
        dome=((OverdriveProjector)Blocks.overdriveDome).speedBoost;
        if(data.buildingTree==null)return;
        for(int i=0;i<data.buildings.size;i++){
            Building b=data.buildings.get(i);
            if(b.team!=team)continue;
            index(b,heal);
            if(!eligible(b,heal))continue;
            if(heal){if(b.damaged())total++;}
            else{
                total++;float scale=b.timeScale();int tier=nativeTier(scale);
                if(tier==0)gaps++;
                if(tier<0){low=Math.min(low,scale);high=Math.max(high,scale);}
            }
        }
        if(heal){
            gaps=total;
            for(var b:best.keySet())if(healing(b))gaps--;
        }else{
            for(var b:best.keySet())if(waiting(b)){gaps--;pending++;}
        }
    }
}
