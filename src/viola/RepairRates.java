package viola;

import arc.math.Mathf;
import arc.struct.ObjectFloatMap;
import mindustry.gen.Building;
import mindustry.world.Block;
import mindustry.world.blocks.defense.*;
import mindustry.world.blocks.defense.MendProjector.MendBuild;

/** Percent of max health per game second if damaged. Never sample HP deltas or write to the world. */
final class RepairRates {
    private final ObjectFloatMap<Building> circles=new ObjectFloatMap<>(),squares=new ObjectFloatMap<>();
    void clear(){circles.clear();squares.clear();}

    static float rate(Block block,float enhancement){
        if(block instanceof MendProjector p)return (p.healPercent+p.phaseBoost*enhancement)*60f/p.reload;
        if(block instanceof RegenProjector p)return p.healPercent*Mathf.lerp(1f,p.optionalMultiplier,enhancement)*60f;
        return 0;
    }
    static float live(Building b){
        if(!b.enabled||b.efficiency<=0||b.isHealSuppressed())return 0;
        // Mend charges by heat * delta(), then multiplies pulse size by efficiency once.
        // Regen uses edelta() directly; its visual warmup has no effect on healing.
        float speed=b.efficiency*b.timeScale();
        return b instanceof MendBuild m?rate(b.block,m.phaseHeat)*speed*m.heat:rate(b.block,b.optionalEfficiency)*speed;
    }
    void add(Building target,boolean square,float rate){
        if(!square)circles.increment(target,0,rate);
        else if(rate>squares.get(target,0))squares.put(target,rate);
    }
    float get(Building target){
        // Regen's shared mendMap uses block.health, not the entity's maxHealth().
        float square=squares.get(target,0);
        if(square>0&&target.maxHealth()>0){
            square=target.damaged()&&target.health>=target.block.health?0:square*target.block.health/target.maxHealth();
        }
        return circles.get(target,0)+square;
    }
}
