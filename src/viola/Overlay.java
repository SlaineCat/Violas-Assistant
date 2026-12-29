package viola;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.*;
import arc.math.Mathf;
import arc.math.geom.Rect;
import static viola.PanelLayout.rate;
import mindustry.ctype.UnlockableContent;
import mindustry.graphics.Pal;
import mindustry.type.Item;
import mindustry.type.Liquid;
import mindustry.ui.Fonts;
import java.util.*;

/** World-space overlay; all drawing and cache updates run on the render thread. */
public class Overlay {
    static final Color cyan=Color.valueOf("58e8ff"), panel=Color.valueOf("111722");
    private final Map<Integer,Entry> cache=new HashMap<>();
    private final Map<WarningGroups.Group,Entry> warningCache=new IdentityHashMap<>();
    private final WarningGroups warnings=new WarningGroups();
    private final List<Entry> visible=new ArrayList<>();
    private final LabelSpace space=new LabelSpace();
    final List<Entry> entries=new ArrayList<>();
    private final List<Entry> order=new ArrayList<>();
    private boolean arrange;
    PanelLayout focus; // The HUD borrows this frame's measured table, never a second world entry.
    private Entry drag,front;
    private float grabX,grabY;
    private final Rect view=new Rect();
    private final Color oldColor=new Color(), oldMix=new Color();
    private int frame;
    private float opacity=1,fill,unit=3;
    private boolean actual,fadeEdges;
    private final PlacementFade fade;
    private final PanelMemory memory;
    private final PanelGrid grid=new PanelGrid();
    private final PanelGrid.Snap snap=new PanelGrid.Snap();
    private boolean moved;
    public Overlay(){this(null,null);}
    Overlay(PlacementFade fade,PanelMemory memory){this.fade=fade;this.memory=memory;}

    static Color color(UnlockableContent resource){
        if(resource instanceof Item item) return item.color;
        if(resource instanceof Liquid liquid) return liquid.color;
        return Pal.accent;
    }

    static final class Entry {
        OverlayShape shape;
        Flow.Cluster cluster;
        int seen;
        boolean selected,manual,production,labelOnly;
        Entry contact;
        boolean fixed(){return manual||contact!=null;}
        boolean large(){
            Rect b=shape.bounds;
            return production&&Math.max(b.width,b.height)>=48*mindustry.Vars.tilesize;
        }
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

    void reset(){focus=null;cache.clear();warningCache.clear();warnings.clear();entries.clear();order.clear();visible.clear();space.clear();drag=front=null;grid.reset();}

    Entry hit(float x,float y){
        for(Entry e:visible)if(e.production&&e.box.contains(x,y)){
            if(fade!=null&&!Core.input.alt()&&PlacementFade.yieldClick(x,y))return null;
            return e;
        }
        return null;
    }
    boolean dragging(){return drag!=null;}
    void begin(Entry e,float x,float y){
        moved=false;drag=e;grabX=x-e.box.x;grabY=y-e.box.y;
    }
    void move(float x,float y,float range){
        if(drag==null)return;
        Rect box=drag.box;
        // Always derive from the unsnapped pointer. Moving past the band releases the edge.
        x-=grabX;y-=grabY;
        if(!drag.manual&&x==box.x&&y==box.y)return;
        front=drag;drag.manual=true;drag.contact=null;moved=true;
        if(space.grid){box.setPosition(PanelGrid.edge(x),PanelGrid.edge(y));return;}
        snap.start(box,x,y,range);
        if(range>0)for(Entry e:entries)if(e!=drag&&e.production)snap.consider(e.box);
        snap.apply(box);
    }
    void finish(){
        if(drag!=null&&moved){
            if(memory!=null)memory.remember(drag.cluster,drag.box.x,drag.box.y);
            // Contact only holds the target while the dropped panel is still there.
            for(Entry e:entries)if(e.production&&!e.manual&&touches(e,drag))e.contact=drag;
            arrange();
        }
        drag=null;
    }

    void layout(List<Flow.Cluster> clusters,Flow.Cluster selected,Map<Integer,Threats.Alert> alerts,boolean round,Font font){
        frame++;entries.clear();focus=null;arrange=space.grid!=PanelGrid.enabled();
        if(arrange){space.grid=!space.grid;cache.clear();warningCache.clear();drag=front=null;grid.reset();}
        warnings.collect(alerts.values());
        if(selected!=null&&clusters.contains(selected))prepare(selected,true,round,font,alerts);
        for(var c:clusters)if(c!=selected)prepare(c,false,round,font,alerts);
        for(var a:alerts.values())if(!a.covered)a.group.outline.sites.add(a.site);
        for(var g:warnings.groups)prepareWarning(g,round,font);
        arrange|=cache.values().removeIf(e->e.seen!=frame);
        arrange|=warningCache.values().removeIf(e->e.seen!=frame);
        if(drag!=null&&drag.seen!=frame)drag=null;
        if(front!=null&&front.seen!=frame)front=null;
        if(arrange)arrange();
        if(front!=null&&entries.remove(front))entries.add(0,front);
    }
    private static boolean touches(Entry e,Entry other){
        Rect b=other.box;
        return e.box.overlaps(b.x-.01f,b.y-.01f,b.width+.02f,b.height+.02f);
    }
    void arrange(){
        space.clear();order.clear();order.addAll(entries);
        order.sort(Comparator.comparingDouble((Entry e)->e.shape.bounds.y).thenComparingDouble(e->e.shape.bounds.x));
        for(Entry e:order){
            Entry c=e.contact;
            if(c!=null&&(c.seen!=frame||!c.manual||!touches(e,c)))e.contact=null;
            if(e.fixed())space.reserve(e.box);
        }
        for(Entry e:order)if(!e.fixed()&&e.large())space.center(e.shape.bounds,e.box);
        // Place production exactly as without the independent alerts, including during a drag.
        for(Entry e:order)if(e.production)for(Rect r:e.shape.footprints)space.reserve(r);
        for(Entry e:order)if(e.production&&!e.fixed()&&!e.large())space.place(e.shape.bounds,e.box,false);
        for(Entry e:order)if(!e.production&&!e.labelOnly)for(Rect r:e.shape.footprints)space.reserve(r);
        for(Entry e:order)if(!e.production&&e.box.width>0)space.place(e.shape.bounds,e.box,false);
    }

    public void draw(List<Flow.Cluster> clusters,Flow.Cluster selected){
        draw(clusters,selected,Map.of());
    }
    void draw(List<Flow.Cluster> clusters,Flow.Cluster selected,Map<Integer,Threats.Alert> alerts){
        visible.clear();
        if(clusters.isEmpty()&&alerts.isEmpty()){reset();return;}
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
            Draw.z(InfoLayer.base()+.18f);
            layout(clusters,selected,alerts,round,font);
            grid.draw(drag!=null&&moved?drag.box:null);
            for(Entry e:entries)if(view.overlaps(e.shape.bounds)||view.overlaps(e.box))visible.add(e);
            fadeEdges=fade!=null&&Core.settings.getBool("va-fade-edges",false);
            boolean panels=fade!=null&&Core.settings.getBool("va-fade-panels",true);
            for(int i=visible.size()-1;i>=0;i--)if(!visible.get(i).labelOnly)outline(visible.get(i));
            for(int i=visible.size()-1;i>=0;i--)leader(visible.get(i));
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
        boolean refreshed=e.cluster!=cluster;
        e.seen=frame;e.cluster=cluster;
        boolean production=!cluster.panels.isEmpty();
        if(e.shape==null || e.production!=production || !e.shape.matches(cluster.sites,round)){
            if(e==drag)drag=null;
            if(e==front)front=null;
            e.production=production;e.manual=false;e.contact=null;
            e.shape=new OverlayShape(cluster.sites,round);arrange=true;refreshed=true;
        }
        if(refreshed&&production&&memory!=null&&e!=drag){
            var p=memory.position(cluster);
            if(p!=null){
                arrange|=!e.manual||e.box.x!=p.x||e.box.y!=p.y;
                e.manual=true;e.contact=null;e.box.setPosition(p.x,p.y);
            }else if(e.manual&&cluster.built){e.manual=false;arrange=true;}
        }
        e.selected=selected;
        float w=e.box.width,h=e.box.height;
        int risk=0;
        if(production&&!alerts.isEmpty())for(var s:cluster.sites){
            var a=alerts.get(s.key());if(a==null)continue;
            a.covered=s.block.size>=a.site.block.size;
            // Fixed panels must neither grow into their neighbors nor pull a warning away.
            if(risk==0&&!e.fixed()&&!a.group.hosted&&a.group.near(e.shape.bounds)){
                risk=a.group.flags;a.group.hosted=true;
            }
        }
        e.layout.update(cluster,selected,font,unit,opacity,actual,risk);
        if(selected&&production)focus=e.layout;
        if(w!=e.box.width||h!=e.box.height){
            // Dragging by a warning row detaches it. Keep the pointer inside the smaller table.
            if(e==drag&&moved&&(grabX>e.box.width||grabY>e.box.height)){
                float x=e.box.x+grabX,y=e.box.y+grabY;
                if(grabX>e.box.width)grabX=e.box.width*grabX/w;
                if(grabY>e.box.height)grabY=e.box.height*grabY/h;
                e.box.setPosition(space.grid?PanelGrid.edge(x-grabX):x-grabX,
                    space.grid?PanelGrid.edge(y-grabY):y-grabY);
            }
            if(!e.fixed())e.box.x+=(w-e.box.width)*.5f;
            arrange=true;
        }
        entries.add(e);
    }

    private void prepareWarning(WarningGroups.Group g,boolean round,Font font){
        var cluster=g.outline;
        boolean covered=cluster.sites.isEmpty();
        if(covered&&g.hosted)return;
        if(covered)cluster.sites.add(g.seed); // Anchor only. Production already draws the footprint.
        Entry e=warningCache.computeIfAbsent(g,k->new Entry());
        if(e.shape==null||!e.shape.matches(cluster.sites,round)){
            if(e.shape==null||!e.shape.moveWarning(cluster.sites,round))
                e.shape=new OverlayShape(cluster.sites,round,false);
            arrange=true;
        }
        e.seen=frame;e.cluster=cluster;e.labelOnly=covered;
        float w=e.box.width,h=e.box.height;
        e.layout.update(cluster,false,font,unit,opacity,actual,g.hosted?0:g.flags);
        arrange|=w!=e.box.width||h!=e.box.height;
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

    static float leaderAlpha(float dx,float dy){
        float tiles=Mathf.sqrt(dx*dx+dy*dy)/mindustry.Vars.tilesize;
        return Mathf.clamp((10f-tiles)/4f);
    }
    private void leader(Entry e){
        if(e.box.width<=0) return;
        Rect b=e.shape.bounds, box=e.box;
        float x=Mathf.clamp(box.x+box.width/2,b.x,b.x+b.width);
        float y=Mathf.clamp(box.y+box.height/2,b.y,b.y+b.height);
        if(box.contains(x,y)) return;
        Lines.stroke(e.selected?.6f:.36f);
        float tx=Mathf.clamp(x,box.x,box.x+box.width),ty=Mathf.clamp(y,box.y,box.y+box.height);
        float alpha=opacity*.82f*(e.production?leaderAlpha(tx-x,ty-y):1f);
        if(alpha<=0)return;
        Draw.color(e.accent,alpha);
        if(fadeEdges)OverlayShape.segment(fade,alpha,x,y,tx,ty);
        else Lines.line(x,y,tx,ty);
    }
}
