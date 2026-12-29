package viola;

import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.math.geom.QuadTree;
import arc.math.geom.Rect;
import java.util.*;
import viola.DangerMap.Arc;
import viola.DangerMap.Zone;

/** Immutable union of one team's selected annuli. Only the lazy fill mesh depends on zoom. */
final class TurretLayer {
    private static final double tau=2*Math.PI;
    private record Circle(float x,float y,float r){}
    private record Span(double lo,double hi){}
    private final List<Arc> edges=new ArrayList<>();
    private final Mesh fill=new Mesh();

    TurretLayer(List<Zone> zones){
        var circles=new LinkedHashMap<Circle,Integer>();
        Rect bounds=new Rect(-1,-1,2,2),box=new Rect();
        for(var z:zones)if(z.radius()>z.min()){
            z.hitbox(box);bounds.merge(box);
            // Coincident edges facing opposite ways have coverage on both sides.
            circles.merge(new Circle(z.x(),z.y(),z.radius()),1,(a,b)->a|b);
            if(z.min()>0)circles.merge(new Circle(z.x(),z.y(),z.min()),2,(a,b)->a|b);
        }
        var tree=new QuadTree<Zone>(bounds.grow(1));
        for(var z:zones)if(z.radius()>z.min())tree.insert(z);
        var visible=new ArrayList<Span>();
        circles.forEach((c,kind)->{
            if(kind==3)return;
            visible.clear();visible.add(new Span(0,tau));
            // Stop as soon as the whole circumference is hidden, common inside dense batteries.
            tree.intersect(c.x-c.r,c.y-c.r,2*c.r,2*c.r,z->{
                hide(c,z,visible);return visible.isEmpty();
            });
            if(visible.isEmpty())return;
            var edge=new Zone(zones.get(0).team(),c.x,c.y,c.r,false,false,false,0);
            for(var s:visible)edges.add(new Arc(edge,s.lo,s.hi));
        });
    }

    // Half-angle on circle a covered by a disk at distance d. Subtract only the part
    // between the outer and inner disk: another gun's blind spot cannot hide an edge.
    private static double half(double r,double d,double radius){
        if(radius>=d+r)return Math.PI;
        if(radius<=Math.abs(d-r))return 0;
        return Math.acos(Math.max(-1,Math.min(1,(d*d+r*r-radius*radius)/(2*d*r))));
    }
    private static void hide(Circle a,Zone z,List<Span> visible){
        double dx=(double)z.x()-a.x,dy=(double)z.y()-a.y,d=Math.sqrt(dx*dx+dy*dy);
        if(d==0){
            if(z.min()<a.r&&a.r<z.radius())visible.clear();
            return;
        }
        double outer=half(a.r,d,z.radius());if(outer==0)return;
        double inner=half(a.r,d,z.min());if(inner>=outer)return;
        if(outer==Math.PI&&inner==0){visible.clear();return;}
        double mid=Math.atan2(dy,dx);
        if(inner==0)cut(visible,mid-outer,mid+outer);
        else{
            cut(visible,mid-outer,mid-inner);
            cut(visible,mid+inner,mid+outer);
        }
    }
    private static void cut(List<Span> spans,double lo,double hi){
        if(lo<0){lo+=tau;hi+=tau;}
        subtract(spans,lo,hi);
        if(hi>tau)subtract(spans,0,hi-tau);
    }
    private static void subtract(List<Span> spans,double lo,double hi){
        for(int i=spans.size()-1;i>=0;i--){
            Span s=spans.get(i);
            if(s.hi<=lo||s.lo>=hi)continue;
            spans.remove(i);
            if(s.lo<lo)spans.add(new Span(s.lo,lo));
            if(s.hi>hi)spans.add(new Span(hi,s.hi));
        }
    }

    void draw(Rect view,double pixelsPerUnit,Color color,float opacity){
        drawFill(view,pixelsPerUnit,color,opacity);
        drawEdges(view,pixelsPerUnit,color);
    }
    void drawEdges(Rect view,double pixelsPerUnit,Color color){
        float saved=Draw.getColorPacked();
        try{
            Draw.color(color,.9f);
            for(int i=0;i<edges.size();i++){
                Arc arc=edges.get(i);Zone s=arc.zone();float r=s.radius();
                if(!view.overlaps(s.x()-r-1,s.y()-r-1,2*r+2,2*r+2))continue;
                float dx=Math.max(Math.abs(view.x-s.x()),Math.abs(view.x+view.width-s.x()));
                float dy=Math.max(Math.abs(view.y-s.y()),Math.abs(view.y+view.height-s.y()));
                if(r>2&&dx*dx+dy*dy<(r-2)*(r-2))continue;
                Threats.drawArc(arc,pixelsPerUnit);
            }
        }finally{Draw.color(saved);}
    }
    void drawFill(Rect view,double pixelsPerUnit,Color color,float opacity){
        if(!(opacity>0)||edges.isEmpty())return;
        if(fill.scale<pixelsPerUnit||fill.scale==0)fill.build(edges,pixelsPerUnit);
        float saved=Draw.getColorPacked();
        try{
            Draw.color(color,Math.min(1,opacity));
            fill.draw(view);
        }finally{Draw.color(saved);}
    }

    // Split exposed arcs at horizontal extrema. Between consecutive x events their
    // vertical order cannot change; even/odd pairs bound disjoint filled intervals.
    private record Curve(Zone z,int sign){
        double y(double x){
            double dx=x-z.x(),r=z.radius();
            return z.y()+sign*Math.sqrt(Math.max(0,r*r-dx*dx));
        }
    }
    private record Event(double x,Curve curve,boolean start){}
    private static void events(List<Event> out,Zone z,double lo,double hi,int sign){
        if(hi<=lo)return;
        double a=z.x()+z.radius()*Math.cos(lo),b=z.x()+z.radius()*Math.cos(hi);
        if(a==b)return;
        Curve c=new Curve(z,sign);
        out.add(new Event(Math.min(a,b),c,true));out.add(new Event(Math.max(a,b),c,false));
    }
    private static final class Mesh {
        double scale;
        float[] data=new float[0];
        int used;
        void build(List<Arc> arcs,double zoom){
            used=0;scale=2;
            while(scale<zoom)scale*=2;
            var events=new ArrayList<Event>();
            for(var a:arcs){
                events(events,a.zone(),a.start(),Math.min(a.end(),Math.PI),1);
                events(events,a.zone(),Math.max(a.start(),Math.PI),a.end(),-1);
            }
            events.sort(Comparator.comparingDouble(Event::x));
            var active=new ArrayList<Curve>();
            for(int i=0;i+1<events.size();i++){
                Event e=events.get(i);
                if(e.start)active.add(e.curve);else active.remove(e.curve);
                double a=e.x,b=events.get(i+1).x;
                if((float)a==(float)b||active.isEmpty())continue;
                // Tangencies don't cut either arc and can fall exactly at the midpoint.
                active.sort(Comparator.comparingDouble((Curve c)->c.y((a+b)/2))
                    .thenComparingDouble(c->c.y((3*a+b)/4)));
                for(int j=1;j<active.size();j+=2){
                    Curve l=active.get(j-1),h=active.get(j);
                    strip(l,h,a,l.y(a),h.y(a),b,l.y(b),h.y(b),0);
                }
            }
        }
        // Chord sagitta <= length²/(4r). Subdivide both sides together so even thin
        // rings share exactly the same x seams. Cap precision for extreme mod ranges.
        void strip(Curve l,Curve h,double a,double la,double ha,double b,double lb,double hb,int depth){
            if((float)a==(float)b)return;
            double dx2=(b-a)*(b-a),low=dx2+(lb-la)*(lb-la),high=dx2+(hb-ha)*(hb-ha);
            if(depth<24 && (split(low,l.z.radius())||split(high,h.z.radius()))){
                double m=(a+b)/2,lm=l.y(m),hm=h.y(m);
                strip(l,h,a,la,ha,m,lm,hm,depth+1);
                strip(l,h,m,lm,hm,b,lb,hb,depth+1);
                return;
            }
            if(used+6>data.length)data=Arrays.copyOf(data,Math.max(192,data.length*2));
            data[used++]=(float)a;data[used++]=(float)la;data[used++]=(float)Math.max(la,ha);
            data[used++]=(float)b;data[used++]=(float)lb;data[used++]=(float)Math.max(lb,hb);
        }
        boolean split(double length2,double r){return length2>Math.max(r/scale,r*r*2.4e-6);}
        void draw(Rect v){
            for(int i=0;i<used;i+=6){
                float a=data[i],la=data[i+1],ha=data[i+2],b=data[i+3],lb=data[i+4],hb=data[i+5];
                if(a>v.x+v.width||b<v.x||Math.min(la,lb)>v.y+v.height||Math.max(ha,hb)<v.y)continue;
                Fill.quad(a,la,b,lb,b,hb,a,ha);
            }
        }
    }
}
