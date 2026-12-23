package viola;

import arc.graphics.g2d.*;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import mindustry.gen.Unit;
import mindustry.graphics.Layer;
import mindustry.graphics.Lod;
import mindustry.ui.Displayable;
import mindustry.ui.fragments.PlacementFragment;

/** B518 draws the hovered unit's range inside a deferred OverlayRenderer.drawTop, not
 * Groups.draw. Scope the hover change to that single callback, never the HUD or a frame. */
final class PlacementFadeRange {
    final Class<?> type;
    private final Field requests,keys,count,run;
    private final VarHandle hover;

    static boolean supported(){
        try{
            Class.forName("mindustryX.features.RenderExt",false,PlacementFadeRange.class.getClassLoader());
            return true;
        }catch(ClassNotFoundException | LinkageError | SecurityException ignored){return false;}
    }
    // drawTop returns before the hover branch for a dead player unless X enables this overlay.
    static boolean deadOverlay()throws ReflectiveOperationException{
        Object setting=Class.forName("mindustryX.features.RenderExt").getField("deadOverlay").get(null);
        return Boolean.TRUE.equals(setting.getClass().getMethod("get").invoke(setting));
    }
    PlacementFadeRange(Class<?> type)throws ReflectiveOperationException{
        this.type=type;
        var base=type.getName().equals("arc.graphics.g2d.MySpriteBatch")?type.getSuperclass():type;
        requests=base.getDeclaredField("requests");keys=base.getDeclaredField("requestZ");count=base.getDeclaredField("numRequests");
        run=requests.getType().componentType().getDeclaredField("run");
        for(var f:new Field[]{requests,keys,count,run})f.setAccessible(true);
        hover=MethodHandles.privateLookupIn(PlacementFragment.class,MethodHandles.lookup())
            .findVarHandle(PlacementFragment.class,"hover",Displayable.class);
    }
    void wrap(Batch batch,Class<?> renderer,PlacementFragment fragment,Unit unit,float opacity)throws IllegalAccessException{
        Object[] queue=(Object[])requests.get(batch);
        int[] z=(int[])keys.get(batch);
        // SpriteBatch and MySpriteBatchBase store raw bits of z + 16 before sorting.
        int key=Float.floatToRawIntBits(Layer.overlayUI+16f);
        for(int i=count.getInt(batch)-1;i>=0;i--){
            if(z[i]!=key)continue;
            Runnable original=(Runnable)run.get(queue[i]);
            if(original==null || original.getClass().getNestHost()!=renderer)continue;
            run.set(queue[i],(Runnable)()->draw(original,fragment,unit,opacity));
            return;
        }
    }
    private void draw(Runnable original,PlacementFragment fragment,Unit unit,float opacity){
        if(!Lod.l2 || fragment.hover()!=unit || hover.get(fragment)!=unit){original.run();return;}
        // Also suppresses this unit's hover-only logic link. Leave selection and all other ranges alone.
        hover.set(fragment,null);
        try{original.run();}
        finally{if(hover.get(fragment)==null)hover.set(fragment,unit);}
        if(opacity<=0 || fragment.hover()!=unit)return;
        float stroke=Lines.getStroke(),color=Draw.getColorPacked();
        try{
            Lines.stroke(2);Draw.color(unit.team.color,Lod.alpha2*opacity);
            Lines.dashCircle(unit.x,unit.y,unit.type.range);
        }finally{Lines.stroke(stroke);Draw.color(color);}
    }
}
