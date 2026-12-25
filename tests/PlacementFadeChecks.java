package viola;

import arc.Core;
import arc.graphics.Camera;
import arc.graphics.g2d.*;
import arc.mock.MockSettings;
import arc.math.geom.Rect;
import mindustry.graphics.Layer;
import mindustry.graphics.Lod;
import mindustry.ui.fragments.PlacementFragment;
import java.lang.reflect.*;
import mindustry.content.Fx;
import mindustry.content.Blocks;
import mindustry.game.Team;
import mindustry.entities.EntityGroup;
import mindustry.gen.*;
import mindustry.gen.Groups;
import static mindustry.Vars.*;

/** Exercise the game's own sorting queue without a GL context. */
final class PlacementFadeChecks {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static final class Local extends UnitEntity {
        @Override public boolean isLocal(){return true;}
    }
    private static final class Flame extends Fire {
        Flame(){warmup=20;animation=0;}
        @Override public float clipSize(){return 16;}
    }
    public static void main(String[] args)throws ReflectiveOperationException{
        headless=true;Core.app=new arc.mock.MockApplication();Core.settings=new MockSettings();
        Groups.init();state=new mindustry.core.GameState();world=new mindustry.core.World();
        content=new mindustry.core.ContentLoader();mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();
        links();run();
        // PlacementFragment registers global UI listeners, so exercise the real fragment only in isolation.
        Core.settings=new MockSettings();
        Core.atlas=new TextureAtlas(){{white=new AtlasRegion();}};
        overlay(new SpriteBatch(0));
        try{
            var base=Class.forName("arc.graphics.g2d.MySpriteBatchBase");
            overlay((Batch)base.getConstructor(int.class).newInstance(0));
        }catch(ClassNotFoundException vanilla){}
    }
    // Real block families and a small, isolated tile map; never start the desktop client.
    private static void links(){
        player=Player.create();player.team(Team.sharded);
        world.resize(20,20);
        var tile=new mindustry.world.Tile(5,5);world.tiles.set(5,5,tile);
        for(var block:new mindustry.world.Block[]{Blocks.ductBridge,Blocks.reinforcedBridgeConduit,Blocks.sorter,
            Blocks.powerNode,Blocks.itemBridge,Blocks.phaseConveyor,Blocks.bridgeConduit,Blocks.phaseConduit,
            Blocks.massDriver,Blocks.payloadMassDriver,Blocks.largePayloadMassDriver}){
            var b=tile.build=block.newBuilding();b.tile=tile;b.block=block;b.team=Team.sharded;
            boolean link=block!=Blocks.ductBridge && block!=Blocks.reinforcedBridgeConduit && block!=Blocks.sorter && block!=Blocks.powerNode;
            check(LinkFade.active(null,32,64,40,false)==link,"nearby family: "+block);
            check(!LinkFade.active(null,31.99f,40,40,false)&&!LinkFade.active(null,16,64,40,true),"default 32px threshold");
            check(LinkFade.active(b,4,140,140,false)==link,"selected family: "+block);
            check(LinkFade.active(null,4,40,40,true)==link,"direct native click: "+block);
            check(!LinkFade.active(null,32,60,60,false) && !LinkFade.active(null,31,40,40,false),"circle and zoom");
            b.team=Team.crux;
            check(!LinkFade.active(null,32,40,40,false) && !LinkFade.active(b,32,40,40,true),"enemy");
        }
        var b=tile.build;b.team=Team.sharded;
        Core.settings.put(LinkFade.threshold,48);
        check(!LinkFade.active(null,47,40,40,false)&&LinkFade.active(null,48,40,40,false),"adjustable threshold");
        check(LinkFade.active(b,4,140,140,false)&&LinkFade.active(null,4,40,40,true),"selected and direct click unaffected");
        Viola.defaults();check(Core.settings.getInt(LinkFade.threshold)==32,"restore 32 px");
        Core.settings.put(LinkFade.threshold,16);
        var edge=new mindustry.world.Tile(7,5);edge.build=b;world.tiles.set(7,5,edge);
        check(LinkFade.active(null,16,80,40,true),"fading panel yields near launcher footprint");
        Core.settings.put("va-fade-panels",false);
        check(!LinkFade.active(null,16,80,40,true) && LinkFade.active(null,16,80,40,false),"visible panels remain draggable near launcher");
        Core.settings.put("va-fade-panels",true);edge.build=null;
        Core.settings.put("va-fade-enabled",false);
        check(!LinkFade.active(b,32,40,40,false) && LinkFade.active(b,4,140,140,true),"disabled still yields configured clicks");
        check(!LinkFade.active(null,32,56,40,true) && LinkFade.active(null,32,40,40,true),"disabled yields only exact target");
        Core.settings.put("va-fade-enabled",true);tile.build=null;
        check(!LinkFade.active(b,32,40,40,true),"removed selection");
        var fade=new PlacementFade();var unit=new Local();
        fade.advance(true,true,0,0,1);
        check(fade.alpha(unit)==0 && fade.clusterAlpha(0,0)==0,"link defaults hide units and panels");
        fade.advance(false,false,100,100,.08f);
        check(fade.alpha(unit)==.5f,"link release retains unit settings");
        Core.settings.put("va-fade-link-units",25);fade.advance(true,true,0,0,1);
        check(fade.alpha(unit)==.25f,"custom link opacity");
        Core.settings.put("va-fade-link-units",100);fade.advance(true,true,0,0,1);
        check(fade.alpha(unit)==1,"keep units visible while linking");
        Core.settings.put("va-fade-link-units",0);fade.advance(true,false,0,0,1);
        check(fade.alpha(unit)==1,"ordinary placement independent");
    }
    private static void overlay(Batch batch)throws ReflectiveOperationException{
        Core.batch=batch;Draw.sort(true);
        var fragment=new PlacementFragment();var unit=new Local();var other=new Local();
        var hover=PlacementFragment.class.getDeclaredField("hover");hover.setAccessible(true);hover.set(fragment,unit);
        unit.type=new mindustry.type.UnitType("test-"+batch.getClass().getSimpleName());unit.type.range=80;
        unit.team=mindustry.game.Team.sharded;
        var range=new PlacementFadeRange(batch.getClass());
        Lod.l2=true;Lod.alpha2=.5f;
        int[] calls={0};
        Runnable original=()->{
            calls[0]++;check(fragment.hover()==null,"mask only during overlay");
            Draw.color(unit.team.color,Lod.alpha2);
            Lines.dashCircle(unit.x,unit.y,unit.type.range); // even an identical non-hover range is unrelated
            Draw.color();
        };
        Draw.draw(85,original);Draw.draw(Layer.overlayUI,original);
        range.wrap(batch,PlacementFadeChecks.class,fragment,unit,.5f);
        var requests=batch.getClass().getDeclaredField("requests");requests.setAccessible(true);
        var entries=(Object[])requests.get(batch);var run=entries[0].getClass().getDeclaredField("run");run.setAccessible(true);
        check(run.get(entries[0])==original,"other overlay pass untouched");
        ((Runnable)run.get(entries[1])).run();
        check(calls[0]==1 && fragment.hover()==unit,"restore HUD after callback");
        var verts=batch.getClass().getDeclaredField("requestVerts");verts.setAccessible(true);
        var data=(float[])verts.get(batch);
        var offset=batch.getClass().getDeclaredField("requestVertOffset");offset.setAccessible(true);
        int end=offset.getInt(batch);
        check(end>0 && Float.floatToRawIntBits(data[2])>>>24==126,"same-color unrelated range preserved");
        check(Float.floatToRawIntBits(data[end-4])>>>24==62,"team circle scales Lod opacity");
        Draw.draw(Layer.overlayUI,original);
        var count=batch.getClass().getDeclaredField("numRequests");count.setAccessible(true);
        range.wrap(batch,PlacementFadeChecks.class,fragment,unit,0);
        ((Runnable)run.get(entries[count.getInt(batch)-1])).run();
        check(offset.getInt(batch)==end+end/2 && fragment.hover()==unit,"zero leaves only unrelated circle");
        var failure=new IllegalStateException();
        Draw.draw(Layer.overlayUI,()->{throw failure;});
        int last=count.getInt(batch)-1;
        range.wrap(batch,PlacementFadeChecks.class,fragment,unit,0);
        try{((Runnable)run.get(entries[last])).run();throw new AssertionError("missing original exception");}
        catch(IllegalStateException ex){check(ex==failure && fragment.hover()==unit,"restore HUD on throw");}
        Draw.draw(Layer.overlayUI,()->check(fragment.hover()==other,"never mask a new hover"));
        range.wrap(batch,PlacementFadeChecks.class,fragment,unit,0);hover.set(fragment,other);
        ((Runnable)run.get(entries[count.getInt(batch)-1])).run();
        hover.set(fragment,unit);Lod.l2=false;
        Draw.draw(Layer.overlayUI,()->check(fragment.hover()==unit,"LOD-off keeps original hover"));
        range.wrap(batch,PlacementFadeChecks.class,fragment,unit,.5f);
        int before=offset.getInt(batch);
        ((Runnable)run.get(entries[count.getInt(batch)-1])).run();
        check(offset.getInt(batch)==before,"LOD-off must not invent a circle");
    }
    static void run(){
        var settings=Core.settings;var camera=Core.camera;var batch=Core.batch;var group=Groups.draw;
        long calls=SpriteBatch.totalDrawCalls;
        try{
            for(var m:EntityGroup.class.getDeclaredMethods()){
                if(Modifier.isPublic(m.getModifiers()) && !Modifier.isStatic(m.getModifiers()))
                    PlacementFadeGroup.class.getDeclaredMethod(m.getName(),m.getParameterTypes());
            }
            Core.settings=new MockSettings();
            Core.camera=new Camera();Core.camera.width=Core.camera.height=300;
            check(PlacementFade.placing(true,false,false) && PlacementFade.placing(false,true,false),"block or schematic");
            check(!PlacementFade.placing(false,false,false) && !PlacementFade.placing(true,true,true),"idle or breaking");
            var fade=new PlacementFade();var fire=new Flame();var unit=new Local();
            var bullet=new Bullet(){};var effect=new EffectState(){};
            check(!fade.advance(false,0,0,1) && fade.clusterAlpha(0,0)==1,"idle");
            Core.settings.put("va-fade-fire",100);
            check(!fade.advance(true,10,20,.08f) && fade.clusterAlpha(10,20)==.5f,"panels independent of all entity settings");
            check(fade.clusterAlpha(new Rect(-100,15,200,10))==.5f,"mouse inside panel");
            float feather=fade.clusterAlpha(65,20);
            check(feather>.5f && feather<1 && fade.clusterAlpha(new Rect(65,-100,10,160))==feather,"nearest panel point");
            check(fade.lineAlpha(-90,-80,110,120)==.5f && fade.lineAlpha(65,20,150,20)==feather,"segment projection and endpoint");
            check(fade.lineAlpha(65,20,65,20)==feather && fade.lineAlpha(74,20,74,200)==1,"zero length and radius edge");
            fade.advance(false,100,100,1);check(fade.clusterAlpha(10,20)==1,"no stale alpha after release");
            Core.settings.put("va-fade-fire",0);
            check(fade.advance(true,0,0,.05f) && fade.alpha(fire)>0 && fade.alpha(fire)<1,"ease into placement");
            fade.advance(true,0,0,1);
            check(fade.alpha(fire)==0 && fade.alpha(bullet)==1 && fade.alpha(unit)==1,"defaults include neither owner nor bullets");
            for(var fx:new mindustry.entities.Effect[]{Fx.fire,Fx.burning,Fx.fireRemove}){
                effect.effect=fx;check(fade.alpha(effect)==0,"flame animation");
            }
            effect.effect=Fx.fireSmoke;check(fade.alpha(effect)==1,"not smoke");
            fire.x=55;check(fade.alpha(fire)>0 && fade.alpha(fire)<1,"feather");
            fire.x=64;check(fade.alpha(fire)==1,"eight tiles, exclusive");
            fire.x=fire.y=47;check(fade.alpha(fire)==1,"circle not square");fire.x=fire.y=0;
            Core.settings.put("va-fade-fire",50);Core.settings.put("va-fade-units",0);
            Core.settings.put("va-fade-bullets",25);Core.settings.put("va-fade-effects",75);
            fade.advance(true,0,0,1);
            check(fade.alpha(fire)==.5f && fade.alpha(unit)==0 && fade.alpha(bullet)==.25f && fade.alpha(effect)==.75f,"independent controls incl. self");
            check(fade.advance(false,100,100,.05f) && fade.alpha(fire)>.5f && fade.alpha(fire)<1,"release at old point");
            check(!fade.advance(false,0,0,1),"release finished");
            Core.settings.put("va-fade-radius",0);check(!fade.advance(true,0,0,1),"zero radius");
            Core.settings.put("va-fade-radius",8);Core.settings.put("va-fade-enabled",false);
            check(!fade.advance(true,0,0,1),"opt-out");Core.settings.put("va-fade-enabled",true);
            fade.advance(true,0,0,1);
            queue(fade,new SpriteBatch(0));
            try{
                var base=Class.forName("arc.graphics.g2d.MySpriteBatchBase");
                queue(fade,(Batch)base.getConstructor(int.class).newInstance(0));
            }catch(ClassNotFoundException vanilla){} // X has an additional sorted batch.
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
        finally{Core.settings=settings;Core.camera=camera;Core.batch=batch;Groups.draw=group;SpriteBatch.totalDrawCalls=calls;}
    }
    private static void queue(PlacementFade fade,Batch batch)throws ReflectiveOperationException{
        Core.batch=batch;Draw.sort(true);
        var original=Groups.draw=new EntityGroup<>(Drawc.class,false,false);
        var near=new Flame();var far=new Flame();far.x=80;
        original.add(near);original.add(far);
        float[] quad=new float[24];
        for(int i=0;i<24;i+=6){quad[i+2]=Float.intBitsToFloat(0xc0332211);quad[i+5]=42;}
        Draw.vert(null,quad,0,24);
        fade.arm(PlacementFadeChecks.class);
        check(Groups.draw!=original && Groups.draw.rawSeq()==original.rawSeq(),"one-shot view");
        var extra=new Flame();int idx=Groups.draw.addIndex(extra);Groups.draw.removeIndex(extra,idx);
        check(original.size()==2 && original.index(1)==far,"real group mutation forwarded");
        int[] seen={0};
        Groups.draw.draw(d->{
            check(Groups.draw==original,"restore before original callback");seen[0]++;
            Draw.vert(null,quad,0,24);
        });
        check(seen[0]==2 && original.first()==near && !near.isAdded(),"original draw order and lifecycle");
        var type=batch.getClass();var count=type.getDeclaredField("numRequests");count.setAccessible(true);
        var verts=type.getDeclaredField("requestVerts");verts.setAccessible(true);var data=(float[])verts.get(batch);
        check(count.getInt(batch)==1,"same layer still merged");
        for(int i=0;i<72;i+=6){
            int expected=i>=24 && i<48?0x60332211:0xc0332211;
            check(Float.floatToRawIntBits(data[i+2])==expected && data[i+5]==42,"only target alpha inside shared request");
        }
        check(Float.floatToRawIntBits(quad[2])==0xc0332211,"caller-owned vertices unchanged");
        var region=Fire.regions[0];
        try{
            Fire.regions[0]=new TextureRegion();
            fade.arm(PlacementFadeChecks.class);
            Groups.draw.draw(Drawc::draw); // actual Fire.draw -> Draw.rect; same reference as vanilla Renderer
            check(Groups.draw==original && Float.floatToRawIntBits(data[74])>>>24==128
                && Float.floatToRawIntBits(data[98])>>>24==254,"Fire.draw near and far use distinct opacity");
        }finally{Fire.regions[0]=region;}
        var failure=new IllegalStateException();fade.arm(PlacementFadeChecks.class);
        try{Groups.draw.draw(d->{throw failure;});throw new AssertionError("swallowed callback error");}
        catch(IllegalStateException e){check(e==failure && Groups.draw==original,"callback failure restores group");}
        fade.arm(mindustry.core.Renderer.class);
        Groups.draw.draw(d->seen[0]++);
        check(seen[0]==4 && Groups.draw!=original,"unrelated pass does not consume renderer hook");
        fade.restore();check(Groups.draw==original,"interrupted frame");
        fade.arm(PlacementFadeChecks.class);var other=Groups.draw=new EntityGroup<>(Drawc.class,false,false);
        fade.restore();check(Groups.draw==other,"respect other mod replacement");
    }
}
