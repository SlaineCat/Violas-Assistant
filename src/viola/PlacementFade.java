package viola;

import arc.Core;
import arc.Events;
import arc.func.Cons;
import arc.graphics.g2d.*;
import arc.math.Mathf;
import arc.math.geom.Rect;
import arc.util.Log;
import java.lang.reflect.Field;
import mindustry.content.Fx;
import mindustry.core.Renderer;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.gen.Groups;
import static mindustry.Vars.*;

/** Cursor-local opacity during placement. Never remove, replace or redraw an entity. */
final class PlacementFade {
    private float x,y,radius2,progress,strength,fire,units,effects,bullets;
    private PlacementFadeGroup view;
    private Vertices vertices;
    private boolean failed,entities,hoverRange,linkUnits;
    private PlacementFadeRange range;

    void install(){
        hoverRange=PlacementFadeRange.supported();
        Events.run(Trigger.draw,this::prepare); // before Viola's draw listener, once per rendered frame
        Events.run(Trigger.drawOver,()->{if(entities && !failed)arm(Renderer.class);});
        Events.run(Trigger.postDraw,this::restore);
        Events.run(Trigger.preDraw,this::restore);
        Events.run(Trigger.update,this::restore);
        Events.on(ResetEvent.class,e->{restore();progress=0;entities=false;view=null;});
    }
    private void prepare(){
        restore();entities=false;
        if(state==null || !state.isGame() || control==null || control.input==null){progress=0;return;}
        try{
            var in=control.input;
            boolean overWorld=!Core.scene.hasMouse();
            if(!overWorld && progress==0)return;
            var mouse=Core.input.mouseWorld();
            boolean building=overWorld && placing(in.isPlacing(),in.isUsingSchematic(),in.isBreaking());
            boolean linking=overWorld && !building && LinkFade.at(mouse.x,mouse.y,false);
            if(!building && !linking && progress==0)return;
            entities=advance(building || linking,linking,mouse.x,mouse.y,Core.graphics.getDeltaTime());
        }catch(RuntimeException | LinkageError e){progress=0;if(!failed)disable(e);}
    }
    static boolean placing(boolean block,boolean schematic,boolean breaking){return !breaking && (block || schematic);}
    private static float smooth(float f){return f*f*(3-2*f);}
    private static float reduction(String key,int fallback){return (100-Mathf.clamp(Core.settings.getInt(key,fallback),0,100))/100f;}

    static boolean yieldClick(float worldX,float worldY){return LinkFade.at(worldX,worldY,true);}

    boolean advance(boolean active,float mx,float my,float seconds){return advance(active,false,mx,my,seconds);}
    boolean advance(boolean active,boolean linking,float mx,float my,float seconds){
        int radius=Mathf.clamp(Core.settings.getInt("va-fade-radius",8),0,100)*tilesize;
        if(!Core.settings.getBool("va-fade-enabled",true) || radius==0){progress=0;return false;}
        // Real time, including while paused. Release at the last placement point, not over the UI.
        if(active){x=mx;y=my;linkUnits=linking;}
        progress=Mathf.clamp(progress+(active?1:-1)*Math.max(0,seconds)/.16f);
        if(progress==0)return false;
        radius2=radius*radius;strength=smooth(progress);
        fire=reduction("va-fade-fire",0);
        units=linkUnits?reduction("va-fade-link-units",0):reduction("va-fade-units",100);
        effects=reduction("va-fade-effects",100);bullets=reduction("va-fade-bullets",100);
        return fire+units+effects+bullets>0;
    }
    float alpha(Drawc d){
        float amount;
        if(d instanceof Firec)amount=fire;
        else if(d instanceof EffectState e){
            var fx=e.effect;
            amount=fx==Fx.fire || fx==Fx.fireRemove || fx==Fx.burning?fire:effects;
        }else if(d instanceof Bulletc)amount=bullets;
        else if(d instanceof Unitc)amount=units;
        else return 1;
        return amount==0?1:1-amount*weight(d.x(),d.y());
    }
    private float weight(float px,float py){
        float dx=px-x,dy=py-y,dist2=dx*dx+dy*dy;
        if(progress==0 || !(dist2<radius2))return 0;
        // Full effect in the inner ~70%, smooth falloff strictly inside the circle.
        return strength*smooth(Math.min(1,2*(1-dist2/radius2)));
    }
    float clusterAlpha(float x,float y){return 1-weight(x,y);}
    float clusterAlpha(Rect box){
        return clusterAlpha(Mathf.clamp(x,box.x,box.x+box.width),Mathf.clamp(y,box.y,box.y+box.height));
    }
    float lineAlpha(float x1,float y1,float x2,float y2){
        float dx=x2-x1,dy=y2-y1,len2=dx*dx+dy*dy;
        float t=len2==0?0:Mathf.clamp(((x-x1)*dx+(y-y1)*dy)/len2);
        return clusterAlpha(x1+t*dx,y1+t*dy);
    }

    void arm(Class<?> renderer){
        if(Groups.draw==null || Groups.draw.getClass()!=mindustry.entities.EntityGroup.class || Core.batch==null)return;
        try{
            var type=Core.batch.getClass();
            if(vertices==null || vertices.type!=type){
                if(type!=SpriteBatch.class && !type.getName().equals("arc.graphics.g2d.MySpriteBatch")
                    && !type.getName().equals("arc.graphics.g2d.MySpriteBatchBase"))return;
                vertices=new Vertices(type);
            }
            if(!vertices.recording(Core.batch))return;
            if(hoverRange && units>0)armRange(type,renderer);
            if(view==null || view.source!=Groups.draw || view.renderer!=renderer)
                view=new PlacementFadeGroup(Groups.draw,this,renderer);
            Groups.draw=view;
        }catch(ReflectiveOperationException | RuntimeException e){disable(e);}
    }
    private void armRange(Class<?> type,Class<?> renderer){
        try{
            if(ui==null || ui.hudfrag==null || player==null)return;
            var fragment=ui.hudfrag.blockfrag;
            if(fragment==null || !(fragment.hover() instanceof Unit unit))return;
            float opacity=alpha(unit);
            if(opacity>=1 || (player.dead() && !PlacementFadeRange.deadOverlay()))return;
            if(range==null || range.type!=type)range=new PlacementFadeRange(type);
            range.wrap(Core.batch,renderer,fragment,unit,opacity);
        }catch(ReflectiveOperationException | RuntimeException | LinkageError e){
            hoverRange=false;Log.warn("Viola: leaving original unit range visible. @",e);
        }
    }
    void restore(){if(view!=null && Groups.draw==view)Groups.draw=view.source;}
    private void disable(Throwable e){
        restore();failed=true;
        Log.warn("Viola: placement fade unavailable; keeping original rendering. @",e);
    }
    void draw(Drawc d,Cons<Drawc> original){
        var batch=Core.batch;
        int start=-1;
        float opacity=1;
        try{
            if(!failed && batch!=null && batch.getClass()==vertices.type){
                opacity=alpha(d);
                if(opacity<1 && vertices.recording(batch))start=vertices.offset.getInt(batch);
            }
        }catch(ReflectiveOperationException | RuntimeException e){disable(e);}
        // Vanilla Drawc::draw or X RenderExt::onGroupDraw, including its own culling and any side effects.
        // Exceptions from the renderer must propagate, never retry the callback.
        original.get(d);
        if(start<0 || batch!=Core.batch)return;
        try{vertices.scale(batch,start,opacity);}
        catch(ReflectiveOperationException | RuntimeException e){disable(e);}
    }

    /** Arc 160.8: adjacent sprites can share one request. Patch only appended vertex colors,
     * not whole requests, source arrays, z keys, light queues, or deferred shader callbacks. */
    private static final class Vertices {
        final Class<?> type;
        final Field data,offset,sort,flushing;
        Vertices(Class<?> type)throws ReflectiveOperationException{
            this.type=type;
            var base=type.getName().equals("arc.graphics.g2d.MySpriteBatch")?type.getSuperclass():type;
            data=base.getDeclaredField("requestVerts");offset=base.getDeclaredField("requestVertOffset");
            sort=base.getDeclaredField("sort");flushing=base.getDeclaredField("flushing");
            for(var f:new Field[]{data,offset,sort,flushing})f.setAccessible(true);
        }
        boolean recording(Batch batch)throws IllegalAccessException{return sort.getBoolean(batch) && !flushing.getBoolean(batch);}
        void scale(Batch batch,int start,float opacity)throws IllegalAccessException{
            int end=offset.getInt(batch);
            if(end<=start || start%24!=0 || end%24!=0 || !recording(batch))return;
            float[] v=(float[])data.get(batch); // may have grown during this draw
            if(end>v.length)return;
            for(int i=start+2;i<end;i+=6){
                int bits=Float.floatToRawIntBits(v[i]);
                // ABGR float colors use even alpha to avoid NaNs. Preserve RGB and mix color.
                int a=Math.round((bits>>>24)*opacity*.5f)*2;
                v[i]=Float.intBitsToFloat((bits&0xffffff)|(a<<24));
            }
        }
    }
}
