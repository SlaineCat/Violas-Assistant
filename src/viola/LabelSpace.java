package viola;

import arc.math.geom.Rect;
import java.util.*;

/** Deterministic world coordinates: no viewport dependence. Rectangles stay put until a collision. */
final class LabelSpace {
    private final Map<Integer,List<Rect>> bins=new HashMap<>();
    private final Rect candidate=new Rect();
    private static int key(int x,int y){return (x<<16)^(y&65535);}
    private static int bin(float v){return (int)Math.floor(v/96f);}
    private int count;
    boolean grid;
    private float align(float v){return grid?PanelGrid.edge(v):v;}
    private float beyond(float v,int direction){
        if(!grid)return v+direction*2;
        float line=align(v);
        return (line-v)*direction>=0?line:line+direction*mindustry.Vars.tilesize;
    }
    void clear(){bins.clear();count=0;}
    void reserve(Rect rect){
        count++;
        for(int x=bin(rect.x);x<=bin(rect.x+rect.width);x++)for(int y=bin(rect.y);y<=bin(rect.y+rect.height);y++)
            bins.computeIfAbsent(key(x,y),k->new ArrayList<>()).add(rect);
    }
    private Rect collision(float x,float y,Rect box){
        if(grid)candidate.set(x,y,box.width,box.height);
        else candidate.set(x-1,y-1,box.width+2,box.height+2);
        for(int i=bin(candidate.x);i<=bin(candidate.x+candidate.width);i++)for(int j=bin(candidate.y);j<=bin(candidate.y+candidate.height);j++){
            var group=bins.get(key(i,j));if(group!=null)for(Rect other:group)if(candidate.overlaps(other))return other;
        }
        return null;
    }
    private boolean fit(Rect box,float x,float y){
        x=align(x);y=align(y);
        if(collision(x,y,box)!=null)return false;
        box.x=x;box.y=y;reserve(box);return true;
    }
    // Place large summaries before reserving buildings. Only another panel can displace them.
    void center(Rect b,Rect box){
        float x=align(b.x+(b.width-box.width)/2),y=align(b.y+(b.height-box.height)/2);
        float up=y,down=y,left=x,right=x;
        // Each jump clears one obstacle in one direction. Try the nearest ray first.
        for(int remaining=4*count;remaining>=0;remaining--){
            float distance=Math.min(Math.min(up-y,y-down),Math.min(x-left,right-x));
            float px=x,py=y;
            if(distance==up-y)py=up;
            else if(distance==y-down)py=down;
            else if(distance==x-left)px=left;
            else px=right;
            Rect other=collision(px,py,box);
            if(other==null){box.setPosition(px,py);reserve(box);return;}
            if(distance==up-y)up=beyond(other.y+other.height,1);
            else if(distance==y-down)down=beyond(other.y-box.height,-1);
            else if(distance==x-left)left=beyond(other.x-box.width,-1);
            else right=beyond(other.x+other.width,1);
        }
        box.setPosition(x,y);reserve(box);
    }
    void place(Rect b,Rect box,boolean retain){
        if(retain&&fit(box,box.x,box.y))return;
        Overlay.anchor(b,box);float x=box.x,y=box.y,lower=b.y-box.height-4,center=b.y+(b.height-box.height)/2;
        if(fit(box,x,y)||fit(box,x,lower)||fit(box,b.x+b.width+4,center)||fit(box,b.x-4-box.width,center))return;
        // Jump over the blocking rectangle, rather than moving one pixel each iteration.
        x=align(x);float up=align(y),down=align(lower);
        for(;;){
            Rect a=collision(x,up,box);if(a==null){fit(box,x,up);return;}up=beyond(a.y+a.height,1);
            Rect d=collision(x,down,box);if(d==null){fit(box,x,down);return;}down=beyond(d.y-box.height,-1);
        }
    }
}
