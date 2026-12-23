package viola;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.*;
import arc.math.Mathf;
import arc.math.geom.Rect;
import static viola.PanelLayout.rate;
import mindustry.ctype.UnlockableContent;
import mindustry.graphics.Layer;
import mindustry.graphics.Pal;
import mindustry.type.Item;
import mindustry.type.Liquid;
import mindustry.ui.Fonts;
import java.util.*;

/** World-space overlay; all drawing and cache updates run on the render thread. */
public class Overlay {
    static final Color cyan=Color.valueOf("58e8ff"), panel=Color.valueOf("111722");
    private final Map<Integer,Entry> cache=new HashMap<>();
    private final List<Entry> visible=new ArrayList<>();
    private final LabelSpace space=new LabelSpace();
    private final List<Entry> entries=new ArrayList<>();
    private boolean arrange;
    private final Rect view=new Rect();
    private final Color oldColor=new Color(), oldMix=new Color();
    private int frame;
    private float opacity,fill,unit;
    private boolean actual,fadeEdges;
    private final PlacementFade fade;
    public Overlay(){this(null);}
    Overlay(PlacementFade fade){this.fade=fade;}

    static Color color(UnlockableContent resource){
        if(resource instanceof Item item) return item.color;
        if(resource instanceof Liquid liquid) return liquid.color;
        return Pal.accent;
    }

    private static final class Entry {
        OverlayShape shape;
        int seen;
        boolean selected,placed;
        final PanelLayout layout=new PanelLayout();
        final Rect box=layout.box;
        final Color accent=layout.accent;
    }

    static String rateText(Flow.Line line,boolean planned,float alpha){
        return rateNumber(line,planned,alpha)+"/s";
    }
    static String rateNumber(Flow.Line line,boolean planned,float alpha){
        String blue="[#"+new Color(cyan).a(alpha)+"]";
        String base=rate(line.normal);
        if(line.supplied)base=blue+base+"[]";
        else if(planned)base="[#"+new Color(Pal.accent).a(alpha)+"]"+base+"[]";
        if(line.normal!=line.accelerated)base+=blue+"("+rate(line.accelerated)+")[]";
        return base;
    }

    void reset(){cache.clear();entries.clear();visible.clear();space.clear();}

    public void draw(List<Flow.Cluster> clusters,Flow.Cluster selected){
        draw(clusters,selected,Map.of());
    }
    void draw(List<Flow.Cluster> clusters,Flow.Cluster selected,Map<Integer,Threats.Alert> alerts){
        visible.clear();entries.clear();arrange=false;
        if(clusters.isEmpty()&&alerts.isEmpty()){cache.clear();return;}
        boolean round=Core.settings.getBool("va-round",true);
        fill=Mathf.clamp(Core.settings.getInt("va-fill",5)/100f);
        opacity=Mathf.clamp(Core.settings.getInt("va-opacity",90)/100f);
        actual=Core.settings.getBool("va-actual",true);
        unit=3f*Mathf.clamp(Core.settings.getInt("va-font",100)/100f,.2f,5f);
        if(opacity<=0){if(alerts.isEmpty())return;clusters=List.of();opacity=.9f;}
        Core.camera.bounds(view);
        Font font=Fonts.outline;
        float sx=font.getScaleX(), sy=font.getScaleY(), z=Draw.z(), stroke=Lines.getStroke();
        boolean integer=font.usesIntegerPositions(), markup=font.getData().markupEnabled;
        oldColor.set(Draw.getColor()); oldMix.set(Draw.getMixColor());
        try{
            font.setUseIntegerPositions(false);
            font.getData().markupEnabled=true;
            font.getData().setScale(unit*sy/font.getCapHeight());
            Draw.mixcol();
            Draw.z(Layer.overlayUI+.18f);
            frame++;
            if(selected!=null && clusters.contains(selected)) prepare(selected,true,round,font,alerts);
            for(Flow.Cluster cluster:clusters) if(cluster!=selected) prepare(cluster,false,round,font,alerts);
            for(var alert:alerts.values())if(!alert.grouped)prepare(alert.single,false,round,font,alerts);
            arrange|=cache.values().removeIf(e->e.seen!=frame);
            if(arrange){
                space.clear();
                for(Entry e:entries)space.reserve(e.shape.bounds);
                entries.sort(Comparator.comparingDouble((Entry e)->e.shape.bounds.y).thenComparingDouble(e->e.shape.bounds.x));
                for(Entry e:entries){space.place(e.shape.bounds,e.box,e.placed);e.placed=true;}
            }
            for(Entry e:entries)if(view.overlaps(e.shape.bounds)||view.overlaps(e.box))visible.add(e);
            fadeEdges=fade!=null&&Core.settings.getBool("va-fade-edges",false);
            boolean panels=fade!=null&&Core.settings.getBool("va-fade-panels",true);
            for(int i=visible.size()-1;i>=0;i--) outline(visible.get(i));
            for(int i=visible.size()-1;i>=0;i--) leader(visible.get(i));
            for(int i=visible.size()-1;i>=0;i--){
                Entry e=visible.get(i);e.layout.draw(font,panels?fade.clusterAlpha(e.box):1f);
            }
        }finally{
            font.getData().setScale(sx,sy);
            font.getData().markupEnabled=markup;
            font.setUseIntegerPositions(integer);
            Lines.stroke(stroke);
            Draw.color(oldColor); Draw.mixcol(oldMix,oldMix.a); Draw.z(z);
        }
    }

    private void prepare(Flow.Cluster cluster,boolean selected,boolean round,Font font,Map<Integer,Threats.Alert> alerts){
        if(cluster.hidden || cluster.sites.isEmpty()) return;
        Entry e=cache.computeIfAbsent(cluster.sites.get(0).key(),k->new Entry());
        e.seen=frame;
        if(e.shape==null || !e.shape.matches(cluster.sites,round)){
            e.shape=new OverlayShape(cluster.sites,round);e.placed=false;arrange=true;
        }
        e.selected=selected;
        float w=e.box.width,h=e.box.height;
        int risk=0;
        if(!alerts.isEmpty())for(var s:cluster.sites){
            var a=alerts.get(s.key());if(a==null)continue;
            risk|=a.flags;a.grouped=true;
        }
        e.layout.update(cluster,selected,font,unit,opacity,actual,risk);
        if(w!=e.box.width||h!=e.box.height){
            e.box.x+=(w-e.box.width)*.5f;arrange=true;
        }
        entries.add(e);
    }

    // Camera bounds only affect clipping, never the world position of a label.
    static void anchor(Rect bounds,Rect box){
        box.x=bounds.x+(bounds.width-box.width)*.5f;
        box.y=bounds.y+bounds.height+9f;
    }

    private void outline(Entry e){
        boolean local=fadeEdges && fade.clusterAlpha(e.shape.bounds)<1;
        if(fill>0){
            Draw.color(e.accent,fill*opacity);
            if(local)e.shape.fillNear(fade,fill*opacity);else e.shape.fill();
        }
        float stroke=e.selected ? 1.25f : .68f;
        Lines.stroke(stroke+.65f);
        Draw.color(Color.black,opacity*.68f);
        if(local)e.shape.strokeNear(fade,opacity*.68f);else e.shape.stroke();
        Lines.stroke(stroke);
        Draw.color(e.accent,opacity);
        if(local)e.shape.strokeNear(fade,opacity);else e.shape.stroke();
    }

    private void leader(Entry e){
        if(e.box.width<=0) return;
        Rect b=e.shape.bounds, box=e.box;
        float x=Mathf.clamp(box.x+box.width/2,b.x,b.x+b.width);
        float y=Mathf.clamp(box.y+box.height/2,b.y,b.y+b.height);
        if(box.contains(x,y)) return;
        Lines.stroke(e.selected?.6f:.36f);
        float tx=Mathf.clamp(x,box.x,box.x+box.width),ty=Mathf.clamp(y,box.y,box.y+box.height);
        Draw.color(e.accent,opacity*.82f);
        if(fadeEdges)OverlayShape.segment(fade,opacity*.82f,x,y,tx,ty);
        else Lines.line(x,y,tx,ty);
    }
}
