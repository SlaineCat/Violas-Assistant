package viola;

import arc.util.Time;
import java.util.List;
import mindustry.Vars;
import mindustry.ai.types.AssemblerAI;
import mindustry.content.Blocks;
import mindustry.ctype.UnlockableContent;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.type.*;
import mindustry.world.Block;
import mindustry.world.blocks.heat.*;
import mindustry.world.blocks.payloads.BlockProducer;
import mindustry.world.blocks.payloads.BuildPayload;
import mindustry.world.blocks.payloads.PayloadDeconstructor;
import mindustry.world.blocks.power.*;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.units.*;
import mindustry.world.consumers.*;
import mindustry.world.meta.Attribute;
import static viola.Flow.*;

/** Per-game-second throughput for the stock production APIs. Never runs updateTile,
 * consumes inventory, rolls separator RNG or creates a fake building. */
public class Factories implements Provider {
    private static final Rates harvesters=new Rates();
    @Override public boolean supports(Block b){
        return (b instanceof GenericCrafter && !harvesters.supports(b)) || b instanceof Separator
            || b instanceof PowerGenerator || b instanceof BlockProducer || b instanceof UnitFactory
            || b instanceof Reconstructor || b instanceof UnitAssembler || b instanceof PayloadDeconstructor;
    }
    private static float positive(float value){return Float.isFinite(value)&&value>0?value:0;}
    private static float ratio(float n,float d){return d>0?positive(n/d):0;}
    private static float active(Site s){return s.live!=null&&s.live.enabled?positive(s.live.efficiency*s.live.timeScale()):0;}
    private static Team team(Site s){return s.live!=null?s.live.team:Vars.player!=null?Vars.player.team():Vars.state.rules.defaultTeam;}
    private static void line(List<Line> out,UnlockableContent resource,boolean input,float normal,float actual){
        if(resource==null||positive(normal)==0)return;
        out.add(new Line(resource,input,normal,normal,positive(actual),false));
    }
    private static float attr(Site s,AttributeCrafter c,boolean yield){
        if(yield&&c.outputScale<=0)return 1;
        float sum=s.live instanceof AttributeCrafter.AttributeCrafterBuild live?live.attrsum:c.sumAttribute(c.attribute,s.x,s.y);
        return positive(c.baseEfficiency+c.attribute.env()+Math.min(c.maxBoost,(yield?c.outputScale:c.boostScale)*sum));
    }
    private static float speed(Site s){
        if(s.block instanceof AttributeCrafter c){
            float multiplier=attr(s,c,false);
            return multiplier*(c.scaleLiquidConsumption?multiplier:1);
        }
        return 1;
    }
    private static float craftActual(Site s){
        if(active(s)==0)return 0;
        // The game already folds overheat into efficiency; don't multiply it twice.
        if(s.live instanceof GenericCrafter.GenericCrafterBuild b&&Time.delta>0.00001f)
            return positive(b.getProgressIncrease(1f)/Time.delta);
        return active(s)*(s.block instanceof AttributeCrafter c?attr(s,c,false):1);
    }
    private static UnitFactory.UnitPlan unitPlan(Site s,UnitFactory b){
        int i=s.live instanceof UnitFactory.UnitFactoryBuild u?u.currentPlan:s.config instanceof Number n?n.intValue():-1;
        if(i>=0&&i<b.plans.size)return b.plans.get(i);
        if(s.config instanceof UnitType unit)for(var plan:b.plans)if(plan.unit==unit)return plan;
        return b.plans.size==1?b.plans.first():null;
    }
    private static UnitAssembler.AssemblerUnitPlan assemblerPlan(Site s,UnitAssembler b){
        if(b.plans.isEmpty())return null;
        return s.live instanceof UnitAssembler.UnitAssemblerBuild u?u.plan():b.plans.first();
    }
    private static Block payload(Site s){
        if(s.live instanceof BlockProducer.BlockProducerBuild b)return b.recipe();
        if(s.block instanceof SingleBlockProducer b)return b.result;
        return s.config instanceof Block b?b:null;
    }
    private static float cycle(Site s){
        Block b=s.block;
        if(b instanceof GenericCrafter c)return c.craftTime;
        if(b instanceof Separator c)return c.craftTime;
        if(b instanceof Fracker c)return c.itemUseTime;
        if(b instanceof Pump c)return c.consumeTime;
        if(b instanceof WallCrafter c)return c.boostItemUseTime;
        if(b instanceof ImpactReactor c)return c.itemDuration;
        if(b instanceof NuclearReactor c)return c.itemDuration;
        if(b instanceof ConsumeGenerator c){
            float factor=s.live instanceof ConsumeGenerator.ConsumeGeneratorBuild live?live.itemDurationMultiplier:1;
            if(c.filterItem!=null&&s.live!=null&&c.itemDurationMultipliers!=null){
                Item fuel=c.filterItem.getConsumed(s.live);
                if(fuel!=null)factor=c.itemDurationMultipliers.get(fuel,1f);
            }
            return c.itemDuration*factor;
        }
        if(b instanceof BlockProducer c){Block result=payload(s);return result==null?0:ratio(result.buildTime,c.buildSpeed);}
        if(b instanceof PayloadDeconstructor c&&s.live instanceof PayloadDeconstructor.PayloadDeconstructorBuild live&&live.deconstructing!=null)
            return ratio(live.deconstructing.buildTime(),c.deconstructSpeed);
        float ticks=0;
        if(b instanceof UnitFactory c){var plan=unitPlan(s,c);if(plan!=null)ticks=plan.time;}
        if(b instanceof UnitAssembler c){var plan=assemblerPlan(s,c);if(plan!=null)ticks=plan.time;}
        if(b instanceof Reconstructor c)ticks=c.constructTime;
        return ticks>0?ratio(ticks,Vars.state.rules.unitBuildSpeed(team(s))):0;
    }
    private static float generatorScale(Site s){
        if(s.block instanceof ThermalGenerator g){
            float sum=s.live instanceof ThermalGenerator.ThermalGeneratorBuild b?b.sum:g.sumAttribute(g.attribute,s.x,s.y);
            s.terrain=positive(sum*g.displayEfficiencyScale);
            return positive(sum+g.attribute.env());
        }
        if(s.block instanceof SolarGenerator){
            var r=Vars.state.rules;
            return positive(r.solarMultiplier*(Attribute.light.env()+(r.lighting?1-r.ambientLight.a:1)));
        }
        if(s.live instanceof ConsumeGenerator.ConsumeGeneratorBuild b&&b.efficiencyMultiplier>0)return b.efficiencyMultiplier;
        return 1;
    }
    @Override public void sample(Site s,List<Line> out){
        if(!supports(s.block))return;
        s.factory=true;
        float nominal=s.boost,actual=active(s);
        if(s.block instanceof GenericCrafter c){
            nominal*=speed(s);actual=craftActual(s);
            float yield=c instanceof AttributeCrafter a?attr(s,a,true):1;
            if(c.outputItems!=null)for(var item:c.outputItems){
                float per=ratio(60*item.amount*yield,c.craftTime);
                line(out,item.item,false,per*nominal,per*actual);
            }
            // Unlike items, liquid amounts are per tick, not per craft.
            if(c.outputLiquids!=null)for(var liquid:c.outputLiquids){
                float per=60*liquid.amount;
                float generated=per*actual;
                // With dumpExtraLiquid a full by-product tank can coexist with
                // an active second output. Clip each stream independently.
                if(s.live!=null&&s.live.liquids!=null&&Time.delta>0.00001f)
                    generated=Math.min(generated,60*positive(c.liquidCapacity-s.live.liquids.get(liquid.liquid))/Time.delta);
                line(out,liquid.liquid,false,per*nominal,generated);
            }
        }else if(s.block instanceof Separator c){
            float total=0;
            if(c.results!=null){
                for(var result:c.results)total+=result.amount;
                for(var result:c.results){
                    float per=ratio(60f*result.amount,total*c.craftTime);
                    line(out,result.item,false,per*nominal,per*actual);
                }
            }
        }else if(s.block instanceof PowerGenerator g){
            nominal*=generatorScale(s);
            actual=s.live instanceof PowerGenerator.GeneratorBuild live&&live.enabled?positive(live.productionEfficiency*live.timeScale()):0;
            LiquidStack liquid=g instanceof ThermalGenerator t?t.outputLiquid:g instanceof ConsumeGenerator c?c.outputLiquid:null;
            if(liquid!=null)line(out,liquid.liquid,false,60*liquid.amount*nominal,60*liquid.amount*actual);
        }else if(s.block instanceof PayloadDeconstructor){
            if(!(s.live instanceof PayloadDeconstructor.PayloadDeconstructorBuild live)||live.deconstructing==null){s.factory=false;return;}
            float cost=live.deconstructing instanceof BuildPayload?Vars.state.rules.buildCostMultiplier:Vars.state.rules.unitCost(live.team);
            float per=ratio(60*cost,cycle(s));
            if(live.progress>=1f)actual=0;
            for(var stack:live.deconstructing.requirements())line(out,stack.item,false,stack.amount*per*nominal,stack.amount*per*actual);
        }else{
            UnlockableContent recipe=null;
            if(s.block instanceof BlockProducer)recipe=payload(s);
            if(s.block instanceof UnitFactory c){var plan=unitPlan(s,c);if(plan!=null)recipe=plan.unit;}
            if(s.live instanceof Reconstructor.ReconstructorBuild b)recipe=b.unit();
            if(s.block instanceof UnitAssembler c){
                var plan=assemblerPlan(s,c);if(plan!=null)recipe=plan.unit;
                if(s.live instanceof UnitAssembler.UnitAssemblerBuild live&&c.dronesCreated>0)
                    actual*=live.units.count(u->u.controller() instanceof AssemblerAI ai&&ai.inPosition())/(float)c.dronesCreated;
            }
            if(recipe==null){s.factory=false;return;}
            float per=ratio(60,cycle(s));
            line(out,recipe,false,per*nominal,per*actual);
        }
        s.work=ratio(actual,nominal);
    }

    /** Called once, AFTER the selected provider. Rates owns cultivation output. */
    public static void utilities(Site s){
        Block b=s.block;Building live=s.live;
        if(b instanceof AttributeCrafter c){
            s.factory=true;
            float sum=live instanceof AttributeCrafter.AttributeCrafterBuild a?a.attrsum:c.sumAttribute(c.attribute,s.x,s.y);
            float scale=c.boostScale>0?c.boostScale:c.outputScale;
            s.terrain=positive(c.baseEfficiency+Math.min(c.maxBoost,scale*sum));
        }
        if(!s.factory&&s.lines.isEmpty())return;
        if(s.work<0&&b instanceof GenericCrafter)s.work=ratio(craftActual(s),speed(s)*s.boost);
        if(b instanceof PowerGenerator g){
            s.powerOut=positive(60*g.powerProduction*s.boost*generatorScale(s));
            if(live!=null&&live.enabled)s.actualPowerOut=positive(60*live.getPowerProduction()*live.timeScale());
        }
        if(b.consPower!=null&&!b.consPower.buffered){
            float usage=b.consPower.usage;
            if(live!=null&&live.enabled&&live.power!=null){
                float request=positive(b.consPower.requestedPower(live));
                if(usage<=0)usage=request;
                if(live.shouldConsumePower)s.actualPowerIn=positive(60*request*live.power.status*live.timeScale());
            }
            s.powerIn=positive(60*usage*s.boost);
        }
        if(b instanceof HeatCrafter c)s.heat=c.heatRequirement;
        else if(b instanceof VariableReactor c)s.heat=c.maxHeat;
        else if(b instanceof HeatProducer c)s.heat=-positive(c.heatOutput);
        else if(b instanceof HeaterGenerator c)s.heat=-positive(c.heatOutput);
        else if(b instanceof NuclearReactor c)s.heat=-positive(c.heatOutput);
        if(live instanceof HeatCrafter.HeatCrafterBuild c)s.actualHeat=positive(c.heat);
        else if(live instanceof VariableReactor.VariableReactorBuild c)s.actualHeat=positive(c.heat);
        else if(s.heat<0&&live instanceof HeatBlock c)s.actualHeat=-positive(c.heat());
        if(b instanceof HeatProducer&&s.heat<0)s.work=ratio(-s.actualHeat,-s.heat);
        if(b.consumers==null)return;
        float ticks=cycle(s);
        float items=ratio(60*s.boost*speed(s),ticks);
        float actualItems=items*(s.work>=0?s.work:ratio(active(s),s.boost));
        if(b instanceof PowerGenerator||b instanceof WallCrafter||(b instanceof Pump&&!(b instanceof SolidPump))){
            actualItems=live!=null&&live.enabled&&live.efficiency>0?ratio(items*live.timeScale(),s.boost):0;
            if(live instanceof NuclearReactor.NuclearReactorBuild n&&b instanceof NuclearReactor r)
                actualItems=n.enabled&&n.productionEfficiency>0?ratio(items*(n.timeScale()+(n.heat>n.heatLastFrame?n.heat*r.heatConsumeRate:0)),s.boost):0;
        }else if(b instanceof HeatProducer)actualItems=ratio(60*craftActual(s),ticks);
        if(live instanceof PayloadDeconstructor.PayloadDeconstructorBuild d&&d.deconstructing!=null)
            line(s.lines,d.deconstructing.content(),true,items,actualItems);
        float liquid=60*s.boost;
        if(b instanceof AttributeCrafter c&&c.scaleLiquidConsumption)liquid*=attr(s,c,false);
        float actualLiquid=60*active(s);
        if(b instanceof Reconstructor&&live instanceof Reconstructor.ReconstructorBuild r&&r.payload!=null&&r.unit()!=null)
            line(s.lines,r.payload.content(),true,items,actualItems);
        for(Consume consumer:b.consumers){
            if(consumer instanceof ConsumePower)continue;
            if(consumer.optional&&!connected(live,consumer))continue;
            float multiplier=live!=null?consumer.multiplier.get(live):
                (b instanceof UnitFactory||b instanceof UnitAssembler||b instanceof Reconstructor?Vars.state.rules.unitCost(team(s)):1f);
            if(consumer instanceof ConsumeLiquid c){
                float base=c.amount*multiplier,used=base*actualLiquid;
                if(b instanceof NuclearReactor r&&r.coolantPower>0){
                    base=r.heating/r.coolantPower;
                    used=live instanceof NuclearReactor.NuclearReactorBuild n&&n.liquids.get(c.liquid)>0?base*60*n.productionEfficiency*n.timeScale():0;
                }
                line(s.lines,c.liquid,true,base*liquid,used);
            }else if(consumer instanceof ConsumeLiquidFilter c){
                Liquid type=live==null?null:c.getConsumed(live);
                if(type!=null)line(s.lines,type,true,c.amount*multiplier*liquid,c.amount*multiplier*actualLiquid);
            }else if(consumer instanceof ConsumeItemFilter c){
                Item fuel=live==null?null:c.getConsumed(live);
                if(fuel!=null)line(s.lines,fuel,true,items*multiplier,actualItems*multiplier);
            }else if(consumer instanceof ConsumeLiquids||consumer instanceof ConsumeLiquidsDynamic){
                LiquidStack[] stacks=null;
                if(consumer instanceof ConsumeLiquids c)stacks=c.liquids;
                else if(live!=null)stacks=((ConsumeLiquidsDynamic)consumer).liquids.get(live);
                else if(b instanceof UnitAssembler a&&assemblerPlan(s,a)!=null)stacks=assemblerPlan(s,a).liquidReq;
                if(stacks!=null)for(var stack:stacks)line(s.lines,stack.liquid,true,stack.amount*multiplier*liquid,stack.amount*multiplier*actualLiquid);
            }else if(consumer instanceof ConsumeItems||consumer instanceof ConsumeItemDynamic){
                ItemStack[] stacks=null;
                if(consumer instanceof ConsumeItems c)stacks=c.items;
                else if(live!=null)stacks=((ConsumeItemDynamic)consumer).items.get(live);
                else if(b instanceof UnitFactory f&&unitPlan(s,f)!=null)stacks=unitPlan(s,f).requirements;
                else if(b instanceof UnitAssembler a&&assemblerPlan(s,a)!=null)stacks=assemblerPlan(s,a).itemReq;
                else if(b instanceof BlockProducer&&payload(s)!=null){stacks=payload(s).requirements;multiplier=Vars.state.rules.buildCostMultiplier;}
                if(stacks!=null)for(var stack:stacks){
                    int amount=Math.round(stack.amount*multiplier);
                    line(s.lines,stack.item,true,amount*items,amount*actualItems);
                }
            }else if(consumer instanceof ConsumePayloads||consumer instanceof ConsumePayloadDynamic){
                arc.struct.Seq<PayloadStack> stacks=null;
                if(consumer instanceof ConsumePayloads c)stacks=c.payloads;
                else if(live!=null)stacks=((ConsumePayloadDynamic)consumer).payloads.get(live);
                else if(b instanceof UnitAssembler a&&assemblerPlan(s,a)!=null)stacks=assemblerPlan(s,a).requirements;
                if(stacks!=null)for(var stack:stacks){
                    int amount=Math.round(stack.amount*multiplier);
                    line(s.lines,stack.item,true,amount*items,amount*actualItems);
                }
            }
        }
    }
    private static boolean connected(Building live,Consume consumer){
        if(live==null)return false;
        if(consumer instanceof ConsumeLiquid c&&live.liquids!=null&&live.liquids.get(c.liquid)>.0001f)return true;
        if(consumer instanceof ConsumeLiquidBase&&live.optionalEfficiency>0&&live.efficiency>0)return true;
        return consumer.efficiency(live)>0;
    }
}
