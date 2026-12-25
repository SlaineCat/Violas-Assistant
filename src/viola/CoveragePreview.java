package viola;

import arc.Core;
import arc.func.Boolf;
import arc.math.geom.*;
import arc.struct.*;
import java.util.IdentityHashMap;
import mindustry.core.World;
import mindustry.entities.units.BuildPlan;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.world.*;
import mindustry.world.blocks.ConstructBlock;
import mindustry.world.blocks.ConstructBlock.ConstructBuild;
import mindustry.world.blocks.defense.*;
import static mindustry.Vars.*;

/** Per-frame planning layer. Placement is an estimate of reach, not evidence of a live pulse. */
final class CoveragePreview {
    final IdentityHashMap<Building,OverdriveProjector> hits=new IdentityHashMap<>();
    final IntMap<Block> plans=new IntMap<>(),targets=new IntMap<>();
    final CoverageMode mode=new CoverageMode();
    private final Rect bounds=new Rect();
    private final BuildPlan cursor=new BuildPlan();
    private final CoverageMap live;
    private final RepairRates repairs=new RepairRates();
    final IntFloatMap ghostRates=new IntFloatMap();
    private boolean heal,radar;
    CoveragePreview(CoverageMap live){this.live=live;}
    void clear(){hits.clear();plans.clear();targets.clear();repairs.clear();ghostRates.clear();}
    void begin(boolean healing){clear();heal=healing;radar=false;}
    float repair(Building b){return repairs.get(b);}
    boolean improvesRepair(Building b){return repair(b)>live.repair(b)+.001f;}
    boolean improves(Building b){return predicted(b)>b.timeScale()+.001f;}
    float predicted(Building b){
        var p=hits.get(b);
        return p==null?b.timeScale():Math.max(b.timeScale(),mode.speed(p));
    }
    static float x(int pos,Block b){return Point2.x(pos)*tilesize+b.offset;}
    static float y(int pos,Block b){return Point2.y(pos)*tilesize+b.offset;}
    static boolean covers(float dx,float dy,float half,float radius,boolean square){
        float reach=radius+half;
        return Math.abs(dx)<reach&&Math.abs(dy)<reach&&(square||dx*dx+dy*dy<reach*reach);
    }
    // Ghosts are not indexed by BlockIndexer. Test them against both committed and future fields.
    float predicted(int pos,Block block){
        float tx=x(pos,block),ty=y(pos,block),half=block.size*tilesize/2f,best=heal?0:1,sum=0;
        for(var s:live.sources.values()){
            var b=s.owner();
            if(!covers(tx-b.x,ty-b.y,half,mode.radius(b.block),s.square()))continue;
            if(b.block instanceof MendProjector)sum+=capacity(b.block)*b.timeScale();
            else best=Math.max(best,capacity(b.block)*(heal?b.timeScale():1));
        }
        for(var plan:plans){
            Block b=plan.value;
            if(!covers(tx-x(plan.key,b),ty-y(plan.key,b),half,mode.radius(b),b instanceof RegenProjector))continue;
            if(b instanceof MendProjector)sum+=capacity(b);
            else best=Math.max(best,capacity(b));
        }
        return best+sum;
    }
    private float capacity(Block b){
        return b instanceof OverdriveProjector p?mode.speed(p):RepairRates.rate(b,mode.boost(b)?1:0);
    }
    void collect(Team team,Rect view,boolean healing){
        begin(healing);collectPlans(team,view);includeLive(team,view);
    }
    void beginRadar(){begin(false);radar=true;}
    void collectRadar(Team team,Rect view){beginRadar();collectPlans(team,view);}
    private void collectPlans(Team team,Rect view){
        var in=control.input;
        // Include started construction even after the player has dropped the queue or changed unit.
        for(var group:team.data().buildingTypes)if(group.key instanceof ConstructBlock){
            for(var building:group.value)if(building instanceof ConstructBuild c&&c.team==team)construction(team,view,c);
        }
        Boolf<BuildPlan> queued=q->Build.validPlace(q.block,team,q.x,q.y,q.rotation);
        Boolf<BuildPlan> placing=q->in.validPlace(q.x,q.y,q.block,q.rotation,q);
        addAll(team,view,player.unit().plans(),queued);
        addAll(team,view,in.selectPlans,placing);
        addAll(team,view,in.linePlans,placing);
        if(!mobile&&in.block!=null&&!in.isBreaking()&&in.selectPlans.isEmpty()&&in.linePlans.isEmpty()
            &&!Core.scene.hasDialog()&&!Core.scene.hasMouse()){
            var b=in.block;int x=World.toTile(Core.input.mouseWorldX()-b.offset),y=World.toTile(Core.input.mouseWorldY()-b.offset);
            add(team,view,cursor.set(x,y,in.rotation,b),placing);
        }
    }
    void includeLive(Team team,Rect view){
        for(var s:live.sources.values()){
            var b=s.owner();float reach=mode.radius(b.block)+maxBlockSize*tilesize;
            if(view.overlaps(b.x-reach,b.y-reach,2*reach,2*reach))project(team,b.block,b.x,b.y,b.timeScale());
        }
        if(heal){
            // Projectors are targets too. Iterate keys separately from predicted()'s plan entries.
            for(var target:targets)ghostRates.put(target.key,predicted(target.key,target.value));
            var keys=plans.keys();
            while(keys.hasNext){int pos=keys.next();ghostRates.put(pos,predicted(pos,plans.get(pos)));}
        }
    }
    void construction(Team team,Rect view,ConstructBuild c){
        if(c.activeDeconstruct||c.current==null||!c.wasConstructing&&c.previous==c.current)return;
        add(team,view,cursor.set(c.tileX(),c.tileY(),c.rotation,c.current),q->true);
    }
    void addAll(Team team,Rect view,Iterable<BuildPlan> batch,Boolf<BuildPlan> valid){
        for(var q:batch)add(team,view,q,valid);
    }
    void add(Team team,Rect view,BuildPlan q,Boolf<BuildPlan> valid){
        Block b=q.block;
        if(q.breaking||b==null||b.privileged)return;
        if(radar&&!(b instanceof Radar))return;
        boolean source=radar||CoverageMode.kind(b)==(heal?2:1);
        if(!source&&(!heal&&!b.canOverdrive))return;
        float x=q.drawx(),y=q.drawy(),reach=source?mode.radius(b)+maxBlockSize*tilesize:b.size*tilesize/2f;
        int pos=Point2.pack(q.x,q.y);
        if(!view.overlaps(x-reach,y-reach,2*reach,2*reach)||plans.containsKey(pos)||targets.containsKey(pos)||!valid.get(q))return;
        if(source){
            plans.put(pos,b);
            if(!radar)project(team,b,x,y,1);
        }else targets.put(pos,b);
    }
    private void project(Team team,Block source,float x,float y,float scale){
        float radius=mode.radius(source),rate=capacity(source)*scale;
        boolean square=source instanceof RegenProjector;
        bounds.setCentered(x,y,2*radius);
        team.data().buildingTree.intersect(bounds,b->{
            if(b.team!=team||!CoverageMap.eligible(b,heal)||(!square&&!b.within(x,y,radius+b.hitSize()/2)))return;
            if(heal){repairs.add(b,square,rate);return;}
            var p=(OverdriveProjector)source;
            var old=hits.get(b);
            if(old==null||mode.speed(old)<mode.speed(p))hits.put(b,p);
        });
    }
}
