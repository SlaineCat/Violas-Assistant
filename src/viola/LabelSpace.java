package viola;

import arc.math.geom.Rect;
import java.util.*;

/** Deterministic world coordinates: no viewport dependence. Rectangles stay put until a collision. */
final class LabelSpace {
    private final Map<Integer,List<Rect>> bins=new HashMap<>();
    private final Rect candidate=new Rect();
    private static int key(int x,int y){return (x<<16)^(y&65535);}
    private static int bin(float v){return (int)Math.floor(v/96f);}
    void clear(){bins.clear();}
    void reserve(Rect rect){
        for(int x=bin(rect.x);x<=bin(rect.x+rect.width);x++)for(int y=bin(rect.y);y<=bin(rect.y+rect.height);y++)
            bins.computeIfAbsent(key(x,y),k->new ArrayList<>()).add(rect);
    }
    private Rect collision(float x,float y,Rect box){
        candidate.set(x-1,y-1,box.width+2,box.height+2);
        for(int i=bin(candidate.x);i<=bin(candidate.x+candidate.width);i++)for(int j=bin(candidate.y);j<=bin(candidate.y+candidate.height);j++){
            var group=bins.get(key(i,j));if(group!=null)for(Rect other:group)if(candidate.overlaps(other))return other;
        }
        return null;
    }
    private boolean fit(Rect box,float x,float y){
        if(collision(x,y,box)!=null)return false;
        box.x=x;box.y=y;reserve(box);return true;
    }
    void place(Rect b,Rect box,boolean retain){
        if(retain&&fit(box,box.x,box.y))return;
        Overlay.anchor(b,box);float x=box.x,y=box.y,lower=b.y-box.height-4,center=b.y+(b.height-box.height)/2;
        if(fit(box,x,y)||fit(box,x,lower)||fit(box,b.x+b.width+4,center)||fit(box,b.x-4-box.width,center))return;
        // Jump over the blocking rectangle, rather than moving one pixel each iteration.
        float up=y,down=lower;
        for(;;){
            Rect a=collision(x,up,box);if(a==null){fit(box,x,up);return;}up=a.y+a.height+2;
            Rect d=collision(x,down,box);if(d==null){fit(box,x,down);return;}down=d.y-box.height-2;
        }
    }
}
