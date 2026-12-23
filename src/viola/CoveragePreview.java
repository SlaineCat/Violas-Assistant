package viola;

import arc.Core;
import arc.func.Boolf;
import arc.math.geom.*;
import arc.struct.IntMap;
import java.util.IdentityHashMap;
import mindustry.core.World;
import mindustry.entities.units.BuildPlan;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.world.Build;
import mindustry.world.blocks.defense.OverdriveProjector;
import static mindustry.Vars.*;

/** One render frame, never a live source. Assume required inputs, not optional fabric. */
final class CoveragePreview {
    final IdentityHashMap<Building,OverdriveProjector> hits=new IdentityHashMap<>();
    final IntMap<OverdriveProjector> plans=new IntMap<>();
    private final Rect bounds=new Rect();
    private final BuildPlan cursor=new BuildPlan();
    void clear(){hits.clear();plans.clear();}
    private final CoverageMap live;
    CoveragePreview(CoverageMap live){this.live=live;}
    // An existing stronger field between pulses is not a gain from the new plan.
    private float baseline(Building b){
        var source=live.best.get(b);
        return source!=null&&source.running()?Math.max(b.timeScale(),source.boost()):b.timeScale();
    }
    boolean improves(Building b){
        var p=hits.get(b);
        return p!=null&&p.speedBoost>baseline(b)+.001f;
    }
    float predicted(Building b){
        var p=hits.get(b);
        return p==null?b.timeScale():Math.max(baseline(b),p.speedBoost);
    }
    void collect(Team team,Rect view){
        clear();var in=control.input;
        Boolf<BuildPlan> queued=q->Build.validPlace(q.block,team,q.x,q.y,q.rotation);
        Boolf<BuildPlan> placing=q->in.validPlace(q.x,q.y,q.block,q.rotation,q);
        addAll(team,view,player.unit().plans(),queued);
        addAll(team,view,in.selectPlans,placing);
        addAll(team,view,in.linePlans,placing);
        if(!mobile&&in.block instanceof OverdriveProjector p&&!in.isBreaking()&&in.selectPlans.isEmpty()
            &&in.linePlans.isEmpty()&&!Core.scene.hasDialog()&&!Core.scene.hasMouse()){
            int x=World.toTile(Core.input.mouseWorldX()-p.offset),y=World.toTile(Core.input.mouseWorldY()-p.offset);
            add(team,view,cursor.set(x,y,in.rotation,p),placing);
        }
    }
    void addAll(Team team,Rect view,Iterable<BuildPlan> batch,Boolf<BuildPlan> valid){
        for(var q:batch)add(team,view,q,valid);
    }
    void add(Team team,Rect view,BuildPlan q,Boolf<BuildPlan> valid){
        if(q.breaking||!(q.block instanceof OverdriveProjector p)||p.speedBoost<=1)return;
        float x=q.drawx(),y=q.drawy(),reach=p.range+maxBlockSize*tilesize;
        int pos=Point2.pack(q.x,q.y);
        if(!view.overlaps(x-reach,y-reach,2*reach,2*reach)||plans.containsKey(pos)||!valid.get(q))return;
        plans.put(pos,p);
        bounds.setCentered(x,y,2*p.range);
        team.data().buildingTree.intersect(bounds,b->{
            if(b.team!=team||!CoverageMap.eligible(b,false)||!b.within(x,y,p.range+b.hitSize()/2))return;
            var old=hits.get(b);
            if(old==null||old.speedBoost<p.speedBoost)hits.put(b,p);
        });
    }
}
