package viola;

import arc.math.Mathf;
import arc.math.geom.*;
import arc.struct.*;
import java.util.*;

/** Shared air-only geometry. Native ground flow fields neither avoid these disks nor end at transfer range. */
final class CourierPath {
    static class Disk implements QuadTree.QuadTreeObject {
        float x,y,r;
        boolean active(){return true;}
        public void hitbox(Rect out){out.setCentered(x,y,2*r);}
    }
    private final ArrayList<Disk> pool=new ArrayList<>();
    private final Seq<Disk> near=new Seq<>(Disk.class);
    private final QuadTree<Disk> tree;
    final CourierCrowds crowds;
    private final float left,bottom,right,top;
    private int count;
    CourierPath(float left,float bottom,float right,float top){
        this.left=left;this.bottom=bottom;this.right=right;this.top=top;
        tree=new QuadTree<>(new Rect(left,bottom,right-left,top-bottom).grow(1));
        crowds=new CourierCrowds(tree.bounds);
    }
    void reset(){tree.clear();count=0;}
    void add(float x,float y,float range){
        if(!(range>0&&Float.isFinite(range)))return;
        if(count==pool.size())pool.add(new Disk());
        Disk d=pool.get(count++);d.x=x;d.y=y;d.r=range;tree.insert(d);
    }
    boolean inside(float x,float y){return x>=left&&x<=right&&y>=bottom&&y<=top;}
    boolean passable(float x,float y,float tx,float ty,float pad){
        return clear(x,y,tx,ty,pad)&&crowds.clear(x,y,tx,ty,pad);
    }
    boolean clear(float x,float y,float tx,float ty,float pad){
        return count==0||clear(tree,near,x,y,tx,ty,pad);
    }
    // Test the whole segment, not just grid cell centers. Split long diagonals to keep queries local.
    static <T extends Disk> boolean clear(QuadTree<T> tree,Seq<T> near,float x,float y,float tx,float ty,float pad){
        float dx=tx-x,dy=ty-y;
        if(Math.max(Math.abs(dx),Math.abs(dy))>512){
            float mx=x+dx*.5f,my=y+dy*.5f;
            return clear(tree,near,x,y,mx,my,pad)&&clear(tree,near,mx,my,tx,ty,pad);
        }
        near.clear();tree.intersect(Math.min(x,tx)-pad,Math.min(y,ty)-pad,Math.abs(dx)+2*pad,Math.abs(dy)+2*pad,near);
        float len2=dx*dx+dy*dy;
        for(int i=0;i<near.size;i++){
            var d=near.get(i);
            if(!d.active())continue;
            float t=len2==0?0:Mathf.clamp(((d.x-x)*dx+(d.y-y)*dy)/len2);
            if(Mathf.dst2(x+t*dx,y+t*dy,d.x,d.y)<=Mathf.sqr(d.r+pad))return false;
        }
        return true;
    }
    // Inside overlapping disks, sample exits from their union. Reject rays entering another gun's range.
    boolean escape(float x,float y,float pad,Vec2 out){
        if(clear(x,y,x,y,pad))return false;
        near.clear();tree.intersect(x-pad,y-pad,2*pad,2*pad,near);
        float best=Float.POSITIVE_INFINITY;out.set(x,y);
        for(int k=0;k<32;k++){
            float dx=Mathf.cosDeg(k*11.25f),dy=Mathf.sinDeg(k*11.25f),exit=0;
            for(int i=0;i<near.size;i++){
                var d=near.get(i);
                float depth=Mathf.sqr(d.r+pad)-Mathf.dst2(x,y,d.x,d.y);
                if(depth<0)continue;
                float dot=(d.x-x)*dx+(d.y-y)*dy;
                exit=Math.max(exit,dot+Mathf.sqrt(dot*dot+depth));
            }
            float reach=Math.min(dx==0?Float.POSITIVE_INFINITY:((dx>0?right:left)-x)/dx,
                dy==0?Float.POSITIVE_INFINITY:((dy>0?top:bottom)-y)/dy);
            if(reach<1)continue;
            float len=Math.min(reach,exit+8),tx=x+dx*len,ty=y+dy*len;
            float score=exit+Math.max(0,exit-reach)*4;
            if(score>=best)continue;
            // Penalize rather than forbid crossings if completely surrounded.
            crossings.clear();tree.intersect(Math.min(x,tx)-pad,Math.min(y,ty)-pad,Math.abs(tx-x)+2*pad,Math.abs(ty-y)+2*pad,crossings);
            for(int i=0;i<crossings.size;i++){
                var d=crossings.get(i);float r2=Mathf.sqr(d.r+pad);
                if(Mathf.dst2(x,y,d.x,d.y)<=r2)continue;
                float t=Mathf.clamp((d.x-x)*dx+(d.y-y)*dy,0,len);
                if(Mathf.dst2(x+t*dx,y+t*dy,d.x,d.y)<=r2)score+=10000;
            }
            if(score<best){best=score;out.set(tx,ty);}
        }
        return true;
    }
    private final Seq<Disk> crossings=new Seq<>(Disk.class);

    // Sparse weighted A*: no map-sized allocation or per-frame flood fill. Reuse scratch nodes across ships.
    private static final int step=32;
    private static final class Node implements Comparable<Node> {
        float x,y,g,f;Node prev;
        public int compareTo(Node other){return Float.compare(f,other.f);}
    }
    private final PriorityQueue<Node> open=new PriorityQueue<>();
    private final IntMap<Node> seen=new IntMap<>();
    private final ArrayList<Node> nodes=new ArrayList<>();
    private int used;
    private Node push(float x,float y,float g,float h,Node prev){
        if(used==nodes.size())nodes.add(new Node());
        var n=nodes.get(used++);n.x=x;n.y=y;n.g=g;n.f=g+1.2f*h;n.prev=prev;
        seen.put(Point2.pack((int)x/step,(int)y/step),n);open.add(n);return n;
    }
    // Output is a stack; the last point is the next waypoint. Only an actual safe endpoint counts.
    int plan(float x,float y,float gx,float gy,float radius,float pad,ArrayList<Vec2> path,int budget){
        path.clear();
        // A single disk covering the entire transfer area rules out every approach, even on huge maps.
        near.clear();tree.intersect(gx-pad,gy-pad,2*pad,2*pad,near);
        for(int i=0;i<near.size;i++){
            var d=near.get(i);
            if(Mathf.dst(gx,gy,d.x,d.y)+radius<=d.r+pad)return 0;
        }
        open.clear();seen.clear();used=0;push(x,y,0,0,null);
        int work=0;
        while(!open.isEmpty()&&work<budget){
            Node n=open.poll();
            if(seen.get(Point2.pack((int)n.x/step,(int)n.y/step))!=n)continue;
            work++;
            float dist=Mathf.dst(n.x,n.y,gx,gy),fraction=Math.min(1,Math.max(0,radius-2)/Math.max(.001f,dist));
            float tx=gx+(n.x-gx)*fraction,ty=gy+(n.y-gy)*fraction;
            if((work==1||work%8==0||dist<=radius+2*step)&&passable(n.x,n.y,tx,ty,pad)){
                path.add(new Vec2(tx,ty));
                for(Node at=n;at.prev!=null;at=at.prev)path.add(new Vec2(at.x,at.y));
                break;
            }
            for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
                if(i==0&&j==0)continue;
                float nx=n.x+i*step,ny=n.y+j*step;
                if(!inside(nx,ny))continue;
                float cost=n.g+(i*j==0?step:step*Mathf.sqrt2);
                Node old=seen.get(Point2.pack((int)nx/step,(int)ny/step));
                if(old!=null&&old.g<=cost+.001f||!passable(n.x,n.y,nx,ny,pad))continue;
                push(nx,ny,cost,Math.max(0,Mathf.dst(nx,ny,gx,gy)-radius),n);
            }
        }
        return work;
    }
}
