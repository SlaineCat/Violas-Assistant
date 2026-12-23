package viola;

import arc.Core;
import arc.math.geom.*;
import arc.mock.*;
import arc.util.Time;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.Team;
import mindustry.gen.Building;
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
        check(Coverage.previewAlpha(900)-Coverage.previewAlpha(0)>.5f,"visible pulse amplitude");
        eq(last,Coverage.previewAlpha(0),"repeating fill");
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
            check(java.util.Arrays.deepEquals(Coverage.speedLegend(map),new String[][]{{"未加速","小超 ×1.5"},{"布超 ×2.25","大超 ×2.5"}}),"short 2x2 tiers");
            check(Coverage.hint().equals("[lightgray]指向建筑……[]"),"short grey hint");
            check(Brief.notice("selected","original").isEmpty()&&!Brief.notice("first","original").isEmpty(),"suppress obvious success, keep missing target");
            Core.settings.put(Brief.key,false);
            check(!Brief.on()&&Brief.text("short","full").equals("full")&&Brief.notice("selected","original").equals("original"),"opt out immediately");
            check(Coverage.hint().equals("[lightgray]指向己方建筑看状态，指向投影器看供给和范围[]"),"full hint");
            check(java.util.Arrays.deepEquals(Coverage.speedLegend(map),new String[][]{{"未加速","超速投影 ×1.5"},{"超速投影（相织布） ×2.25","超速穹顶 ×2.5"}}),"two rows of speed labels");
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
        check(map.waiting(target)&&!ghosts.improves(target),"live dome pending is not a ghost gain");
        Coverage.speedFill(map,ghosts,target,.8f,fill);
        check(fill.equals(arc.graphics.Color.valueOf("ffa04d").a(.61f)),"equal plan preserves pending fill");
        target.applyBoost(3.2f,60);eq(ghosts.predicted(target),3.2f,"no predicted downgrade");
        ghosts.clear();plan.x=10;ghosts.add(team,view,plan,q->true);
        check(ghosts.hits.isEmpty(),"same plan moved, no stale targets");
        plan.x=62;ghosts.add(team,view,plan,q->false);plan.breaking=true;ghosts.add(team,view,plan,q->true);
        check(ghosts.hits.isEmpty(),"invalid and breaking ignored");
        System.out.println("PASS Coverage preview: footprint, move, cancellation, validation, strongest, isolated actuals");
    }
    public static void main(String[] args){
        check(!new Coverage().active(),"safe before game content and graphics initialization");
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();run();compareIndexer();preview();
    }
}
