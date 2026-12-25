package viola;

import arc.util.Reflect;
import mindustry.ui.fragments.PlacementFragment;
import mindustry.world.Block;
import mindustry.world.blocks.defense.Radar;
import static mindustry.Vars.*;

/** Re-evaluate on opening and while visible: research and build rules can change mid-map. */
record CoverageTabs(boolean speed,boolean radar,boolean repair){
    enum Page {
        SPEED,RADAR,REPAIR;
        String label(){return switch(this){
            case SPEED -> Lang.t("超速","Overdrive");
            case RADAR -> Lang.t("雷达","Radar");
            case REPAIR -> Lang.t("建筑治疗","Repair buildings");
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
    boolean enabled(Page page){return switch(page){case SPEED -> speed;case RADAR -> radar;case REPAIR -> repair;};}
    Page first(){return speed?Page.SPEED:radar?Page.RADAR:repair?Page.REPAIR:null;}
    java.util.List<Page> order(){
        var pages=new java.util.ArrayList<Page>(3);
        if(speed)pages.add(Page.SPEED);
        if(radar)pages.add(Page.RADAR);
        pages.add(Page.REPAIR);
        if(!speed)pages.add(Page.SPEED);
        return pages;
    }
}
