package viola;

import arc.Core;
import arc.mock.*;
import arc.struct.Seq;
import mindustry.ai.types.CommandAI;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.Team;
import mindustry.game.FogControl;
import mindustry.gen.*;
import mindustry.gen.Groups;
import mindustry.world.*;
import mindustry.world.blocks.defense.ForceProjector.ForceBuild;
import mindustry.world.blocks.units.UnitFactory.UnitFactoryBuild;
import static mindustry.Vars.*;
import static viola.BattleForecastModel.*;

final class BattleForecastChecks {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static void run(){
        // World coordinates; all weapons fire once per second in these fixtures.
        Squad line=new Squad(10,100,300,0,60,80,10);
        Squad sniper=new Squad(10,100,300,0,60,200,10);
        Gun tower=new Gun(60,0,80,0,100,new float[]{75},new float[]{10});
        Field bare=new Field(new Squad[]{line},new Gun[0],new Arrival[0],1000,0,0);
        var clean=bare.fight(Mode.rush,10);
        check(clean.taken()&&clean.seconds()>=12&&clean.loss()==0,"approach then attack");
        check(bare.need(Mode.rush,0)==1,"smallest force on an open route");
        Field defended=new Field(bare.squads(),new Gun[]{tower},new Arrival[0],1000,0,0);
        var rush=defended.fight(Mode.rush,10);
        var clear=defended.fight(Mode.clear,10);
        check(!rush.taken()&&clear.taken()&&clear.loss()<rush.loss(),"attrition reduces output; destroyed gun stops firing");
        check(defended.need(Mode.rush,0)>10,"additional troops for frontal assault");
        check(defended.need(Mode.rush,.85f)>defended.need(Mode.rush,.7f),"more reserve for another core");
        Field longRange=new Field(new Squad[]{sniper},defended.guns(),bare.arrivals(),1000,0,0);
        var edge=longRange.fight(Mode.edge,10);
        check(edge.taken()&&edge.loss()==0,"stable range advantage over isolated gun");
        var nearEdge=new Field(new Squad[]{new Squad(10,100,300,0,60,97,10)},defended.guns(),bare.arrivals(),1000,0,0).fight(Mode.edge,10);
        check(nearEdge.taken()&&nearEdge.loss()>0&&nearEdge.loss()<clear.loss(),"small range advantage still risks hits");
        var damaged=new Field(bare.squads(),bare.guns(),bare.arrivals(),500,0,20,1000);
        check(damaged.fight(Mode.rush,10).seconds()>new Field(bare.squads(),bare.guns(),bare.arrivals(),500,0,20).fight(Mode.rush,10).seconds(),"rebuild HP while approaching");
        Field shielded=new Field(bare.squads(),bare.guns(),new Arrival[]{new Arrival(9,new float[]{20})},1000,500,10);
        var delayed=shielded.fight(Mode.rush,10);
        check(delayed.seconds()>clean.seconds()&&delayed.loss()>0,"shield, heal and delayed reinforcement");
        Field mixed=new Field(new Squad[]{line,sniper},new Gun[]{new Gun(60,0,80,0,100,new float[]{75,0},new float[]{10,10})},bare.arrivals(),1000,0,0);
        check(mixed.fight(Mode.rush,20).taken(),"mixed range and target restrictions");
        Field stalled=new Field(bare.squads(),bare.guns(),bare.arrivals(),1000000,0,100000);
        check(stalled.need(Mode.rush,0)==0&&stalled.fight(Mode.rush,10).seconds()==limit,"bounded stalled attack");
        check(bare.fight(Mode.rush,10).equals(clean),"snapshot reusable");
    }
    static final class Soldier extends UnitEntity {
        Soldier(mindustry.type.UnitType type){set(type,new CommandAI());team=Team.sharded;health=maxHealth=100;set(100,80);}
        public boolean isAdded(){return true;}
        public boolean inFogTo(Team team){return state.rules.fog;}
    }
    static Building place(Block block,int x){
        var b=block.newBuilding().create(block,Team.crux);
        b.tile=world.tile(x,10);b.tile.build=b;b.tile.updateBlockReference(block);
        b.x=b.tile.worldx();b.y=b.tile.worldy();b.health=b.maxHealth=1000;
        Groups.build.add(b);return b;
    }
    static void reports(){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();
        Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();world.tiles=new Tiles(36,36);
        for(int x=0;x<36;x++)for(int y=0;y<36;y++)world.tiles.set(x,y,new Tile(x,y,Blocks.stone,Blocks.air,Blocks.air));
        var core=place(Blocks.coreShard,20);var fire=new BattleFire();
        for(var type:new mindustry.type.UnitType[]{UnitTypes.corvus,UnitTypes.omura}){
            var unit=new Soldier(type);unit.x=core.x+800;
            var snapshot=new BattleForecast.Snapshot(core,Team.sharded);
            snapshot.select(Seq.with(unit));
            var s=snapshot.field().squads()[0];
            var gun=new Gun(100,0,120,0,50,new float[]{100},new float[]{s.dps()});
            var field=new Field(new Squad[]{s},new Gun[]{gun},new Arrival[0],300,0,0);
            var outcome=field.fight(Mode.edge,1);
            check(outcome.taken()&&outcome.loss()==0,type.name+" uses real ground range: "+s+" "+outcome);
        }
        Seq<Unit> selected=new Seq<>();selected.add(new Soldier(UnitTypes.mono));
        check(new BattleForecast.Snapshot(core,Team.sharded).report(selected,fire).get(0).contains("没有"),"no ground attack");
        selected.add(new Soldier(UnitTypes.dagger));
        var first=new BattleForecast.Snapshot(core,Team.sharded).report(selected,fire);
        check(first.toString().contains("70%")&&first.toString().contains("未计"),"single core; exclude noncombat unit: "+first);
        state.rules.fog=true;fogControl=null;
        check(first.equals(new BattleForecast.Snapshot(core,Team.sharded).report(selected,fire)),"single-core priority unchanged");
        state.rules.fog=false;
        var other=place(Blocks.coreShard,30);place(Blocks.combustionGenerator,14);
        var mend=place(Blocks.mendProjector,18);mend.enabled=true;mend.efficiency=1;
        var shield=(ForceBuild)place(Blocks.forceProjector,17);shield.broken=false;shield.radscl=1;
        var factory=(UnitFactoryBuild)place(Blocks.groundFactory,23);factory.enabled=true;factory.efficiency=1;factory.currentPlan=0;
        var gun=place(Blocks.duo,16);gun.enabled=true;gun.efficiency=1;gun.handleItem(gun,Items.copper);
        var belt=place(Blocks.conveyor,15);belt.rotation=0;gun.proximity.add(belt);
        var defender=new Soldier(UnitTypes.dagger);defender.team=Team.crux;Groups.unit.add(defender);
        fire.update(Team.sharded,0);
        var second=new BattleForecast.Snapshot(core,Team.sharded);
        var text=second.report(selected,fire).toString();
        check(text.contains("85%")&&second.mend>0&&second.generator!=null,"reserve, healing and generator");
        check(second.shield>0&&second.factories==1&&second.arrivals.size()==2,"mobile threat and active support: "+text);
        check(second.turret==gun&&second.belt==belt&&text.indexOf("断电")<text.indexOf("先拆")&&text.indexOf("先拆")<text.indexOf("断弹"),"direct targets: "+text);
        state.rules.fog=true;
        for(var control:new FogControl[]{null,new FogControl()}){
            fogControl=control;fire.reset();fire.update(Team.sharded,0);
            var fog=new BattleForecast.Snapshot(core,Team.sharded);
            check(text.equals(fog.report(selected,fire).toString()),"identical report with fog");
        }
        other.tile.build=null;defender.team=Team.sharded;gun.team=Team.sharded;
        Core.bundle=new arc.util.I18NBundle(){public java.util.Locale getLocale(){return java.util.Locale.ENGLISH;}};
        Core.settings.put(Brief.key,false);
        var full=new BattleForecast.Snapshot(core,Team.sharded).report(selected,fire);
        check(full.toString().contains("70%")&&full.toString().contains("Guns 0 · Roamers 0")&&full.toString().contains("pathfinding"),"English detailed after capture with fog: "+full);
        check(core.health==1000&&selected.size==2&&selected.get(1).health==100,"read-only report");
    }
    public static void main(String[] args){run();reports();System.out.println("BattleForecastChecks OK");}
}
