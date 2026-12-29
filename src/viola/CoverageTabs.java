package viola;

import arc.util.Reflect;
import arc.struct.Seq;
import mindustry.entities.units.BuildPlan;
import mindustry.type.Category;
import mindustry.ui.fragments.PlacementFragment;
import mindustry.world.Block;
import mindustry.world.blocks.defense.*;
import mindustry.world.blocks.defense.turrets.BaseTurret;
import static mindustry.Vars.*;

/** Re-evaluate on opening and while visible: research and build rules can change mid-map. */
record CoverageTabs(boolean speed,boolean radar,boolean repair){
    enum Page {
        SPEED,RADAR,REPAIR,TURRETS;
        boolean projector(){return this==SPEED||this==REPAIR;}
        String label(){return switch(this){
            case SPEED -> Lang.t("超速","Overdrive");
            case RADAR -> Lang.t("雷达","Radar");
            case REPAIR -> Lang.t("建筑治疗","Repair buildings");
            case TURRETS -> Lang.t("炮塔","Turrets");
        };}
    }
    private static boolean available(Block b){
        if(!b.isPlaceable())return false;
        // The package-private menu predicate also respects X's all-unlocked setting.
        if(ui!=null&&ui.hudfrag!=null&&ui.hudfrag.blockfrag!=null)try{
            return Reflect.invoke(PlacementFragment.class,ui.hudfrag.blockfrag,"unlocked",new Object[]{b},Block.class);
        }catch(RuntimeException ignored){ /* other clients: vanilla predicate below */ }
        return b.placeablePlayer&&b.environmentBuildable()&&b.unlockedNowHost();
    }
    static CoverageTabs current(){
        boolean speed=false,radar=false,repair=false;
        for(Block b:content.blocks()){
            if(b instanceof Radar){if(!radar&&available(b))radar=true;}
            else if(CoverageMode.kind(b)==1){if(!speed&&available(b))speed=true;}
            else if(CoverageMode.kind(b)==2&&!repair&&available(b))repair=true;
            if(speed&&radar&&repair)break;
        }
        return new CoverageTabs(speed,radar,repair);
    }
    boolean enabled(Page page){return switch(page){case SPEED -> speed;case RADAR -> radar;case REPAIR -> repair;case TURRETS -> true;};}
    Page first(){return speed?Page.SPEED:radar?Page.RADAR:repair?Page.REPAIR:Page.TURRETS;}
    java.util.List<Page> order(){
        var pages=new java.util.ArrayList<Page>(4);
        if(speed)pages.add(Page.SPEED);
        if(radar)pages.add(Page.RADAR);
        if(repair)pages.add(Page.REPAIR);
        pages.add(Page.TURRETS);
        return pages;
    }

    private Page construction(Block b){
        if(b==null)return null;
        if(b instanceof Radar)return radar?Page.RADAR:null;
        int kind=CoverageMode.kind(b);
        if(kind==1)return speed?Page.SPEED:null;
        if(repair&&(kind==2||b instanceof Wall||b instanceof BaseTurret||b instanceof ForceProjector
            ||b.category==Category.defense||b.category==Category.turret))return Page.REPAIR;
        return null;
    }
    // A mixed schematic follows tab order, independent of rotation and plan order.
    Page construction(Block block,Seq<BuildPlan> plans){
        Page best=construction(block);
        if(best!=null)return best;
        for(int i=0;i<plans.size;i++){
            var plan=plans.get(i);
            if(plan.breaking)continue;
            Page candidate=construction(plan.block);
            if(candidate==Page.SPEED)return candidate;
            if(candidate!=null&&(best==null||candidate.ordinal()<best.ordinal()))best=candidate;
        }
        return best;
    }
}
