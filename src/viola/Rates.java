package viola;

import arc.math.geom.Geometry;
import arc.math.geom.Point2;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.ctype.UnlockableContent;
import mindustry.gen.Building;
import mindustry.type.Item;
import mindustry.type.Liquid;
import mindustry.world.Block;
import mindustry.world.Tile;
import mindustry.world.blocks.production.*;
import mindustry.world.meta.Attribute;

/** Production per game second (60 ticks), following vanilla 160.8 updateTile methods.
 * Actual is instantaneous production progress, not a count of exported resources. */
public class Rates implements Flow.Provider {
    @Override public boolean supports(Block block){
        // BurstDrill extends Drill; Fracker extends SolidPump, which extends Pump.
        return block instanceof Drill || block instanceof BeamDrill || block instanceof WallCrafter
            || block instanceof Pump || block instanceof AttributeCrafter c &&
            (c == Blocks.cultivator || c.attribute == Attribute.spores);
    }

    @Override public void sample(Flow.Site s, List<Flow.Line> out){
        if(s.block instanceof Drill d) drill(s, out, d);
        else if(s.block instanceof BeamDrill d) beam(s, out, d);
        else if(s.block instanceof WallCrafter w) wall(s, out, w);
        else if(s.block instanceof SolidPump p) solid(s, out, p);
        else if(s.block instanceof Pump p) pump(s, out, p);
        else if(s.block instanceof AttributeCrafter c && supports(c)) spores(s, out, c);
    }

    private static boolean running(Building b){
        return b != null && b.enabled && b.efficiency > 0f;
    }

    private static void add(Flow.Site s, List<Flow.Line> out, UnlockableContent resource,
                            float rate, float multiplier, float actual, boolean supplied){
        if(resource == null || !(rate > 0f) || !Float.isFinite(rate)) return;
        float normal = rate * s.boost;
        out.add(new Flow.Line(resource, false, normal, normal * multiplier,
            running(s.live) && Float.isFinite(actual) ? Math.max(0f, actual) : 0f, supplied));
    }

    private static boolean optional(Block b){
        // Without optional consumers optionalEfficiency can still equal efficiency.
        return b.optionalConsumers != null && b.optionalConsumers.length > 0;
    }

    // Optional efficiency drops to zero when blocked or unpowered. A stored booster
    // still represents a connected supply for the expected rate in that case.
    private static boolean fed(Building live){
        if(live == null) return false;
        if(running(live) && live.optionalEfficiency > 0f) return true;
        if(live.liquids != null && optional(live.block)) for(var consumer : live.block.optionalConsumers){
            if(consumer instanceof mindustry.world.consumers.ConsumeLiquid liquid && live.liquids.get(liquid.liquid) > .0001f) return true;
        }
        return false;
    }

    private static void drill(Flow.Site s, List<Flow.Line> out, Drill d){
        var live = s.live instanceof Drill.DrillBuild b ? b : null;
        Item ore = null;
        int count = 0;
        if(live != null){
            ore = live.dominantItem;
            count = live.dominantItems;
        }else{
            Map<Item, Integer> counts = new LinkedHashMap<>();
            for(int i = 0; i < d.size; i++) for(int j = 0; j < d.size; j++){
                Tile t = Vars.world.tile(s.left() + i, s.bottom() + j);
                if(d.canMine(t)) counts.merge(d.getDrop(t), 1, Integer::sum);
            }
            // Drill.countOre takes the last entry sorted by priority, frequency, then ID.
            for(var entry : counts.entrySet()){
                Item item = entry.getKey();
                int n = entry.getValue();
                if(ore == null || (ore.lowPriority != item.lowPriority ? ore.lowPriority :
                    n > count || n == count && item.id > ore.id)){
                    ore = item;
                    count = n;
                }
            }
        }
        if(ore == null) return;
        // Drill warmup tends to the boosted speed; BurstDrill advances without warmup.
        float boost = optional(d) ? d.liquidBoostIntensity : 1f;
        if(!(d instanceof BurstDrill)) boost *= boost;
        add(s, out, ore, 60f * count / d.getDrillTime(ore), boost,
            live == null ? 0f : live.lastDrillSpeed * 60f * live.timeScale(),
            boost > 1f && fed(live));
    }

    private static void beam(Flow.Site s, List<Flow.Line> out, BeamDrill d){
        var live = s.live instanceof BeamDrill.BeamDrillBuild b ? b : null;
        Map<Item, Integer> counts = new LinkedHashMap<>();
        Point2 start = new Point2();
        int rot = s.rotation & 3;
        for(int i = 0; i < d.size; i++){
            d.nearbySide(s.x, s.y, rot, i, start);
            for(int j = 0; j < d.range; j++){
                Tile t = Vars.world.tile(start.x + Geometry.d4x(rot) * j, start.y + Geometry.d4y(rot) * j);
                if(t == null || !t.solid()) continue;
                Item item = t.wallDrop();
                if(item != null && item.hardness <= d.tier && (d.blockedItems == null || !d.blockedItems.contains(item)))
                    counts.merge(item, 1, Integer::sum);
                break; // Even an unmineable solid tile blocks this laser.
            }
        }
        if(counts.isEmpty()) return;
        // Mixed beams share one cycle (lastItem=null). lastDrillSpeed already includes timeScale.
        float ticks = d.getDrillTime(counts.size() == 1 ? counts.keySet().iterator().next() : null);
        float boost = optional(d) ? d.optionalBoostIntensity : 1f;
        float actual = live != null && live.facingAmount > 0 ? 60f * live.lastDrillSpeed / live.facingAmount : 0f;
        for(var entry : counts.entrySet()){
            int n = entry.getValue();
            add(s, out, entry.getKey(), 60f * n / ticks, boost, actual * n,
                boost > 1f && fed(live));
        }
    }

    private static void wall(Flow.Site s, List<Flow.Line> out, WallCrafter w){
        var live = s.live instanceof WallCrafter.WallCrafterBuild b ? b : null;
        Point2 side = new Point2();
        float sum = 0f;
        for(int i = 0; i < w.size; i++){
            w.nearbySide(s.x, s.y, s.rotation & 3, i, side);
            Tile t = Vars.world.tile(side.x, side.y);
            if(t != null && t.solid()) sum += t.block().attributes.get(w.attribute);
        }
        float boost = (w.hasLiquidBooster ? w.liquidBoostIntensity : 1f)
            * (w.itemConsumer != null ? w.itemBoostIntensity : 1f);
        float active = (w.hasLiquidBooster && fed(live) ? w.liquidBoostIntensity : 1f)
            * (live != null && w.itemConsumer != null && w.itemConsumer.efficiency(live) > 0f ? w.itemBoostIntensity : 1f);
        boolean supplied = active > 1f && active == boost;
        // Keep partial supply as baseline, and show the remaining potential separately.
        float base = supplied ? 1f : active;
        add(s, out, w.output, 60f * sum / w.drillTime * base, boost / base,
            live == null ? 0f : 60f * live.lastEfficiency / w.drillTime, supplied);
    }

    private static void pump(Flow.Site s, List<Flow.Line> out, Pump p){
        var live = s.live instanceof Pump.PumpBuild b ? b : null;
        Liquid liquid = null;
        float amount = 0f;
        if(live != null){
            liquid = live.liquidDrop;
            amount = live.amount;
        }else{
            for(int i = 0; i < p.size; i++) for(int j = 0; j < p.size; j++){
                Tile t = Vars.world.tile(s.left() + i, s.bottom() + j);
                if(t == null || t.floor().liquidDrop == null) continue;
                if(liquid != null && liquid != t.floor().liquidDrop) return; // invalid placement
                liquid = t.floor().liquidDrop;
                amount += t.floor().liquidMultiplier;
            }
        }
        float rate = 60f * p.pumpAmount * amount;
        // Pump has no lastPump field; estimate from effective delta (before tank clipping).
        add(s, out, liquid, rate, 1f, live == null ? 0f : rate * live.efficiency * live.timeScale(), false);
    }

    private static void solid(Flow.Site s, List<Flow.Line> out, SolidPump p){
        var live = s.live instanceof SolidPump.SolidPumpBuild b ? b : null;
        float terrain;
        if(live != null){
            terrain = live.validTiles + live.boost;
        }else{
            int valid = 0;
            for(int i = 0; i < p.size; i++) for(int j = 0; j < p.size; j++){
                Tile t = Vars.world.tile(s.left() + i, s.bottom() + j);
                if(t != null && !t.floor().isLiquid) valid++;
            }
            terrain = (valid * p.baseEfficiency + p.sumAttribute(p.attribute, s.x, s.y)) / (p.size * p.size);
        }
        if(p.attribute != null){s.terrain=Math.max(0,terrain);terrain += p.attribute.env();}
        // Fracker uses the same pump step. lastPump is clipped volume / scaled delta.
        add(s, out, p.result, 60f * p.pumpAmount * terrain, 1f,
            live == null ? 0f : live.lastPump * 60f * live.timeScale(), false);
    }

    private static void spores(Flow.Site s, List<Flow.Line> out, AttributeCrafter c){
        var live = s.live instanceof AttributeCrafter.AttributeCrafterBuild b ? b : null;
        float sum = live == null ? c.sumAttribute(c.attribute, s.x, s.y) : live.attrsum;
        float base = c.baseEfficiency + c.attribute.env();
        float speed = base + Math.min(c.maxBoost, c.boostScale * sum);
        float yield = c.outputScale > 0f ? base + Math.min(c.maxBoost, c.outputScale * sum) : 1f;
        float work = running(live) ? live.efficiency * live.timeScale() * live.efficiencyMultiplier() : 0f;
        if(c.scaleLiquidConsumption) speed *= speed; // efficiencyScale also scales progress
        if(c.outputItems != null) for(var stack : c.outputItems){
            float rate = 60f * stack.amount * yield / c.craftTime;
            add(s, out, stack.item, rate * speed, 1f, rate * work, false);
        }
        if(c.outputLiquids != null) for(var stack : c.outputLiquids){
            float rate = 60f * stack.amount;
            add(s, out, stack.liquid, rate * speed, 1f, rate * work, false);
        }
    }
}
