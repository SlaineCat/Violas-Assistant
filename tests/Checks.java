package viola;

import arc.Core;
import arc.mock.*;
import java.util.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.world.*;
import mindustry.entities.units.BuildPlan;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.defense.OverdriveProjector;
import static mindustry.Vars.*;
import static viola.Flow.*;

public class Checks {
    static final Rates rates=new Rates();
    static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);}
    static void close(float v,float e,String name){check(Math.abs(v-e)<.0001f,name+": "+v+" vs "+e);}
    static Site planned(int x,int y,Block b){
        Site s=new Site(x,y,0,b,null);rates.sample(s,s.lines);
        check(!s.lines.isEmpty(),b.name+" has no output");return s;
    }
    static void ground(Block floor,Block ore){
        for(int x=0;x<36;x++)for(int y=0;y<36;y++)world.tiles.set(x,y,new Tile(x,y,floor,ore,Blocks.air));
    }
    static void mixerChecks(){
        var goals=Blocks.blastMixer.techNodes.find(n->n.rootNode==Planets.serpulo.techTree).objectives;
        var original=goals.find(o->o instanceof mindustry.game.Objectives.SectorComplete c && c.preset==SectorPresets.facility32m);
        check(original!=null,"vanilla 32M capture");
        int index=goals.indexOf(original);
        var before=goals.copy();
        var fix=new MixerFix();
        fix.load();
        var landing=goals.get(index);
        check(landing instanceof mindustry.game.Objectives.OnSector on && on.preset==SectorPresets.facility32m && !on.complete(),"default 32M landing, no base yet");
        var sector=SectorPresets.facility32m.sector;
        var info=sector.info;
        var assets=Core.assets;
        var files=Core.files;
        Core.files=new MockFiles();
        Core.assets=new arc.assets.AssetManager(Core.files::internal,false);
        try{
            sector.save=new mindustry.game.Saves().new SaveSlot(null);
            sector.info=new mindustry.game.SectorInfo();
            sector.info.hasCore=true;sector.info.waves=true;
            check(landing.complete() && !original.complete(),"landed while waves still active");
        }finally{
            sector.save=null;sector.info=info;
            Core.assets.dispose();Core.assets=assets;Core.files=files;
        }
        fix.apply(true);
        check(goals.get(index)==landing && goals.size==before.size,"idempotent landing");
        fix.apply(false);
        check(goals.equals(before) && goals.get(index)==original,"restore original objectives");
        Core.settings.put(MixerFix.key,false);fix.load();
        check(goals.get(index)==original,"saved opt-out");
        Core.settings.put(PhysicsFix.key,false);
        Core.settings.put(ErekirHealth.key,false);
        Core.settings.put("va-sector-labels",true);
        Core.settings.put("va-camera-fix",false);
        Viola.defaults();fix.load();
        check(Core.settings.getBool("va-camera-fix"),"reset camera fix");
        check(Core.settings.getBool(ErekirHealth.key),"reset Erekir HP fix");
        check(Core.settings.getBool(PhysicsFix.key) && !Core.settings.getBool("va-sector-labels",true),"reset physics and sector labels");
        check(goals.get(index) instanceof mindustry.game.Objectives.OnSector,"reset enables landing");
        goals.set(index,landing);fix.apply(false);
        check(goals.get(index)==landing,"respect external replacement");
        goals.set(index,original);
    }
    public static void main(String[] args){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();world.tiles=new Tiles(36,36);
        CameraChecks.run();
        try{PanelMemoryChecks.run();}catch(Exception e){throw new AssertionError(e);}
        Core.settings.put("va-fade-panels",false);Core.settings.put("va-fade-edges",true);
        Viola.defaults();check(Core.settings.getBool("va-fade-panels")&&!Core.settings.getBool("va-fade-edges",true),"reset panel and edge fade");
        SectorChecks.run();QuickChecks.run();QuickEntryChecks.run();
        var gear=new arc.scene.Element();boolean[] visible={true};gear.visibility=()->visible[0];XGear.wrap(gear);
        check(gear.visibility.get(),"X gear default");Core.settings.put(XGear.key,true);
        check(!gear.visibility.get(),"hide X gear");Viola.defaults();check(gear.visibility.get(),"restore gear");
        visible[0]=false;check(!gear.visibility.get(),"respect native X preference");
        PlanetChecks.run();
        PhysicsChecks.run();
        mixerChecks();
        ground(Blocks.sand,Blocks.oreLead);FactoryChecks.run();HistoryChecks.run();FieldChecks.run();
        ground(Blocks.stone,Blocks.oreLead);
        Site a=planned(10,10,Blocks.blastDrill),b=planned(14,10,Blocks.blastDrill),c=planned(13,14,Blocks.blastDrill),d=planned(10,13,Blocks.pneumaticDrill);
        Groups g=new Groups();List<Site> sites=List.of(a,b,c,d);
        List<Cluster> cs=g.group(sites,3);check(cs.size()==1,"four drills");
        Line total=cs.get(0).totals.get(0);
        check(total.resource==Items.lead,"lead");
        float blast=60f*16/((Drill)a.block).getDrillTime(Items.lead),pneumatic=60f*4/((Drill)d.block).getDrillTime(Items.lead);
        close(total.normal,blast*3+pneumatic,"normal");
        close(total.accelerated,3*blast*1.8f*1.8f+pneumatic*1.6f*1.6f,"boost");
        System.out.printf(Locale.ROOT,"3 blast + 1 pneumatic (all lead): %.3f (%.3f)/s%n",total.normal,total.accelerated);
        g.detach(d);check(g.group(sites,3).size()==2,"detach");g.join(g.group(sites,3).get(0),d);
        check(g.group(sites,3).size()==1,"manual join");g.clear();g.toggle(cs.get(0));check(g.group(sites,3).get(0).hidden,"hide");g.clear();
        var chain=List.of(planned(3,3,d.block),planned(8,3,d.block),planned(13,3,d.block));
        check(g.group(chain,3).size()==1&&g.group(chain,2).size()==3,"gap + transitive");
        ground(Blocks.stone,Blocks.oreCopper);Site copper=planned(8,13,d.block);
        check(g.group(List.of(copper,d),3).size()==2,"resource split");
        copper.lines.clear();copper.lines.add(new Line(Items.lead,false,1,3,2,true));
        copper.lines.add(new Line(Items.lead,true,1,1,.5f,false));
        Cluster mix=g.group(List.of(d,copper),3).get(0);check(mix.totals.size()==2,"input and output separate");
        close(mix.totals.get(0).normal,pneumatic+3,"supplied");
        Site projector=new Site(8,9,0,Blocks.overdriveProjector,null);
        close(Projection.boost(a,List.of(projector,projector)),((OverdriveProjector)projector.block).speedBoost,"no stacking");
        ground(Blocks.water,Blocks.air);Site pump=planned(10,10,Blocks.mechanicalPump);check(pump.lines.get(0).resource==Liquids.water,"water");
        ground(Blocks.sand,Blocks.air);planned(10,10,Blocks.waterExtractor);planned(10,10,Blocks.oilExtractor);
        ground(Blocks.sporeMoss,Blocks.air);planned(10,10,Blocks.cultivator);
        ground(Blocks.beryllicStone,Blocks.oreTungsten);planned(10,10,Blocks.impactDrill);
        for(int y=0;y<36;y++)world.tiles.set(12,y,new Tile(12,y,Blocks.stone,Blocks.wallOreTungsten,Blocks.stoneWall));
        planned(10,10,Blocks.largePlasmaBore);planned(10,10,Blocks.cliffCrusher);
        ground(Blocks.stone,Blocks.oreLead);
        player=mindustry.gen.Player.create();player.team(mindustry.game.Team.sharded);
        state.rules.infiniteResources=true;
        ThreatChecks.run();
        PasteChecks.run();
        CoverageChecks.run();
        PlacementFadeChecks.run();
        Core.settings.put("va-paste-group",true);Core.settings.put("va-fade-enabled",false);
        Core.settings.put("va-fade-radius",20);Core.settings.put("va-fade-fire",100);
        for(String key:List.of("units","effects","bullets"))Core.settings.put("va-fade-"+key,0);
        Viola.defaults();
        check(!Core.settings.getBool("va-paste-group",true) && Core.settings.getBool("va-fade-enabled"),"paste/fade reset");
        check(Core.settings.getInt("va-fade-radius")==8 && Core.settings.getInt("va-fade-fire",-1)==0,"fire only by default");
        for(String key:List.of("units","effects","bullets"))check(Core.settings.getInt("va-fade-"+key)==100,"visible by default: "+key);
        System.out.println("PASS: schematic groups, effect coverage, placement fade and defaults");
        Projection model=new Projection();model.register(rates);
        BuildPlan one=new BuildPlan(8,9,0,Blocks.blastDrill),overlap=new BuildPlan(9,9,0,Blocks.blastDrill);
        BuildPlan two=new BuildPlan(12,9,0,Blocks.blastDrill),bad=new BuildPlan(0,0,0,Blocks.blastDrill);
        List<Site> batch=model.collect(1,List.of(one,one,overlap,two,bad),null);
        check(batch.size()==2,"queue invalid and duplicate filter: "+batch.size());
        BuildPlan demolition=one.copy();demolition.breaking=true;
        check(model.collect(2,List.of(one,two,demolition),null).size()==1,"demolition");
        check(model.collect(3,List.of(),null).isEmpty(),"cancel");
        var live=(Drill.DrillBuild)Blocks.blastDrill.newBuilding().create(Blocks.blastDrill,player.team());
        live.dominantItem=Items.lead;live.dominantItems=16;live.efficiency=1;live.optionalEfficiency=1;
        live.lastDrillSpeed=.1f;live.applyBoost(2,60);
        Site working=new Site(10,10,0,Blocks.blastDrill,live);rates.sample(working,working.lines);
        Line run=g.group(List.of(working),3).get(0).totals.get(0);
        close(run.actual,12f,"actual speed");close(run.normal,run.accelerated,"hide baseline when supplied");
        live.efficiency=live.optionalEfficiency=0;live.liquids.add(Liquids.water,2);
        working.lines.clear();rates.sample(working,working.lines);
        check(working.lines.get(0).supplied&&working.lines.get(0).actual==0,"blocked but connected");
        for(boolean round:new boolean[]{true,false})for(int mask=1;mask<512;mask++){
            List<Site> cells=new ArrayList<>();
            for(int i=0;i<9;i++)if((mask&(1<<i))!=0)cells.add(new Site(4+i%3,4+i/3,0,Blocks.mechanicalPump,null));
            OverlayShape contour=new OverlayShape(cells,round);
            check(!contour.loops.isEmpty()&&contour.matches(cells,round),"contour mask "+mask);
        }
        // A, C, B in insertion order: never connect the two far ends directly.
        Site left=new Site(2,4,0,Blocks.mechanicalPump,null),right=new Site(10,4,0,Blocks.mechanicalPump,null),mid=new Site(6,4,0,Blocks.mechanicalPump,null);
        for(var order:List.of(List.of(left,right,mid),List.of(right,left,mid),List.of(mid,left,right))){
            var shape=new OverlayShape(order,true);
            check(shape.links.size==8,"two shortest bridges");
            for(int j=0;j<8;j+=4)close(Math.abs(shape.links.get(j)-shape.links.get(j+2)),24,"nearest edge");
        }
        var line=new Line(Items.lead,false,2,4,1,false);
        check(Overlay.rateText(line,false,1).startsWith("2[#58e8ff"),"built, mixed supply");
        check(Overlay.rateText(line,true,1).startsWith("[#"+mindustry.graphics.Pal.accent+"]2[]"),"planned accent");
        check(Overlay.rateText(run,false,1).startsWith("[#58e8ff")&&Overlay.rateText(run,false,1).endsWith("[]/s"),"supplied cyan, white unit");
        long sig=Projection.hash(1,List.of(one));one.x++;check(sig!=Projection.hash(1,List.of(one)),"same-frame plan move");
        sig=Projection.hash(1,List.of(one));one.rotation++;check(sig!=Projection.hash(1,List.of(one)),"same-frame rotation");
        Core.settings.put("va-native",true);Core.settings.put("va-gap",14);Core.settings.put("va-font",60);
        Viola.defaults();check(!Core.settings.getBool("va-native")&&Core.settings.getInt("va-gap")==3&&Core.settings.getInt("va-font")==100,"settings reset");
        check(PlacementHints.harvest(Blocks.blastDrill)&&PlacementHints.harvest(Blocks.mechanicalPump)&&!PlacementHints.harvest(Blocks.conveyor),"placement filter");
        headless=false;Viola instance=new Viola();check(instance.snapshot().isEmpty(),"entry point");headless=true;
        System.out.println("PASS: production, topology, overrides, flow API, overdrive, queue, live, contours, entry point");
    }
}
