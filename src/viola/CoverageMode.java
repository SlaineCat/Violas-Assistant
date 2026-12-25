package viola;

import mindustry.content.*;
import mindustry.world.Block;
import mindustry.world.blocks.defense.*;
import static mindustry.Vars.tilesize;

/** Drawing assumptions only; never change inventories, real efficiency or phase heat. */
final class CoverageMode {
    static int kind(Block b){
        return b instanceof OverdriveProjector?1:b instanceof MendProjector||b instanceof RegenProjector?2:0;
    }
    boolean phase,silicon,enhanced=true;
    void reset(){enhanced=true;phase=silicon=false;}
    void unlocks(){
        // Same test as Objectives.Produce, not unlockedNow (sandbox / X all-unlocked).
        phase=Items.phaseFabric.unlockedHost();silicon=Items.silicon.unlockedHost();
    }
    boolean canSwitch(boolean heal){return phase||heal&&silicon;}
    boolean boost(Block p){
        if(!enhanced)return false;
        if(p==Blocks.mender)return silicon;
        return phase&&(p==Blocks.mendProjector||p==Blocks.regenProjector||p==Blocks.overdriveProjector);
    }
    float radius(Block b){
        if(b instanceof OverdriveProjector p)return p.range+(boost(p)?p.phaseRangeBoost:0);
        if(b instanceof MendProjector p)return p.range+(boost(p)?p.phaseRangeBoost:0);
        if(b instanceof Radar p)return p.fogRadius*(float)tilesize;
        if(b instanceof RegenProjector p)return p.range*tilesize/2f;
        return 0;
    }
    float speed(OverdriveProjector p){return p.speedBoost+(boost(p)?p.speedBoostPhase:0);}
}
