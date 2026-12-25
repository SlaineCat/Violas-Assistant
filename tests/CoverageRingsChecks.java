package viola;

import arc.Core;
import arc.func.*;
import arc.graphics.g2d.*;
import arc.math.geom.Rect;
import arc.mock.*;
import mindustry.ai.BlockIndexer;
import mindustry.content.Blocks;
import mindustry.core.*;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.world.Block;
import mindustry.world.blocks.defense.*;
import static mindustry.Vars.*;

/** Exercise the real projector code and Arc request queue, without GL or a save. */
final class CoverageRingsChecks {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static void run(){
        var batch=Core.batch;var atlas=Core.atlas;float z=Draw.z(),stroke=Lines.getStroke(),xs=Draw.xscl,ys=Draw.yscl;
        try{
            Core.atlas=new TextureAtlas(){{white=new AtlasRegion();}};
            check(!CoverageRings.matches(Blocks.duo,false) && !CoverageRings.matches(Blocks.duo,true),"leave turrets alone");
            exercise(new SpriteBatch(0),false);
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
        finally{
            if(Core.batch!=null && Core.batch!=batch)Draw.z(z);
            Core.batch=batch;Core.atlas=atlas;Lines.stroke(stroke);Draw.xscl=xs;Draw.yscl=ys;
        }
    }
    static void exercise(Batch batch,boolean full)throws ReflectiveOperationException{
        Core.batch=batch;Draw.sort(true);
        var q=new CoverageRings.Queue(batch.getClass());
        var offset=batch.getClass().getDeclaredField("requestVertOffset");offset.setAccessible(true);
        for(Block b:new Block[]{Blocks.regenProjector,Blocks.mendProjector,Blocks.mender,Blocks.overdriveProjector,Blocks.overdriveDome}){
            boolean heal=!(b instanceof OverdriveProjector);
            check(CoverageRings.matches(b,heal) && !CoverageRings.matches(b,!heal),"mode isolation "+b);
            if(!full && !(b instanceof RegenProjector))continue;
            var build=b.newBuilding();build.block=b;build.team=Team.sharded;
            for(boolean place:new boolean[]{false,true}){
                if(!full && place)continue;
                Runnable nativeDraw=place?()->b.drawPlace(-100,-100,0,true):build::drawSelect;
                int start=offset.getInt(batch);
                nativeDraw.run();
                int original=offset.getInt(batch)-start;
                check(original>0,"expected native lines "+b);
                Runnable similar=()->Drawf.dashCircle(0,0,40,Pal.gray);
                start=offset.getInt(batch);similar.run();int other=offset.getInt(batch)-start;
                for(int mode=0;mode<3;mode++){
                    boolean active=mode!=0,selected=mode==1?!heal:heal;
                    Runnable callback=()->{similar.run();nativeDraw.run();similar.run();};
                    var run=wrap(q,batch,b,place,callback,()->active,()->selected);
                    start=offset.getInt(batch);run.run();
                    check(Core.batch==batch && offset.getInt(batch)-start==2*other+(mode==2?0:original),
                        "native isolation "+b+" place="+place+" mode="+mode);
                }
            }
        }
        var failure=new IllegalStateException();
        var run=wrap(q,batch,Blocks.regenProjector,false,()->{check(Core.batch!=batch,"proxy active");throw failure;},()->true,()->true);
        try{run.run();throw new AssertionError("missing renderer failure");}
        catch(IllegalStateException ex){check(ex==failure && Core.batch==batch,"restore on failure");}
        int[] calls={0};
        wrap(q,batch,Blocks.regenProjector,false,()->{check(Core.batch==batch,"no proxy after mode failure");calls[0]++;},
            ()->{throw failure;},()->true).run();
        check(calls[0]==1,"mode check falls back exactly once");
    }
    static Runnable wrap(CoverageRings.Queue q,Batch batch,Block b,boolean place,Runnable callback,Boolp active,Boolp heal)throws ReflectiveOperationException{
        Draw.draw(place?Layer.plans:Layer.overlayUI,callback);
        Draw.draw(place?Layer.overlayUI:Layer.plans,callback);
        q.wrap(batch,CoverageRingsChecks.class,b,place,active,heal);
        Object[] entries=(Object[])q.requests.get(batch);int n=q.count.getInt(batch);
        check(q.run.get(entries[n-1])==callback,"unrelated layer");
        return (Runnable)q.run.get(entries[n-2]);
    }
    // Exercise the real hover wrapper when present, but keep standalone compilation possible.
    static void fade(Batch batch)throws ReflectiveOperationException{
        Class<?> type;
        try{type=Class.forName("viola.PlacementFadeRange");}catch(ClassNotFoundException isolated){return;}
        var fragment=new mindustry.ui.fragments.PlacementFragment();
        var hover=fragment.getClass().getDeclaredField("hover");hover.setAccessible(true);
        var unit=UnitEntity.create();unit.type=mindustry.content.UnitTypes.dagger;unit.team=Team.sharded;
        hover.set(fragment,unit);
        var range=type.getDeclaredConstructor(Class.class).newInstance(batch.getClass());
        var method=type.getDeclaredMethod("wrap",Batch.class,Class.class,fragment.getClass(),Unit.class,float.class);
        var q=new CoverageRings.Queue(batch.getClass());
        var offset=batch.getClass().getDeclaredField("requestVertOffset");offset.setAccessible(true);
        var b=Blocks.regenProjector;var build=b.newBuilding();build.block=b;
        boolean lod=Lod.l2;
        try{
            Lod.l2=true;
            Draw.draw(Layer.overlayUI,()->{check(fragment.hover()==null,"X fade still active");build.drawSelect();});
            method.invoke(range,batch,CoverageRingsChecks.class,fragment,unit,0f);
            q.wrap(batch,CoverageRingsChecks.class,b,false,()->true,()->true);
            int start=offset.getInt(batch);
            ((Runnable)q.run.get(((Object[])q.requests.get(batch))[q.count.getInt(batch)-1])).run();
            check(start==offset.getInt(batch) && Core.batch==batch && fragment.hover()==unit,"nested X fade and projector");
        }finally{Lod.l2=lod;}
    }
    public static void main(String[] args)throws ReflectiveOperationException{
        var batch=Core.batch;var atlas=Core.atlas;var app=Core.app;var settings=Core.settings;
        try{standalone();}
        finally{Core.batch=batch;Core.atlas=atlas;Core.app=app;Core.settings=settings;}
    }
    private static void standalone()throws ReflectiveOperationException{
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        CacheLayer.init();content.createBaseContent();content.init();player=Player.create();
        // BlockIndexer installs global listeners, so isolate these checks from the shared suite.
        var target=Blocks.duo.newBuilding();target.tile=new mindustry.world.Tile(3,3);
        boolean[] marks={false};
        indexer=new BlockIndexer(){
            public boolean eachBlock(Teamc t,float r,Boolf<Building> f,Cons<Building> c){return false;}
            public boolean eachBlock(Team t,float x,float y,float r,Boolf<Building> f,Cons<Building> c){if(marks[0])c.get(target);return marks[0];}
            public boolean eachBlock(Team t,Rect rect,Boolf<Building> f,Cons<Building> c){return false;}
        };
        run();Core.atlas=new TextureAtlas(){
            {white=new AtlasRegion();}
            public AtlasRegion find(String name){return white;}
        };
        exercise(new SpriteBatch(0),true);
        try{exercise((Batch)Class.forName("arc.graphics.g2d.MySpriteBatchBase").getConstructor(int.class).newInstance(0),true);}
        catch(ClassNotFoundException vanilla){}
        marks[0]=true;
        var batch=Core.batch;var q=new CoverageRings.Queue(batch.getClass());
        var offset=batch.getClass().getDeclaredField("requestVertOffset");offset.setAccessible(true);
        for(Block b:new Block[]{Blocks.mendProjector,Blocks.overdriveProjector,Blocks.mender,Blocks.overdriveDome}){
            var run=wrap(q,batch,b,true,()->b.drawPlace(-100,-100,0,true),()->true,()->b instanceof MendProjector);
            int before=offset.getInt(batch);run.run();
            check(offset.getInt(batch)-before==4*24,"retain only base corner marks "+b);
        }
        fade(batch);
        System.out.println("PASS CoverageRings");
    }
}
