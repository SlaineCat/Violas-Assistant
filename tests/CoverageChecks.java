package viola;

import arc.Core;
import arc.struct.Queue;
import arc.struct.Seq;
import mindustry.entities.units.BuildPlan;
import static viola.CoverageIntent.Action.*;
import arc.math.geom.*;
import arc.mock.*;
import arc.util.Time;
import mindustry.ai.types.CommandAI;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Unit;
import mindustry.gen.UnitEntity;
import mindustry.type.UnitType;
import mindustry.world.Block;
import mindustry.world.blocks.defense.*;
import mindustry.world.blocks.defense.OverdriveProjector.OverdriveBuild;
import mindustry.world.blocks.defense.RegenProjector.RegenProjectorBuild;
import static mindustry.Vars.*;

/** Real block instances in an isolated team index; no client or map needed. */
public final class CoverageChecks {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static void eq(float a,float b,String why){check(Math.abs(a-b)<.0001f,why+": "+a+" != "+b);}
    private static Building add(Block block,float dx,float dy){
        Building b=block.newBuilding().create(block,Team.sharded);
        b.tile=new mindustry.world.Tile(0,0);b.tile.updateBlockReference(block);
        b.x=500+dx;b.y=500+dy;b.enabled=true;b.efficiency=1;b.health=b.maxHealth;
        if(b.power!=null)b.power.status=1;
        var team=b.team.data();team.buildings.add(b);team.getBuildings(block).add(b);team.buildingTree.insert(b);
        return b;
    }
    private static void init(){
        state=new GameState();Team.sharded.data().buildingTree=new QuadTree<>(new Rect(0,0,1000,1000));
    }
    private static void eqColor(CoverageMap map,float speed,String hex){
        check(Coverage.speedColor(map,speed).equals(arc.graphics.Color.valueOf(hex)),"speed color "+speed);
    }
    private static void pulse(){
        float last=Coverage.previewAlpha(0);
        for(int ms=1;ms<=3600;ms++){
            float a=Coverage.previewAlpha(ms);
            check(a>=.3f&&a<=1&&Math.abs(a-last)<.002f,"smooth visible fill, including wrap");
            check((ms-1)%1800<900?a>=last:a<=last,"fill eases up and down");
            last=a;
        }
        eq(Coverage.previewAlpha(0),.36f,"preserve old pulse minimum");
        eq(Coverage.previewAlpha(900),.8f,"lower default maximum");
        eq(last,Coverage.previewAlpha(0),"repeating fill");
        Core.settings.put(PreviewPulse.min,15);Core.settings.put(PreviewPulse.max,65);
        eq(Coverage.previewAlpha(0),.15f,"custom low");eq(Coverage.previewAlpha(900),.65f,"custom high");
        Core.settings.put(PreviewPulse.min,65);eq(Coverage.previewAlpha(333),.65f,"equal stops give steady color");
        Core.settings.put(PreviewPulse.max,10);eq(Coverage.previewAlpha(900),.65f,"inverted settings safe");
        PreviewPulse.defaults();
    }
    private static void settings(){
        var old=Core.bundle;
        try{
            Core.bundle=arc.util.I18NBundle.createBundle(new arc.files.Fi("bundles/bundle"),java.util.Locale.ROOT,"UTF-8");
            check(Core.bundle.get("setting."+Brief.key+".name").equals("Viola 使用更简洁的UI"),"setting available");
            class Pref extends mindustry.ui.dialogs.SettingsMenuDialog.SettingsTable.Setting {
                Pref(String name){super(name);}
                @Override public void add(mindustry.ui.dialogs.SettingsMenuDialog.SettingsTable t){}
            }
            var relative=new Pref("va-sl-relative");var bullets=new Pref("va-fade-bullets");
            String title=relative.title,hint=relative.description;
            Brief.apply(relative);check(relative.title.equals("快照显示相对时间")&&relative.description==null,"omit obvious setting hint");
            var joined=new Pref("va-join-unit");Brief.apply(joined);
            check(joined.description==null,"alignment is directly visible");
            check(!SnapshotDialog.includeExternal(false),"hide X references by default");
            Core.settings.put(SnapshotIndex.showX,true);
            check(SnapshotDialog.includeExternal(false)&&!SnapshotDialog.includeExternal(true),"X is opt-in and never part of cleanup");
            Core.settings.remove(SnapshotIndex.showX);
            Brief.apply(bullets);check(bullets.description.contains("伤害仍生效"),"preserve bullet risk");
            Core.settings.put(Brief.key,false);Brief.apply(relative);
            check(relative.title.equals(title)&&hint.equals(relative.description),"restore full setting and hint");
        }finally{Core.bundle=old;Core.settings.remove(Brief.key);}
    }
    static void run(){
        settings();pulse();
        var saved=state;float clock=Time.time;
        try{
            Time.time=100;init();
            var map=new CoverageMap();
            var p=(OverdriveProjector)Blocks.overdriveProjector;
            var source=(OverdriveBuild)add(p,0,0);
            var edge=add(Blocks.multiPress,p.range+2,0);
            var corner=add(Blocks.multiPress,p.range-1,p.range-1);
            var outer=add(Blocks.multiPress,p.range+16,0);
            var immune=add(Blocks.overdriveDome,0,300);
            check(!CoverageMap.eligible(immune,false),"immune source is not a coverage gap");
            map.refresh(Team.sharded,false);
            check(Brief.on()&&Brief.text("short","full").equals("short"),"brief by default");
            check(java.util.Arrays.deepEquals(Coverage.speedLegend(map,true),new String[][]{{"未加速","小超 ×1.5"},{"布超 ×2.25","大超 ×2.5"}}),"short 2x2 tiers");
            check(Coverage.hint().equals("[lightgray]指向建筑……[]"),"short grey hint");
            check(Brief.notice("selected","original").isEmpty()&&!Brief.notice("first","original").isEmpty(),"suppress obvious success, keep missing target");
            Core.settings.put(Brief.key,false);
            check(!Brief.on()&&Brief.text("short","full").equals("full")&&Brief.notice("selected","original").equals("original"),"opt out immediately");
            check(Coverage.hint().equals("[lightgray]指向己方建筑看状态，指向投影器看供给和范围[]"),"full hint");
            check(java.util.Arrays.deepEquals(Coverage.speedLegend(map,true),new String[][]{{"未加速","超速投影 ×1.5"},{"超速投影（相织布） ×2.25","超速穹顶 ×2.5"}}),"two rows of speed labels");
            Viola.defaults();check(Brief.on(),"reset restores brief mode");
            check(Coverage.summary(map,false).contains("待脉冲 1")&&Coverage.summary(map,false).contains("未加速"),"nonzero pending summary");
            check(!Coverage.summary(map,true).contains("待脉冲"),"healing omits pulse");
            var hit=map.best.get(edge);
            check(hit!=null&&hit.noFabric()&&hit.running(),"optional fabric missing, ordinary still works");
            eq(hit.boost(),p.speedBoost,"normal pulse");
            check(map.best.get(corner)==null&&map.best.get(outer)==null,"circle rejects corner and exterior");
            eq(edge.timeScale(),1,"not yet pulsed: never write/predict actual speed");
            check(map.waiting(edge)&&!map.waiting(corner),"live field awaiting pulse, not a red gap");
            check(map.gaps==2&&map.pending==1,"pending and uncovered are disjoint");
            check(map.tier(2.499f)==map.tier(2.5f)&&map.tier(2.499f)!=0,"249.9% is still dome speed");
            var view=new Rect(300,300,400,400);
            source.enabled=false;map.local(Team.sharded,false,view);
            check(!map.waiting(edge),"shutdown visible without summary refresh");
            source.enabled=true;map.local(Team.sharded,false,view);
            check(map.waiting(edge),"restart visible without summary refresh");
            source.items.add(Items.phaseFabric,2);source.phaseHeat=1;
            map.refresh(Team.sharded,false);hit=map.best.get(outer);
            check(hit!=null&&!hit.noFabric(),"phase increases actual range");
            eq(hit.boost(),p.speedBoost+p.speedBoostPhase,"enhanced pulse");
            var dome=(OverdriveBuild)add(Blocks.overdriveDome,0,0);
            dome.items.add(Items.phaseFabric,2);dome.items.add(Items.silicon,2);
            map.refresh(Team.sharded,false);hit=map.best.get(edge);
            eq(hit.boost(),dome.realBoost(),"strongest pulse, not stacked");
            edge.applyBoost(hit.boost(),60);dome.power.status=0;dome.efficiency=0;
            source.enabled=false;map.refresh(Team.sharded,false);
            check(map.sources.get(dome).status().contains("断电")&&!map.sources.get(source).running(),"power vs disabled");
            check(map.pending==0&&!Coverage.summary(map,false).contains("待脉冲"),"hide zero pending");
            check(map.residual(edge),"lingering actual without a strong source");
            dome.power.status=1;dome.items.clear();map.refresh(Team.sharded,false);
            check(!map.sources.get(dome).running()&&map.sources.get(dome).noFabric(),"required fabric missing");
            source.enabled=true;source.efficiency=.3f;map.refresh(Team.sharded,false);
            check(!map.sources.get(source).running(),"underpowered pulse cannot boost");
            outer.applyBoost(4.2f,40);corner.applyBoost(3.1f,40);map.refresh(Team.sharded,false);
            eq(map.low,3.1f,"custom low");eq(map.high,4.2f,"custom high");
            check(map.tier(p.speedBoost)!=map.tier(p.speedBoost+p.speedBoostPhase)&&map.tier(p.speedBoost+p.speedBoostPhase)!=map.tier(edge.timeScale()),"distinct native tiers");
            check(map.tier(3.1f)!=map.tier(4.2f),"actual custom distribution");
            eqColor(map,1.5f,"42dbff");eqColor(map,2.25f,"64ff96");eqColor(map,2.499f,"ffda54");
            eqColor(map,3.1f,"8d97ff");eqColor(map,4.2f,"ff71aa");
            init();
            var regen=(RegenProjectorBuild)add(Blocks.regenProjector,0,0);
            float half=((RegenProjector)regen.block).range*tilesize/2f;
            var inside=add(Blocks.copperWallLarge,half+2,half+2);
            var outside=add(Blocks.copperWallLarge,half+8,half+8);
            regen.efficiency=0;regen.anyTargets=false;map.refresh(Team.sharded,true);
            check(map.best.get(inside)!=null&&map.best.get(outside)==null,"square intersects footprint, not circle or tangent");
            check(!map.best.get(inside).running()&&map.best.get(inside).status().contains("待机"),"regen idle without damage");
            regen.efficiency=1;regen.anyTargets=true;inside.health-=10;map.refresh(Team.sharded,true);
            check(map.healing(inside)&&!map.healing(regen),"damaged only");
            regen.healSuppressionTime=200;map.refresh(Team.sharded,true);
            check(!map.healing(inside),"suppressed source");
            var mend=(MendProjector.MendBuild)add(Blocks.mendProjector,half,half);
            mend.heat=1;
            map.refresh(Team.sharded,true);check(map.healing(inside),"circular mend remains available");
            mend.health-=10;mend.healSuppressionTime=200;
            check(!map.healing(mend),"suppressed target");
            map.clear();check(map.sources.isEmpty()&&map.best.isEmpty(),"release world references");
            System.out.printf("PASS Coverage: ordinary %.2f, phase %.2f, dome %.2f; residual, supply, distribution, circular/square healing%n",p.speedBoost,p.speedBoost+p.speedBoostPhase,edge.timeScale());
        }finally{state=saved;Time.time=clock;}
    }
    // BlockIndexer installs global events. Use it only in this isolated JVM, not the shared Checks suite.
    private static void compareIndexer(){
        init();Time.time=100;
        var index=new mindustry.ai.BlockIndexer();var map=new CoverageMap();
        var pulse=(OverdriveBuild)add(Blocks.overdriveProjector,0,0);pulse.phaseHeat=.5f;
        var square=add(Blocks.regenProjector,0,0);
        for(int x=-20;x<=20;x++)for(int y=-20;y<=20;y++)add((x+y)%2==0?Blocks.multiPress:Blocks.pneumaticDrill,x*8,y*8);
        var expected=new java.util.HashSet<Building>();
        var projector=(OverdriveProjector)pulse.block;
        index.eachBlock(pulse,projector.range+projector.phaseRangeBoost*.5f,b->b.block.canOverdrive,expected::add);
        map.refresh(Team.sharded,false);
        check(expected.equals(map.best.keySet()),"compare circle against live BlockIndexer");
        int circles=expected.size();expected.clear();
        var ghosts=new CoveragePreview(map);
        var plan=new mindustry.entities.units.BuildPlan(62,62,0,projector);
        ghosts.add(pulse.team,new Rect(0,0,1000,1000),plan,q->true);
        index.eachBlock(pulse,projector.range,b->b.block.canOverdrive,expected::add);
        check(expected.equals(ghosts.hits.keySet()),"ghost footprint matches unphased BlockIndexer");
        expected.clear();
        index.eachBlock(square.team,new Rect().setCentered(square.x,square.y,((RegenProjector)square.block).range*tilesize),b->true,expected::add);
        map.refresh(Team.sharded,true);
        check(expected.equals(map.best.keySet()),"compare square against live BlockIndexer");
        System.out.println("PASS BlockIndexer: "+circles+" circle, "+expected.size()+" square matches");
    }
    private static void preview(){
        init();var team=Team.sharded;var map=new CoverageMap();var ghosts=new CoveragePreview(map);
        var p=(OverdriveProjector)Blocks.overdriveProjector;
        var plan=new mindustry.entities.units.BuildPlan(62,62,0,p);
        eq(plan.drawx(),500,"even size offset");
        var target=add(Blocks.multiPress,p.range+2,0);
        var corner=add(Blocks.multiPress,p.range-1,p.range-1);
        var immune=add(Blocks.overdriveDome,-40,0);immune.enabled=false;
        var view=new Rect(300,300,400,400);
        map.refresh(team,false);int gaps=map.gaps;var actual=new java.util.IdentityHashMap<>(map.best);
        var queue=new arc.struct.Queue<mindustry.entities.units.BuildPlan>();queue.addLast(plan);
        ghosts.clear();ghosts.addAll(team,view,queue,q->true);
        var fill=new arc.graphics.Color();
        Coverage.speedFill(map,ghosts,target,.5f,fill);
        check(fill.equals(arc.graphics.Color.valueOf("42dbff").a(.5f)),"projector replaces red fill");
        Coverage.speedFill(map,ghosts,corner,.5f,fill);
        check(fill.equals(arc.graphics.Color.valueOf("ff4358").a(.79f)),"outside stays red");
        eq(ghosts.predicted(target),p.speedBoost,"no optional phase assumed");
        eq(ghosts.predicted(corner),1,"circle not bounding square");
        eq(ghosts.predicted(immune),1,"immune target");
        var dome=new mindustry.entities.units.BuildPlan(66,62,0,Blocks.overdriveDome);
        var blueprint=arc.struct.Seq.with(dome,plan,new mindustry.entities.units.BuildPlan(65,65,0,Blocks.multiPress));
        ghosts.addAll(team,view,blueprint,q->true);
        check(ghosts.plans.size==2,"dedup queue and blueprint, omit unrelated plans");
        eq(ghosts.predicted(target),2.5f,"strongest, no stacking");
        Coverage.speedFill(map,ghosts,target,.8f,fill);
        check(fill.equals(arc.graphics.Color.valueOf("ffda54").a(.8f)),"strongest dome fills gold");
        ghosts.clear();Coverage.speedFill(map,ghosts,target,.8f,fill);
        check(fill.equals(arc.graphics.Color.valueOf("ff4358").a(.79f)),"cancel restores actual fill");
        ghosts.addAll(team,view,blueprint,q->true);
        eq(target.timeScale(),1,"ghost does not pulse");
        check(map.best.equals(actual)&&map.gaps==gaps,"actual sources and summary untouched");
        check(ghosts.improves(target),"valid new gain");
        immune.enabled=true;map.local(team,false,view);
        check(map.waiting(target)&&ghosts.improves(target),"pending pulse is still a forecast");
        Coverage.speedFill(map,ghosts,target,.8f,fill);
        check(fill.equals(arc.graphics.Color.valueOf("ffda54").a(.8f)),"pending dome pulses gold");
        target.applyBoost(3.2f,60);eq(ghosts.predicted(target),3.2f,"no predicted downgrade");
        ghosts.clear();plan.x=10;ghosts.add(team,view,plan,q->true);
        check(ghosts.hits.isEmpty(),"same plan moved, no stale targets");
        plan.x=62;ghosts.add(team,view,plan,q->false);plan.breaking=true;ghosts.add(team,view,plan,q->true);
        check(ghosts.hits.isEmpty(),"invalid and breaking ignored");
        System.out.println("PASS Coverage preview: footprint, move, cancellation, validation, strongest, isolated actuals");
    }
    private static void placement(){
        init();var team=Team.sharded;var map=new CoverageMap();var view=new Rect(0,0,1000,1000);
        var preview=new CoveragePreview(map);var mode=preview.mode;
        var small=(OverdriveProjector)Blocks.overdriveProjector;var dome=(OverdriveProjector)Blocks.overdriveDome;
        var mender=(MendProjector)Blocks.mender;var mend=(MendProjector)Blocks.mendProjector;
        check(Core.settings.getBool("va-auto-coverage"),"auto coverage default");
        var live=add(small,0,0);live.efficiency=0;live.power.status=0;
        var target=add(Blocks.graphitePress,20,0);var outer=add(Blocks.graphitePress,small.range+16,0);
        map.refresh(team,false);preview.includeLive(team,view);
        check(!mode.canSwitch(false)&&!mode.canSwitch(true)&&Coverage.speedLegend(map,false)[1][0].isEmpty(),"locked boosters hidden");
        check(!Coverage.legend(map,false,false).contains("布")&&!map.sources.get(live).status(false).contains("布"),"no locked supply hints");
        eq(mode.radius(small),small.range,"no phase");eq(mode.radius(mender),mender.range,"no silicon");
        eq(preview.predicted(target),1.5f,"offline projector still reaches existing building");
        eq(preview.predicted(outer),1,"locked phase cannot extend");
        var fill=new arc.graphics.Color();Coverage.speedFill(map,preview,target,.42f,fill);
        check(fill.equals(arc.graphics.Color.valueOf("42dbff").a(.42f)),"offline pulsing blue");
        mode.silicon=true;eq(mode.radius(mender),mender.range+mender.phaseRangeBoost,"small mend silicon");
        eq(mode.radius(mend),mend.range,"large repair needs fabric");
        mode.phase=true;eq(mode.radius(mend),mend.range+mend.phaseRangeBoost,"large repair phase");
        eq(mode.radius(small),small.range+small.phaseRangeBoost,"projector phase radius");
        eq(mode.speed(dome),dome.speedBoost,"dome unchanged");
        preview.clear();preview.includeLive(team,view);eq(preview.predicted(outer),2.25f,"outer phase coverage");
        mode.enhanced=false;preview.clear();preview.includeLive(team,view);
        eq(preview.predicted(outer),1,"manual base radius");eq(mode.radius(mender),mender.range,"manual base repair");
        var ghost=new mindustry.entities.units.BuildPlan(64,62,0,Blocks.graphitePress);
        preview.add(team,view,ghost,q->true);int key=Point2.pack(64,62);
        check(preview.targets.get(key)==ghost.block,"target preview");
        eq(preview.predicted(key,ghost.block),1.5f,"planned factory near unpowered source");
        eq(preview.predicted(Point2.pack(20,20),ghost.block),1,"uncovered plan is red");
        var c=(mindustry.world.blocks.ConstructBlock.ConstructBuild)add(mindustry.world.blocks.ConstructBlock.get(3),0,0);
        c.current=dome;c.wasConstructing=true;c.tile=new mindustry.world.Tile(62,62);
        preview.construction(team,view,c);eq(preview.predicted(key,ghost.block),2.5f,"unfinished dome reaches ghost");
        eq(preview.predicted(target),2.5f,"unfinished dome reaches existing target");
        check(!CoverageMap.eligible(c,false),"construction excluded from real counts");
        preview.clear();c.current=Blocks.multiPress;preview.construction(team,view,c);
        check(preview.targets.size==1&&preview.plans.size==0,"unfinished factory is a predicted target");
        preview.clear();c.activeDeconstruct=true;preview.construction(team,view,c);
        check(preview.targets.isEmpty(),"deconstruction excluded");
        check(CoveragePreview.covers(12,12,4,10,true)&&!CoveragePreview.covers(12,12,4,10,false),"square vs circle");
        check(!CoveragePreview.covers(14,0,4,10,true),"tangent footprint excluded");
        System.out.println("PASS: automatic coverage, unlocks, selected radius, pulsing plans and construction");
    }
    private static void repairs(){
        init();Time.time=100;
        var team=Team.sharded;var map=new CoverageMap();var preview=new CoveragePreview(map);
        var view=new Rect(0,0,1000,1000);
        var small=(MendProjector)Blocks.mender;var mend=(MendProjector)Blocks.mendProjector;
        var regen=(RegenProjector)Blocks.regenProjector;
        eq(RepairRates.rate(small,0),1.2f,"mender /s");eq(RepairRates.rate(small,1),2.4f,"silicon /s");
        eq(RepairRates.rate(mend,0),2.64f,"projector /s");eq(RepairRates.rate(mend,1),6.24f,"fabric /s");
        eq(RepairRates.rate(regen,0),4,"regen /s");eq(RepairRates.rate(regen,1),8,"regen fabric /s");
        var target=add(Blocks.copperWall,0,0);
        var a=(MendProjector.MendBuild)add(small,8,0);a.heat=1;
        var b=(MendProjector.MendBuild)add(mend,0,16);b.heat=1;b.phaseHeat=1;
        var r=add(regen,-24,0);var r2=add(regen,0,-24);r2.optionalEfficiency=1;
        map.refresh(team,true);eq(map.repair(target),1.2f+6.24f+8,"full HP capacity: circle sum plus best square");
        target.health-=20;check(map.healing(target),"repair active");
        a.efficiency=.5f;a.heat=.75f;eq(RepairRates.live(a),.45f,"heat times efficiency");
        a.applyBoost(2,60);eq(RepairRates.live(a),.9f,"accelerated charger");
        b.healSuppressionTime=200;eq(map.repair(b),0,"suppressible target");b.healSuppressionTime=0;
        r.efficiency=r2.efficiency=a.efficiency=b.efficiency=0;
        map.local(team,true,view);eq(map.repair(target),0,"offline actual");
        preview.begin(true);preview.mode.silicon=preview.mode.phase=true;
        var ghost=new mindustry.entities.units.BuildPlan(62,62,0,Blocks.graphitePress);int pos=Point2.pack(62,62);
        preview.add(team,view,ghost,q->true);preview.includeLive(team,view);
        eq(preview.ghostRates.get(pos,-1),4.8f+6.24f+8,"offline to ghost, projected optional inputs");
        check(preview.improvesRepair(target),"offline source reaches damaged building");
        var fill=new arc.graphics.Color();Coverage.repairFill(map,preview,target,.38f,fill);
        eq(fill.a,.38f,"repair pulses");eq(map.repair(target),0,"forecast cannot change actual");
        init();map.refresh(team,true);preview.begin(true);
        var c=(mindustry.world.blocks.ConstructBlock.ConstructBuild)add(mindustry.world.blocks.ConstructBlock.get(2),0,0);
        c.current=mend;c.wasConstructing=true;c.tile=new mindustry.world.Tile(64,62);
        preview.construction(team,view,c);preview.add(team,view,ghost,q->true);
        preview.includeLive(team,view);eq(preview.ghostRates.get(pos,-1),6.24f,"construction to blueprint");
        preview.begin(true);c.current=Blocks.graphitePress;preview.construction(team,view,c);
        for(int i=0;i<18;i++)preview.add(team,view,new mindustry.entities.units.BuildPlan(59+i%6*2,57+i/6*2,0,mend),q->true);
        preview.includeLive(team,view);float rate=preview.ghostRates.get(Point2.pack(64,62),-1);
        check(rate>100&&Coverage.percent(rate).equals("112.32%"),"no 100% cap: "+rate);
        preview.begin(true);preview.add(team,view,ghost,q->true);preview.includeLive(team,view);
        eq(preview.ghostRates.get(pos,-1),0,"cancel clears estimated repairs");
        System.out.println("PASS: repair per second, circle sum, square max, >100%, suppression, unfinished and offline");
    }
    private static void intent(Block booster,Block repair){
        var intent=new CoverageIntent();var held=new Seq<BuildPlan>();var queue=new Queue<BuildPlan>();
        var speed=CoverageTabs.Page.SPEED;var heal=CoverageTabs.Page.REPAIR;
        java.util.function.Function<Block,CoverageIntent.Action> select=b->intent.observe(b,held,queue,80,80,true);
        check(select.apply(Blocks.overdriveProjector)==SPEED,"select projector");
        intent.opened(speed,false);intent.close();
        queue.addLast(new BuildPlan(10,10,0,Blocks.overdriveProjector));
        check(select.apply(Blocks.overdriveProjector)==KEEP&&select.apply(null)==KEEP,"manual close consumes placement");
        check(select.apply(booster)==SPEED,"fresh selection of modded projector");
        intent.opened(speed,false);
        check(select.apply(Blocks.powerNode)==KEEP,"selecting support does not leave");
        queue.addLast(new BuildPlan(14,12,0,Blocks.powerNode));
        check(select.apply(null)==KEEP,"nearby power");
        for(int i=0;i<500;i++)check(intent.observe(null,held,queue,900,900,true)==KEEP,"inspect anywhere without timeout");
        check(intent.observe(Blocks.graphitePress,held,queue,900,900,true)==KEEP,"no exit for distant hover alone");
        queue.addLast(new BuildPlan(110,110,0,Blocks.graphitePress));
        check(select.apply(Blocks.graphitePress)==CLOSE,"commit distant work");intent.close();
        held.add(new BuildPlan(10,10,0,Blocks.overdriveDome));held.add(new BuildPlan(12,10,0,Blocks.microProcessor));
        held.add(new BuildPlan(13,10,0,Blocks.conveyor));held.add(new BuildPlan(14,10,0,Blocks.powerNode));
        check(select.apply(null)==SPEED,"projector schematic with logistics, power and logic");
        intent.opened(speed,false);intent.close();held.first().x=23;
        check(select.apply(null)==KEEP,"moving dismissed schematic");
        held.clear();queue.addLast(new BuildPlan(23,10,0,Blocks.overdriveDome));
        check(select.apply(null)==KEEP,"paste on release does not reopen");
        held.add(new BuildPlan(11,10,0,Blocks.overdriveDome));held.add(new BuildPlan(10,10,0,Blocks.siliconSmelter));
        check(select.apply(null)==KEEP,"factory schematic with incidental dome");
        for(var p:held)queue.addLast(p);held.clear();
        check(select.apply(null)==KEEP,"factory paste also ignored");
        var far=new BuildPlan(90,90,0,Blocks.overdriveDome);queue.addLast(far);
        check(select.apply(null)==SPEED,"new placement without selection");intent.opened(speed,false);
        queue.addLast(new BuildPlan(93,90,0,Blocks.conveyor));
        check(select.apply(Blocks.conveyor)==KEEP,"feed material by placed dome, not cursor");
        queue.addLast(new BuildPlan(190,190,0,booster));check(select.apply(null)==KEEP,"continuous placement updates location");
        queue.addLast(new BuildPlan(192,191,0,Blocks.powerNode));check(select.apply(null)==KEEP,"supply second projector");
        queue.addLast(queue.removeFirst());check(select.apply(null)==KEEP,"reordering existing plans is not a transfer");
        intent.opened(CoverageTabs.Page.RADAR,true);
        queue.addLast(new BuildPlan(500,500,0,Blocks.copperWall));
        check(select.apply(repair)==KEEP&&select.apply(booster)==KEEP,"manual tab owns selection and transfer");
        intent.close();check(select.apply(booster)==KEEP,"same held block stays dismissed");
        for(Block source:new Block[]{Blocks.mender,Blocks.mendProjector,Blocks.regenProjector,repair}){
            check(select.apply(source)==REPAIR,"select repair: "+source);intent.opened(heal,false);
            check(select.apply(source)==KEEP,"still holding repair: "+source);
            queue.addLast(new BuildPlan(8,8,0,source));
            check(select.apply(null)==CLOSE,"deselect closes repair even with queued work: "+source);intent.close();
            check(select.apply(null)==KEEP,"queued repair does not reopen coverage");
        }
        check(select.apply(Blocks.mender)==REPAIR,"reselect after cancellation");intent.opened(heal,false);
        check(select.apply(Blocks.regenProjector)==REPAIR,"switch directly between repair blocks");
        check(select.apply(Blocks.copperWall)==CLOSE,"ordinary block closes automatic repair");intent.close();
        check(select.apply(repair)==REPAIR,"repair subclass");intent.opened(heal,false);
        check(select.apply(booster)==SPEED,"switch straight to overdrive instead of closing");intent.opened(speed,false);intent.close();
        check(select.apply(Blocks.mendProjector)==REPAIR,"new repair selection");intent.opened(heal,false);intent.close();
        check(select.apply(Blocks.mendProjector)==KEEP,"manual dismissal consumes held repair");
        intent.opened(heal,true);
        check(select.apply(null)==KEEP&&select.apply(Blocks.copperWall)==KEEP,"manual repair can inspect coverage empty-handed");intent.close();
        queue.addLast(new BuildPlan(8,8,0,booster));
        check(intent.observe(booster,held,queue,0,0,false)==KEEP&&select.apply(booster)==KEEP,"disabled selection and plan consumed");
        intent.reset();check(select.apply(null)==KEEP,"old queue is not new placement after reset");
        check(select.apply(Blocks.overdriveDome)==SPEED,"start new project");intent.opened(speed,false);
        queue.addLast(new BuildPlan(10,10,0,Blocks.overdriveDome));
        check(select.apply(Blocks.overdriveDome)==KEEP,"commit initial location");
        check(intent.observe(Blocks.overdriveDome,held,queue,800,800,true)==KEEP,"inspect distant site while holding");
        var removal=new BuildPlan(100,100,0,Blocks.graphitePress);removal.breaking=true;queue.addLast(removal);
        check(select.apply(null)==KEEP,"teardown is not construction");
        queue.addLast(new BuildPlan(100,100,0,Blocks.graphitePress));
        check(select.apply(Blocks.graphitePress)==CLOSE,"hover cannot overwrite committed location");
        intent.opened(speed,true);
        check(select.apply(Blocks.mender)==KEEP,"manual hotkey page also wins against repair");
        System.out.println("PASS: coverage construction intent, manual ownership, schematics, queue and distance");
    }
    private static final class Troop extends UnitEntity {
        Troop(UnitType type){
            set(type,new CommandAI());team=Team.sharded;set(100,100);health=maxHealth=100;
        }
        @Override public boolean isAdded(){return true;}
    }
    private static void opening(){
        init();
        var tabs=new CoverageTabs(true,true,true);
        var speed=CoverageTabs.Page.SPEED;var radar=CoverageTabs.Page.RADAR;
        var repair=CoverageTabs.Page.REPAIR;var guns=CoverageTabs.Page.TURRETS;
        var intent=new CoverageIntent();var plans=new Seq<BuildPlan>();var own=Team.sharded;
        var gun=add(Blocks.duo,0,0);gun.tile.build=gun;
        check(intent.opening(tabs,null,plans,own,gun,null)==speed,"friendly turret");
        gun.team=Team.derelict;
        check(intent.opening(tabs,null,plans,own,gun,null)==speed,"derelict turret");
        gun.team=Team.crux;
        check(intent.opening(tabs,null,plans,own,gun,null)==guns,"pointing at an enemy turret");
        fogControl=new mindustry.game.FogControl();state.rules.fog=state.rules.staticFog=true;
        check(gun.inFogTo(own)&&!gun.isDiscovered(own),"fixture: turret unseen and undiscovered");
        check(intent.opening(tabs,null,plans,own,gun,null)==guns,"pointing at an undiscovered enemy turret");
        for(Block block:new Block[]{Blocks.mender,Blocks.regenProjector,Blocks.copperWall,Blocks.duo,Blocks.forceProjector,
                                     Blocks.overdriveDome,Blocks.radar}){
            var expected=block==Blocks.overdriveDome?speed:block==Blocks.radar?radar:repair;
            check(intent.opening(tabs,block,plans,own,gun,null)==expected,"held beats enemy: "+block);
            plans.add(new BuildPlan(1,1,0,block));
            check(intent.opening(tabs,null,plans,own,gun,null)==expected,"schematic beats enemy: "+block);
            plans.clear();
        }
        plans.add(new BuildPlan(1,1,0,Blocks.copperWall),new BuildPlan(4,4,0,Blocks.radar),
            new BuildPlan(7,7,0,Blocks.overdriveProjector));
        check(intent.opening(tabs,null,plans,own,gun,null)==speed,"mixed schematic uses fixed priority");
        check(intent.opening(new CoverageTabs(false,true,true),null,plans,own,gun,null)==radar,"skip unavailable projector");
        plans.peek().breaking=true;
        check(intent.opening(tabs,null,plans,own,gun,null)==radar,"ignore removal");
        plans.clear();
        check(intent.opening(new CoverageTabs(true,true,false),Blocks.duo,plans,own,gun,null)==guns,"hidden repair falls through");
        var squad=new Seq<Unit>();var soldier=new Troop(UnitTypes.dagger);squad.add(soldier);
        intent.command(own,true,squad,10);
        check(intent.opening(tabs,null,plans,own,null,null)==speed,"idle selection");
        var ai=(CommandAI)soldier.controller();ai.attackTarget=gun;
        intent.command(own,true,squad,20);
        check(intent.opening(tabs,null,plans,own,null,null)==guns,"commanding an attack");
        check(intent.opening(tabs,Blocks.radar,plans,own,null,null)==radar,"held radar beats attack");
        intent.command(own,false,new Seq<>(),1500);
        check(intent.opening(tabs,null,plans,own,null,null)==guns,"just released command");
        intent.command(own,false,squad,3021);
        check(intent.opening(tabs,null,plans,own,null,null)==speed,"released command expires despite stale selection");
        intent.command(own,true,squad,3100);intent.command(Team.green,false,squad,3101);
        check(intent.opening(tabs,null,plans,own,null,null)==speed,"switching teams forgets the attack");
        intent.command(own,true,squad,3200);intent.reset();
        check(intent.opening(tabs,null,plans,own,null,null)==speed,"world reset forgets the attack");
        class CountingIndex extends mindustry.ai.BlockIndexer {
            int queries;
            @Override public void allBuildings(float x,float y,float radius,arc.func.Cons<Building> found){
                queries++;super.allBuildings(x,y,radius,found);
            }
        }
        var buildings=new CountingIndex();indexer=buildings;
        var enemy=new Troop(UnitTypes.dagger);enemy.team=Team.crux;enemy.set(150,100);
        var data=enemy.team.data();state.teams.present.add(data);
        var units=new QuadTree<Unit>(new Rect(0,0,1000,1000)){
            int queries;
            @Override public void intersect(float x,float y,float w,float h,arc.func.Cons<Unit> found){
                queries++;super.intersect(x,y,w,h,found);
            }
        };
        data.unitTree=units;units.insert(enemy);
        check(enemy.inFogTo(own),"fixture: enemy unit in fog");
        check(intent.opening(tabs,null,plans,own,null,soldier)==guns,"piloting a fighter near enemy units in fog");
        soldier.set(900,900);
        check(intent.opening(tabs,null,plans,own,null,soldier)==speed,"pilot far from enemy units");
        ai.attackTarget=null;ai.targetPos=new Vec2(800,800);
        intent.command(own,true,squad,3210);
        check(intent.opening(tabs,null,plans,own,null,null)==speed,"moving within a safe area");
        ai.targetPos.set(180,100);intent.command(own,true,squad,3220);
        check(intent.opening(tabs,null,plans,own,null,null)==guns,"advance toward enemy in fog");
        ai.targetPos.set(800,800);intent.command(own,false,squad,3230);
        check(intent.opening(tabs,null,plans,own,null,null)==guns,"retain the issued destination after release");
        var advancing=new Troop(UnitTypes.mace);
        var front=new Vec2(180,100);((CommandAI)advancing.controller()).targetPos=front;
        squad.add(advancing);
        int before=buildings.queries+units.queries;
        for(int i=0;i<5;i++)intent.command(own,true,squad,3231+i);
        check(buildings.queries+units.queries==before,"observing moves does not query enemy units or buildings");
        check(intent.opening(tabs,null,plans,own,null,null)==guns,"safe first, advance second");
        check(buildings.queries+units.queries>before,"opening checks the destinations");
        front.set(850,850);intent.command(own,false,squad,3236);
        check(intent.opening(tabs,null,plans,own,null,null)==guns,"release snapshots all destinations by value");
        intent.command(own,true,squad,3237);
        check(intent.opening(tabs,null,plans,own,null,null)==speed,"new safe moves replace all old destinations");
        front.set(180,100);squad.reverse();intent.command(own,true,squad,3238);
        check(intent.opening(tabs,null,plans,own,null,null)==guns,"advance first, safe second");
        var hauler=new Troop(UnitTypes.flare);hauler.stack.set(Items.copper,5);
        ((CommandAI)hauler.controller()).targetPos=new Vec2(150,100);
        intent.command(own,true,Seq.with(hauler),3240);
        check(intent.opening(tabs,null,plans,own,null,hauler)==speed,"armed hauler replaces recent advance");
        for(var type:new UnitType[]{UnitTypes.alpha,UnitTypes.mono,UnitTypes.poly,UnitTypes.mega,UnitTypes.oct}){
            var support=new Troop(type);((CommandAI)support.controller()).targetPos=new Vec2(150,100);
            intent.command(own,true,Seq.with(support),3300);
            check(intent.opening(tabs,null,plans,own,null,support)==speed,"support near an enemy: "+type);
        }
        data.buildingTree=new QuadTree<>(new Rect(0,0,1000,1000));indexer.addIndex(gun.tile);
        soldier.set(550,500);
        check(intent.opening(tabs,null,plans,own,null,soldier)==guns,"piloting a fighter near an undiscovered building");
        check(state.rules.fog&&state.rules.staticFog&&!gun.isDiscovered(own)&&enemy.inFogTo(own),"leave fog untouched");
        System.out.println("PASS: manual opening, construction priority, combat selection, release and nearby enemies");
    }
    private static void tabs(){
        init();
        var speed=CoverageTabs.Page.SPEED;var radar=CoverageTabs.Page.RADAR;var repair=CoverageTabs.Page.REPAIR;
        var s=new CoverageTabs(true,false,true);var e=new CoverageTabs(false,true,true);
        var both=new CoverageTabs(true,true,true);var only=new CoverageTabs(false,false,true);
        var turrets=CoverageTabs.Page.TURRETS;
        check(s.order().equals(java.util.List.of(speed,repair,turrets))&&s.first()==speed,"S order");
        check(e.order().equals(java.util.List.of(radar,repair,turrets))&&e.first()==radar&&!e.enabled(speed),"E default radar, speed hidden");
        check(both.order().equals(java.util.List.of(speed,radar,repair,turrets))&&both.first()==speed,"mixed order");
        check(only.first()==repair&&!only.enabled(speed)&&only.order().equals(java.util.List.of(repair,turrets)),"repair fallback");
        var none=new CoverageTabs(false,false,false);
        check(none.first()==turrets&&none.order().equals(java.util.List.of(turrets)),"turrets usable without any build unlocks");
        var intent=new CoverageIntent();intent.opened(turrets,true);
        check(intent.observe(Blocks.mender,new Seq<>(),new Queue<>(),0,0,true)==KEEP,"manual gun filter owns the view");
        var mode=new CoverageMode();
        var preview=new CoveragePreview(new CoverageMap());preview.beginRadar();
        var view=new Rect(0,0,100,100);var plan=new mindustry.entities.units.BuildPlan(14,5,0,Blocks.radar);
        eq(mode.radius(Blocks.radar),Blocks.radar.fogRadius*tilesize,"maximum radius, not warmup");
        preview.add(Team.sharded,view,plan,q->true);
        preview.add(Team.sharded,view,new mindustry.entities.units.BuildPlan(5,5,0,Blocks.copperWall),q->true);
        check(preview.plans.size==1&&preview.targets.isEmpty()&&preview.hits.isEmpty()&&preview.ghostRates.isEmpty(),"off-camera radar only, no per-building targets");
        preview.begin(false);check(preview.plans.isEmpty(),"clear radar when switching back");
        state.rules.planet=Planets.serpulo;state.rules.env=Planets.serpulo.defaultEnv;
        check(CoverageTabs.current().equals(s),"Serpulo menu: "+CoverageTabs.current());
        state.rules.planet=Planets.erekir;state.rules.env=Planets.erekir.defaultEnv;state.rules.fog=true;
        check(CoverageTabs.current().equals(e),"Erekir menu: "+CoverageTabs.current());
        state.rules.bannedBlocks.add(Blocks.radar);
        check(CoverageTabs.current().equals(only),"map ban removes radar");
        var variant=new Radar("test-radar"){ {fogRadius=73;} };
        variant.buildVisibility=mindustry.world.meta.BuildVisibility.shown;
        variant.shownPlanets.add(Planets.erekir);
        check(CoverageTabs.current().equals(e),"available radar subclass replaces banned original");
        eq(mode.radius(variant),73*tilesize,"variant maximum");
        var booster=new OverdriveProjector("test-booster"){};
        booster.buildVisibility=mindustry.world.meta.BuildVisibility.shown;
        booster.shownPlanets.add(Planets.erekir);
        check(CoverageTabs.current().equals(both),"mixed menu with modded overdrive");
        intent(booster,new MendProjector("test-repair"){});
        System.out.println("PASS: coverage menu, priority, automatic repair ownership and maximum radar plans");
    }
    public static void main(String[] args){
        check(!new Coverage().active(),"safe before game content and graphics initialization");
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();run();compareIndexer();preview();placement();repairs();opening();tabs();
    }
}
