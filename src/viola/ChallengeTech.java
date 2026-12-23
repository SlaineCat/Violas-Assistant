package viola;

import java.util.*;
import mindustry.content.*;
import mindustry.content.TechTree.TechNode;
import mindustry.ctype.UnlockableContent;
import mindustry.game.Objectives.*;
import mindustry.type.*;
import mindustry.world.Block;
import mindustry.world.blocks.power.ConsumeGenerator;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.storage.CoreBlock;
import mindustry.world.consumers.*;
import static mindustry.content.Blocks.*;
import static mindustry.content.Items.*;
import static mindustry.content.Liquids.*;

/** Campaign upper bound, not a snapshot of a player's tree. Never call Objective.complete(),
 * unlocked(), hasBase() or read SectorInfo: all of those depend on the active profile. */
final class ChallengeTech {
    record Result(Set<UnlockableContent> all, Set<UnlockableContent> available, Set<UnlockableContent> optional){}

    private final Sector target;
    private final Planet planet;
    private final List<TechNode> tree=new ArrayList<>();
    private final Set<UnlockableContent> all=new HashSet<>();
    private final Set<Sector> required=new HashSet<>();
    private final Set<String> requiredOre=new HashSet<>();

    static Result analyze(Sector target){return new ChallengeTech(target).solve();}

    private ChallengeTech(Sector target){
        this.target=target;
        planet=target.planet;
        if(planet!=Planets.serpulo && planet!=Planets.erekir || target.preset==null && !planet.allowLaunchToNumbered)
            throw new IllegalArgumentException("Not a vanilla campaign sector: "+planet+"/"+target.id);
        planet.techTree.each(n->{
            if(n.content.minfo.mod!=null)return;
            tree.add(n);
            if(!(n.content instanceof SectorPreset))all.add(n.content);
            if(n.content instanceof CoreBlock core)all.add(core.unitType);
        });
    }

    private static boolean numbered(Sector s){return s.preset==null || !s.preset.requireUnlock;}

    private Result solve(){
        // A named sector can require another branch through Research, not just through its parent.
        // The first size-4 Serpulo core needs silicon (sand in The Craters) before numbered launches.
        require(numbered(target)?SectorPresets.crateredBattleground:target.preset,new HashSet<>());
        var maximal=new Route(true).run();
        var optional=new HashSet<>(maximal);
        optional.removeAll(new Route(false).run());
        // Standalone saves have no campaign research UI. Grant just the target's direct
        // landing nodes after the closure; never use them to produce cargo or infer follow-ups.
        for(var node:tree)if(all.contains(node.content)&&node.objectives.contains(o->o instanceof OnSector on&&on.preset.sector==target)
            &&!node.objectives.contains(o->o instanceof SectorComplete done&&done.preset.sector==target)){
            maximal.add(node.content);optional.remove(node.content);
        }
        return new Result(Set.copyOf(all),Set.copyOf(maximal),Set.copyOf(optional));
    }

    private void require(UnlockableContent c,Set<UnlockableContent> seen){
        if(!seen.add(c))return;
        if(c instanceof SectorPreset s)required.add(s.sector);
        // Produce links point at the product itself. Follow unavoidable gated producers too:
        // e.g. Nuclear Production Complex requires plastanium, hence Windswept Islands;
        // Mycelial Bastion requires an exponential reconstructor, hence Impact 0078.
        if(planet==Planets.serpulo){
            // e.g. Extraction Outpost needs mined thorium but need not visit Tar Fields.
            if(c==titanium || c==thorium)requiredOre.add(c.name);
            if(c==plastanium)require(plastaniumCompressor,seen);
            if(c==phaseFabric)require(phaseWeaver,seen);
            if(c==surgeAlloy)require(surgeSmelter,seen);
            if(c==sporePod)require(cultivator,seen);
            if(c==blastCompound)require(blastMixer,seen);
        }
        for(var node:c.techNodes)if(node.rootNode==planet.techTree){
            for(var stack:node.requirements)if(stack.amount>0)require(stack.item,seen);
            if(node.parent!=null)require(node.parent.content,seen);
            for(var goal:node.objectives){
                if(goal instanceof Research r)require(r.content,seen);
                if(goal instanceof SectorComplete r)require(r.preset,seen);
                if(goal instanceof OnSector r)require(r.preset,seen);
            }
        }
    }

    /** Stop at launch: prior sectors may supply research, the target itself never does. */
    private final class Route {
        final boolean detours;
        final Set<Sector> captured=new HashSet<>();
        final ArrayDeque<Sector> frontier=new ArrayDeque<>();
        final Set<String> deposits=new HashSet<>();
        final Set<UnlockableContent> known=new HashSet<>();

        Route(boolean detours){this.detours=detours;}

        Set<UnlockableContent> run(){
            // Always-visible sand and water are not a supply: Frozen Forest has no sand.
            for(var n:tree)if(n.content.alwaysUnlocked && n.content instanceof Block)known.add(n.content);
            for(var c:planet.unlockedOnLand)if(all.contains(c))known.add(c);
            expand();
            assert numbered(target)?known.contains(coreFoundation):ready(target.preset.techNode) || target.preset.alwaysUnlocked
                : "Incomplete prerequisite route: "+target.preset+" detours="+detours;
            // Always-visible resources are selectable, but do not imply production on an earlier map.
            for(var c:all)if(c.alwaysUnlocked)known.add(c);
            known.retainAll(all);
            return known;
        }

        void expand(){
            int previous;
            do{
                previous=known.size()+captured.size();
                for(var n:tree){
                    if(n.content instanceof SectorPreset preset){
                        var s=preset.sector;
                        if(s!=target && !captured.contains(s) && (detours || required.contains(s))
                            && (preset.alwaysUnlocked || ready(n)))capture(s);
                    }else if(!known.contains(n.content) && !(n.content instanceof Item || n.content instanceof Liquid)
                        && ready(n))known.add(n.content);
                    if(n.content instanceof Block b && known.contains(b))produce(b);
                }
                if(planet.allowLaunchToNumbered && known.contains(coreFoundation))expandNumbered();
            }while(previous!=known.size()+captured.size());
        }

        void capture(Sector s){
            captured.add(s);
            frontier.add(s);
            var resources=ChallengeIndex.resources(s);
            if(detours || !numbered(s))deposits.addAll(resources);
            else for(var ore:requiredOre)if(resources.contains(ore))deposits.add(ore);
        }

        // SerpuloPlanetGenerator.allowNumberedLaunch: safe adjacent base with a size >= 4 core.
        // Use immutable topology, not Sector.near()'s shared scratch sequence.
        void expandNumbered(){
            while(!frontier.isEmpty())for(var tile:frontier.remove().tile.tiles){
                var s=planet.getSector(tile);
                if(s!=target && numbered(s) && !captured.contains(s))capture(s);
            }
        }

        boolean ready(TechNode n){
            if(n.parent!=null && !has(n.parent.content))return false;
            if(!hasItems(n.requirements))return false;
            for(var goal:n.objectives){
                if(goal instanceof Research r){if(!has(r.content))return false;}
                else if(goal instanceof Produce r){if(!known.contains(r.content))return false;}
                else if(goal instanceof OnPlanet r){if(r.planet!=planet)return false;}
                else if(goal instanceof OnSector r){if(!has(r.preset))return false;}
                else if(goal instanceof SectorComplete r){if(!captured.contains(r.preset.sector))return false;}
                else return false;
            }
            return true;
        }

        boolean has(UnlockableContent c){
            return c instanceof SectorPreset s?captured.contains(s.sector):known.contains(c);
        }

        boolean hasItems(ItemStack[] stacks){
            for(var stack:stacks)if(stack.amount>0 && !known.contains(stack.item))return false;
            return true;
        }

        // One producible unit suffices. Ignore rates, transport, space, optional boosts and combat.
        // Produce nodes are discovery markers, not recipes: their parents only group them in the UI.
        void produce(Block b){
            if(b instanceof CoreBlock core)known.add(core.unitType);
            if(b==coreShard)mine(copper,lead);
            if(b==coreBastion)mine(beryllium,graphite);
            if(b==mechanicalDrill)mine(copper,lead,scrap,coal,Items.sand);
            if(b==pneumaticDrill)mine(titanium);
            if(b==laserDrill || b==largePlasmaBore)mine(thorium);
            if(b==plasmaBore)mine(beryllium,graphite);
            if(b==impactDrill)mine(tungsten);
            if(b==mechanicalPump)mine(Liquids.water,oil,Liquids.cryofluid);
            if(b==reinforcedPump)mine(Liquids.slag,arkycite);
            if(!(b instanceof GenericCrafter || b instanceof Separator || b instanceof SolidPump ||
                 b instanceof ConsumeGenerator || b instanceof WallCrafter))return;
            if(!hasItems(b.requirements))return;
            for(var input:b.nonOptionalConsumers){
                if(input instanceof ConsumeItems items && !hasItems(items.items))return;
                if(input instanceof ConsumeLiquid liquid && !known.contains(liquid.liquid))return;
                if(input instanceof ConsumeLiquids liquids)for(var stack:liquids.liquids)if(!known.contains(stack.liquid))return;
            }
            if(b instanceof GenericCrafter crafter){
                if(crafter.outputItems!=null)for(var stack:crafter.outputItems)known.add(stack.item);
                if(crafter.outputLiquids!=null)for(var stack:crafter.outputLiquids)known.add(stack.liquid);
            }else if(b instanceof Separator separator){
                for(var stack:separator.results)known.add(stack.item);
            }else if(b instanceof SolidPump pump)known.add(pump.result);
            else if(b instanceof ConsumeGenerator generator && generator.outputLiquid!=null)known.add(generator.outputLiquid.liquid);
            else if(b instanceof WallCrafter wall)known.add(wall.output);
        }

        void mine(UnlockableContent... resources){
            for(var r:resources)if(deposits.contains(r.name))known.add(r);
        }
    }
}
