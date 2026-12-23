package viola;

import arc.Core;
import arc.mock.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.ctype.UnlockableContent;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.world.*;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.power.*;
import mindustry.world.blocks.units.UnitFactory;
import static mindustry.Vars.*;
import static viola.Flow.*;

/** Also executable on its own against the original desktop runtime. */
public final class FactoryChecks {
    static final Factories factories=new Factories();
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static void eq(float a,float b,String message){check(Math.abs(a-b)<.0001f,message+": "+a+" != "+b);}
    static Site sample(Site s){
        factories.sample(s,s.lines);
        for(Line l:s.lines)check(!l.input,"sample supplied an input");
        Factories.utilities(s);
        for(Line l:s.lines)check(l.normal>0&&Float.isFinite(l.actual)&&l.actual>=0,"bad rate "+s.block.name);
        return s;
    }
    static Site plan(Block b){return sample(new Site(10,10,0,b,null));}
    static Line row(Site s,UnlockableContent type,boolean input){
        return s.lines.stream().filter(l->l.resource==type&&l.input==input).findFirst().orElseThrow(()->new AssertionError(s.block.name+" missing "+type.name));
    }
    static Building building(Block b){return b.newBuilding().create(b,Team.sharded);}
    static void run(){
        int count=0;
        var rates=new Rates();
        for(Block b:content.blocks())if(factories.supports(b)){
            count++;
            check(!rates.supports(b),"duplicate "+b.name);
            var s=plan(b);eq(s.actualPowerOut,0,b.name+" planned power");
            sample(new Site(10,10,0,b,building(b)));
            for(var l:s.lines)eq(l.actual,0,b.name+" planned materials");
            if(Boolean.getBoolean("va.factory.dump")){
                System.out.print(b.name+" "+s.powerOut+"W -"+s.powerIn+"W heat="+s.heat);
                for(Line l:s.lines)System.out.print((l.input?" -":" +")+l.resource.name+":"+l.normal);
                System.out.println();
            }
        }
        var graphite=plan(Blocks.graphitePress);
        eq(row(graphite,Items.coal,true).normal,2*row(graphite,Items.graphite,false).normal,"graphite inputs");
        var large=plan(Blocks.multiPress);check(large.powerIn>0&&row(large,Liquids.water,true).normal>0,"large press");
        var boosted=new Site(10,10,0,Blocks.multiPress,null);boosted.boost=2;sample(boosted);
        eq(boosted.powerIn,large.powerIn*2,"boost power");
        eq(row(boosted,Items.coal,true).normal,row(large,Items.coal,true).normal*2,"boost coal");
        var separator=plan(Blocks.separator);float sum=0;
        for(var l:separator.lines)if(!l.input)sum+=l.normal;
        eq(sum,60f/((Separator)Blocks.separator).craftTime,"separator weighted outputs");
        var electro=plan(Blocks.electrolyzer);
        row(electro,Liquids.hydrogen,false);row(electro,Liquids.ozone,false);row(electro,Liquids.water,true);
        check(plan(Blocks.electricHeater).heat<0&&plan(Blocks.carbideCrucible).heat>0,"heat signs");
        var live=(HeatCrafter.HeatCrafterBuild)building(Blocks.carbideCrucible);
        live.heat=live.heatRequirement()*2;live.efficiency=live.efficiencyScale();
        var hot=sample(new Site(10,10,0,Blocks.carbideCrucible,live));
        eq(hot.work,live.efficiency,"heat applied once");eq(hot.actualHeat,live.heat,"heat input");
        var run=building(Blocks.multiPress);run.efficiency=.5f;run.shouldConsumePower=true;run.power.status=.5f;
        var half=sample(new Site(10,10,0,Blocks.multiPress,run));
        eq(half.actualPowerIn,half.powerIn*.5f,"live power");eq(half.work,.5f,"work");
        for(var l:half.lines)eq(l.actual,l.normal*.5f,"half-rate "+l.resource.name);
        var reactor=plan(Blocks.impactReactor);check(reactor.powerIn>0&&reactor.powerOut>reactor.powerIn,"power balance");
        var plant=(PowerGenerator.GeneratorBuild)building(Blocks.combustionGenerator);
        plant.productionEfficiency=.4f;plant.items.add(Items.coal,2);plant.efficiency=1;
        var generator=sample(new Site(10,10,0,plant.block,plant));
        eq(generator.actualPowerOut,generator.powerOut*.4f,"generator running");row(generator,Items.coal,true);
        var ground=new Site(10,10,0,Blocks.groundFactory,null);ground.config=0;sample(ground);
        row(ground,((UnitFactory)ground.block).plans.first().unit,false);check(ground.lines.size()>1,"unit inputs");
        var builder=new Site(10,10,0,Blocks.constructor,null);builder.config=Blocks.copperWall;sample(builder);
        row(builder,Blocks.copperWall,false);row(builder,Items.copper,true);
        var decon=(mindustry.world.blocks.payloads.PayloadDeconstructor.PayloadDeconstructorBuild)building(Blocks.deconstructor);
        decon.deconstructing=new mindustry.world.blocks.payloads.BuildPayload(Blocks.copperWall,Team.sharded);
        var recycling=sample(new Site(10,10,0,Blocks.deconstructor,decon));
        row(recycling,Items.copper,false);row(recycling,Blocks.copperWall,true);
        var boostedDrill=(Drill.DrillBuild)building(Blocks.pneumaticDrill);
        boostedDrill.dominantItem=Items.lead;boostedDrill.dominantItems=4;boostedDrill.liquids.add(Liquids.water,1);
        var charged=new Site(10,10,0,Blocks.pneumaticDrill,boostedDrill);rates.sample(charged,charged.lines);Factories.utilities(charged);
        row(charged,Liquids.water,true);
        var drill=new Site(10,10,0,Blocks.pneumaticDrill,null);rates.sample(drill,drill.lines);Factories.utilities(drill);
        check(drill.lines.stream().noneMatch(l->l.input),"planned optional booster");
        var producing=(SolidPump.SolidPumpBuild)building(Blocks.oilExtractor);producing.validTiles=1;
        var extractor=new Site(10,10,0,Blocks.oilExtractor,producing);rates.sample(extractor,extractor.lines);Factories.utilities(extractor);
        row(extractor,Items.sand,true);row(extractor,Liquids.water,true);
        var cultivator=new Site(10,10,0,Blocks.cultivator,null);rates.sample(cultivator,cultivator.lines);Factories.utilities(cultivator);
        check(cultivator.factory,"cultivator panel");row(cultivator,Liquids.water,true);row(cultivator,Items.sporePod,false);
        System.out.println("PASS: factory families ("+count+" blocks), separating, utilities, power, heat and unit config");
    }
    public static void main(String[] args){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();world.tiles=new Tiles(36,36);
        for(int x=0;x<36;x++)for(int y=0;y<36;y++)world.tiles.set(x,y,new Tile(x,y,Blocks.sand,Blocks.oreLead,Blocks.air));
        run();
    }
}
