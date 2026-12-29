package viola;

import arc.Core;
import arc.Events;
import arc.mock.*;
import arc.struct.Seq;
import mindustry.ai.types.CommandAI;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.gen.Groups;
import mindustry.net.Net;
import mindustry.world.Block;
import mindustry.world.blocks.storage.CoreBlock;
import static mindustry.Vars.*;

/** Real CommandAI and native building damage dispatch on an in-memory map. */
public final class BattleTargetsChecks {
    static final Team us=Team.sharded,enemy=Team.crux;
    static final BattleTargets targets=new BattleTargets();
    static final Seq<Unit> selected=new Seq<>();
    static boolean hidden;
    static class Soldier extends UnitEntity {
        Soldier(){set(UnitTypes.dagger,new CommandAI());team=us;health=maxHealth=100;}
        @Override public boolean isAdded(){return true;}
    }
    static Building place(Block type,int x,Team team){
        Building b=type instanceof CoreBlock core?core.new CoreBuild(){
            @Override public boolean inFogTo(Team t){return hidden;}
        }:type==Blocks.duo?type.newBuilding():new Building(){@Override public boolean inFogTo(Team t){return hidden;}};
        b.create(type,team);
        b.tile=world.tile(x,10);b.tile.build=b;b.tile.updateBlockReference(type);
        b.x=b.tile.worldx();b.y=b.tile.worldy();b.health=b.maxHealth=1000;
        return b;
    }
    static void frame(double tick,Building hover,Building... expected){
        state.tick=tick;targets.update(selected,us,tick,!selected.isEmpty(),hover);
        assert targets.cores().size()==expected.length:"core count at "+tick;
        for(int i=0;i<expected.length;i++){
            var bar=targets.cores().get(i);
            assert bar.building()==expected[i]&&bar.hp()==expected[i].health:"identity/health at "+tick;
        }
    }
    static float sample(Building b,double tick,float hp){
        b.health=hp;frame(tick,b);var bar=targets.hover();
        assert bar.building()==b&&bar.hp()==hp&&bar.max()==b.maxHealth;
        return bar.trail();
    }
    static void hover(){
        var b=place(Blocks.copperWall,5,enemy);
        assert sample(b,0,950)==950;
        assert sample(b,1,600)==950&&sample(b,5,600)==950;
        float mid=sample(b,22,600);assert mid>600&&mid<950&&sample(b,22,600)==mid;
        assert sample(b,23,720)==600:"heal reverses damage";
        assert sample(b,60,720)==720;
        for(int i=1;i<=45;i++)sample(b,60+i,720-i);
        assert targets.hover().trail()<708:"sustained hits do not restart hold";
        boolean caught=false;
        for(int i=1;i<=60;i++){
            float hp=i%2==1?700:650;
            if(sample(b,105+i,hp)==hp)caught=true;
        }
        assert caught:"reversals cannot extend a cycle forever";
        b.maxHealth=2000;assert sample(b,166,1200)==1200;
        assert sample(b,500,100)==100;
        frame(501,null);assert targets.hover()==null;
        assert sample(b,502,900)==900;
        for(var team:new Team[]{us,Team.derelict}){
            b.team=team;frame(503,b);assert targets.hover()==null;
        }
        b.team=enemy;hidden=true;assert sample(b,504,900)==900;
        fogControl=null;assert sample(b,504,860)==900;hidden=false;
        b.tile.build=null;targets.beforeDraw(us);assert targets.hover()==null;
        frame(505,b);assert targets.hover()==null;
    }
    static void orders(Building a,Building b){
        var one=new Soldier();var two=new Soldier();selected.add(one,two);
        frame(510,b);assert targets.hover()==null:"hover alone is not an attack";
        one.command().commandTarget(b);frame(511,null,b);
        two.command().commandTarget(a);frame(512,null,b,a);
        b.team=Team.green;targets.beforeDraw(us);
        assert targets.cores().size()==1&&targets.cores().get(0).building()==a:"capture before draw compacts both layers";
        b.team=enemy;
        selected.reverse();frame(513,null,b,a);selected.clear();frame(514,null,b,a);
        one.command().commandTarget(a);frame(515,null,a);
        one.dead=true;two.command().clearCommands();frame(516,null);
        selected.add(two);two.command().commandTarget(a);frame(517,null,a);
        hidden=true;frame(518,null,a);a.health=800;frame(519,null,a);
        assert Battle.forecastTarget(a,us):"hidden core keeps hotkey hint";hidden=false;
        assert targets.cores().get(0).trail()==1000:"continuous history under fog";
        a.team=Team.green;frame(520,null);frame(521,null);
        two.command().commandTarget(b);frame(522,null,b);
        two.team=enemy;frame(523,null);selected.clear();a.team=enemy;
        var delayed=new Soldier();selected.add(delayed);frame(523,null);selected.clear();
        delayed.command().commandTarget(b);frame(524,null,b);
        delayed.dead=true;frame(524,null);
    }
    static void hit(Building target,Entityc owner,Team team){
        var bullet=Bullet.create();bullet.team=team;bullet.owner=owner;
        target.damage(bullet,team,30);
    }
    static void combat(Building a,Building b){
        var unit=new Soldier();var turret=place(Blocks.duo,30,us);
        hit(a,unit,Team.green);frame(524,null);
        hidden=true;hit(b,turret,us);frame(525,null,b);hidden=false;targets.reset();
        hit(a,unit,us);frame(526,null,a);
        float start=a.health;assert targets.cores().get(0).trail()==start;
        hit(b,turret,us);a.health+=10;frame(527,null,a,b);
        assert targets.cores().get(0).trail()==start;
        for(int i=0;i<400;i++)frame(527,null,a,b);
        frame(700,null,a,b);hit(b,turret,us);frame(850,null,b);
        b.team=Team.green;frame(851,null);b.team=enemy;
        hit(b,turret,us);frame(852,null,b);hidden=true;frame(853,null,b);hidden=false;frame(854,null,b);
        hit(b,turret,us);frame(855,null,b);b.tile.build=null;frame(856,null);
        assert !Battle.forecastTarget(b,us):"removed core cannot be forecast";
        hit(a,unit,us);frame(857,null,a);frame(0,null);
        hit(a,unit,us);frame(1,null,a);Events.fire(new ResetEvent());assert targets.cores().isEmpty();
        hit(a,unit,us);targets.reset();frame(2,null);
        hit(a,unit,us);frame(3,null,a);a.team=us;frame(4,null);a.team=enemy;
        hit(a,unit,us);frame(5,null,a);targets.update(null,Team.green,6,false,null);
        assert targets.cores().isEmpty();
        frame(7,null);hit(a,unit,us);frame(7,null,a);frame(306,null,a);frame(307,null);
    }
    public static void main(String[] args){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();Core.files=new MockFiles();
        Groups.init();content=new ContentLoader();state=new GameState();world=new World();net=new Net(null);
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();world.resize(50,30).fill();
        player=Player.create();player.team(us);state.set(GameState.State.playing);
        fogControl=new FogControl();indexer=new mindustry.ai.BlockIndexer();state.rules.fog=true;
        targets.install();targets.install();
        var a=place(Blocks.coreShard,10,enemy);var b=place(Blocks.coreShard,20,enemy);
        hover();orders(a,b);fogControl=new FogControl();combat(a,b);
        System.out.println("PASS: battle targets, native damage, orders, fog, capture, pause, bidirectional trails");
    }
}
