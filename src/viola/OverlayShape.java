package viola;

import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.math.geom.Point2;
import arc.math.geom.Rect;
import arc.struct.FloatSeq;
import java.util.*;
import static arc.math.geom.Point2.pack;
import static mindustry.Vars.tilesize;

/** Cached tile union. Directed boundary edges keep solid cells on the left. */
final class OverlayShape {
    private static final int[] dx = {1,0,-1,0}, dy = {0,1,0,-1};
    final Rect bounds = new Rect();
    final List<float[]> loops = new ArrayList<>();
    final List<Rect> footprints = new ArrayList<>();
    final FloatSeq runs = new FloatSeq(), links = new FloatSeq();
    private final int[] sites;
    private final boolean round;

    boolean matches(List<Flow.Site> next, boolean rounded){
        if(round != rounded || sites.length != next.size()*2) return false;
        for(int i=0; i<next.size(); i++){
            Flow.Site s = next.get(i);
            if(sites[2*i] != s.key() || sites[2*i+1] != s.block.size) return false;
        }
        return true;
    }

    // Warning groups have no inter-island links. A translated blueprint can reuse its
    // traced edges, rounded corners and fill runs when every relative footprint matches.
    boolean moveWarning(List<Flow.Site> next,boolean rounded){
        if(round!=rounded||sites.length!=next.size()*2||next.isEmpty()||links.size!=0)return false;
        int x=next.get(0).x-Point2.x(sites[0]),y=next.get(0).y-Point2.y(sites[0]);
        for(int i=0;i<next.size();i++){
            var s=next.get(i);
            if(s.x!=Point2.x(sites[2*i])+x||s.y!=Point2.y(sites[2*i])+y||s.block.size!=sites[2*i+1])return false;
        }
        float wx=x*tilesize,wy=y*tilesize;
        bounds.x+=wx;bounds.y+=wy;
        for(int i=0;i<next.size();i++){
            sites[2*i]=next.get(i).key();
            Rect r=footprints.get(i);r.x+=wx;r.y+=wy;
        }
        for(int i=0;i<runs.size;i+=4){runs.items[i]+=wx;runs.items[i+1]+=wy;}
        for(float[] loop:loops)for(int i=0;i<loop.length;i+=2){loop[i]+=wx;loop[i+1]+=wy;}
        return true;
    }

    OverlayShape(List<Flow.Site> list, boolean round){
        this(list,round,true);
    }

    OverlayShape(List<Flow.Site> list, boolean round, boolean bridges){
        this.round = round;
        sites = new int[list.size()*2];
        Set<Integer> cells = new HashSet<>();
        int left=Integer.MAX_VALUE, bottom=left, right=Integer.MIN_VALUE, top=right;
        for(int i=0; i<list.size(); i++){
            Flow.Site s = list.get(i);
            int x=s.left(), y=s.bottom(), n=s.block.size;
            sites[2*i]=s.key(); sites[2*i+1]=n;
            footprints.add(new Rect(world(x),world(y),n*tilesize,n*tilesize));
            left=Math.min(left,x); bottom=Math.min(bottom,y);
            right=Math.max(right,x+n); top=Math.max(top,y+n);
            for(int a=x; a<x+n; a++) for(int b=y; b<y+n; b++) cells.add(pack(a,b));
        }
        bounds.set(world(left),world(bottom),(right-left)*tilesize,(top-bottom)*tilesize);
        Map<Integer,Integer> edges = new LinkedHashMap<>();
        for(int cell : cells){
            int x=Point2.x(cell), y=Point2.y(cell);
            if(!cells.contains(pack(x,y-1))) edge(edges,x,y,0);
            if(!cells.contains(pack(x+1,y))) edge(edges,x+1,y,1);
            if(!cells.contains(pack(x,y+1))) edge(edges,x+1,y+1,2);
            if(!cells.contains(pack(x-1,y))){
                edge(edges,x,y+1,3);
                int end=x+1;
                while(cells.contains(pack(end,y))) end++;
                runs.add(world(x),world(y),(end-x)*tilesize,tilesize);
            }
        }
        int islands=0;
        while(!edges.isEmpty()) if(trace(edges)) islands++;
        if(bridges&&islands>1) connect(list);
    }

    private static float world(int x){ return (x-.5f)*tilesize; }
    private static void edge(Map<Integer,Integer> map,int x,int y,int d){
        map.merge(pack(x,y),1<<d,(a,b)->a|b);
    }

    private boolean trace(Map<Integer,Integer> edges){
        int start=edges.keySet().iterator().next(), p=start;
        int first=Integer.numberOfTrailingZeros(edges.get(start)), d=first, turns=0;
        FloatSeq path=new FloatSeq();
        do{
            int remaining=edges.get(p) & ~(1<<d);
            if(remaining==0) edges.remove(p); else edges.put(p,remaining);
            int x=Point2.x(p)+dx[d], y=Point2.y(p)+dy[d];
            p=pack(x,y);
            // Prefer the left turn at a diagonal contact; never cross two loops.
            int choices=edges.getOrDefault(p,0) | (p==start ? 1<<first : 0);
            int left=(d+1)&3;
            int next=(choices & (1<<left))!=0 ? left : Integer.numberOfTrailingZeros(choices);
            if(d!=next){
                int turn=next==left ? 1 : -1;
                turns+=turn;
                float wx=world(x), wy=world(y);
                if(!round) path.add(wx,wy);
                else {
                    float r=tilesize*.18f;
                    float cx=wx+r*(dx[next]-dx[d]), cy=wy+r*(dy[next]-dy[d]);
                    for(int i=0;i<=5;i++){
                        double a=i*Math.PI/10;
                        float u=(float)Math.sin(a)*r, v=(float)Math.cos(a)*r;
                        path.add(cx+u*dx[d]-v*dx[next],cy+u*dy[d]-v*dy[next]);
                    }
                }
            }
            d=next;
        }while(p!=start || d!=first);
        float[] loop=path.toArray();
        loops.add(loop);
        return turns>0;
    }

    // Prim over occupied rectangles. Touching sites cost zero, so each connected
    // contour is exhausted before drawing a bridge to another component.
    private void connect(List<Flow.Site> list){
        int n=list.size();int[] parent=new int[n];float[] best=new float[n];
        Arrays.fill(best,Float.POSITIVE_INFINITY);best[0]=0;
        for(int k=0;k<n;k++){
            int u=-1;
            for(int i=0;i<n;i++)if(best[i]>=0 && (u<0||best[i]<best[u]))u=i;
            Flow.Site a=list.get(u);
            if(k!=0) bridge(a,list.get(parent[u]));
            best[u]=-1;
            for(int i=0;i<n;i++)if(best[i]>0){
                Flow.Site b=list.get(i);
                int dx=Math.max(0,Math.max(a.left()-b.left()-b.block.size,b.left()-a.left()-a.block.size));
                int dy=Math.max(0,Math.max(a.bottom()-b.bottom()-b.block.size,b.bottom()-a.bottom()-a.block.size));
                float d=dx*dx+dy*dy;
                if(d<best[i]){best[i]=d;parent[i]=u;}
            }
        }
    }
    private static float nearest(int x,int n,int y,int m){
        return Math.max(x,Math.min(x+n,(Math.max(x,y)+Math.min(x+n,y+m))*.5f));
    }
    private void bridge(Flow.Site a,Flow.Site b){
        int n=a.block.size,m=b.block.size;
        float ax=nearest(a.left(),n,b.left(),m),ay=nearest(a.bottom(),n,b.bottom(),m);
        float bx=nearest(b.left(),m,a.left(),n),by=nearest(b.bottom(),m,a.bottom(),n);
        boolean corner=(ax==a.left()||ax==a.left()+n)&&(ay==a.bottom()||ay==a.bottom()+n);
        if(ax==bx&&ay==by&&(!corner||!round))return;
        if(round&&corner){
            float r=.18f*(1f-(float)Math.sqrt(.5));
            ax+=ax==a.left()?r:-r;ay+=ay==a.bottom()?r:-r;
            bx+=bx==b.left()?r:-r;by+=by==b.bottom()?r:-r;
        }
        links.add((ax-.5f)*tilesize,(ay-.5f)*tilesize,(bx-.5f)*tilesize,(by-.5f)*tilesize);
    }

    // A manually grouped cluster can span the entire map. Only fade nearby stretches.
    static void segment(PlacementFade fade,float alpha,float x,float y,float tx,float ty){
        float dx=tx-x,dy=ty-y;
        int n=fade.lineAlpha(x,y,tx,ty)==1?1:Math.max(1,(int)Math.ceil(Math.hypot(dx,dy)/4));
        for(int i=0;i<n;i++){
            float f=(i+.5f)/n,weight=fade.clusterAlpha(x+dx*f,y+dy*f);
            if(weight<=0)continue;
            arc.graphics.g2d.Draw.alpha(weight*alpha);
            Lines.line(x+dx*i/n,y+dy*i/n,x+dx*(i+1)/n,y+dy*(i+1)/n,false);
        }
    }
    void strokeNear(PlacementFade fade,float alpha){
        float[] a=links.items;
        for(int i=0;i<links.size;i+=4)segment(fade,alpha,a[i],a[i+1],a[i+2],a[i+3]);
        for(float[] loop:loops)for(int i=0,j=loop.length-2;i<loop.length;j=i,i+=2)
            segment(fade,alpha,loop[j],loop[j+1],loop[i],loop[i+1]);
    }
    void fillNear(PlacementFade fade,float alpha){
        float[] a=runs.items;
        for(int i=0;i<runs.size;i+=4){
            float x=a[i],y=a[i+1],w=a[i+2],h=a[i+3];
            for(float at=0;at<w;at+=tilesize){
                float width=Math.min(w-at,tilesize),weight=fade.clusterAlpha(x+at+width/2,y+h/2);
                if(weight<=0)continue;
                arc.graphics.g2d.Draw.alpha(weight*alpha);Fill.crect(x+at,y,width,h);
            }
        }
    }
    void fill(){
        float[] a=runs.items;
        for(int i=0;i<runs.size;i+=4) Fill.crect(a[i],a[i+1],a[i+2],a[i+3]);
    }
    void stroke(){
        float[] a=links.items;
        for(int i=0;i<links.size;i+=4) Lines.line(a[i],a[i+1],a[i+2],a[i+3]);
        for(float[] loop:loops) Lines.polyline(loop,loop.length,true);
    }
}
