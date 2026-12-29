package viola;

import arc.math.Mathf;
import arc.math.geom.*;
import arc.struct.*;
import java.util.ArrayList;
import mindustry.gen.Unit;

/** Coarse, occupied cells only. Dense formations block shortcuts, never trigger an AA escape. */
final class CourierCrowds {
    private static final int size=32;
    private static final class Cell extends CourierPath.Disk {
        int col,row,count;
        boolean dense,open;
        Cell group;
        boolean active(){return !group.open;}
    }
    private final ArrayList<Cell> pool=new ArrayList<>();
    private final IntMap<Cell> cells=new IntMap<>();
    private final Seq<Cell> queue=new Seq<>(Cell.class),near=new Seq<>(Cell.class),opened=new Seq<>(Cell.class);
    private final QuadTree<Cell> tree;
    CourierCrowds(Rect bounds){tree=new QuadTree<>(bounds);}
    void reset(){tree.clear();cells.clear();opened.clear();}
    void add(Unit u){
        if(u.dead||!u.isFlying()||u.vel.len2()>1f)return;
        int col=Mathf.floor(u.x/size),row=Mathf.floor(u.y/size),key=Point2.pack(col,row);
        var c=cells.get(key);
        if(c==null){
            if(cells.size==pool.size())pool.add(new Cell());
            c=pool.get(cells.size);cells.put(key,c);
            c.col=col;c.row=row;c.x=(col+.5f)*size;c.y=(row+.5f)*size;
            c.count=0;c.r=0;c.dense=c.open=false;c.group=null;
        }
        c.count++;
        c.r=Math.max(c.r,Mathf.dst(c.x,c.y,u.x,u.y)+u.hitSize*.5f+size*.5f);
    }
    void finish(){
        // Count local density rather than pairs: piling hundreds of planes onto one spot stays linear.
        for(int k=0;k<cells.size;k++){
            Cell c=pool.get(k);int count=0;
            for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
                Cell n=cells.get(Point2.pack(c.col+i,c.row+j));
                if(n!=null)count+=n.count;
            }
            c.dense=count>=5;
        }
        // Bridge one empty cell, but keep distant formations independent and preserve their outlines.
        for(int k=0;k<cells.size;k++){
            Cell root=pool.get(k);if(!root.dense||root.group!=null)continue;
            root.group=root;queue.add(root);
            while(!queue.isEmpty()){
                Cell c=queue.pop();tree.insert(c);
                for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
                    Cell n=cells.get(Point2.pack(c.col+i,c.row+j));
                    if(n!=null&&n.dense&&n.group==null){n.group=root;queue.add(n);}
                }
            }
        }
    }
    // Open only the formations containing this trip's endpoints. Local yielding still applies.
    void endpoints(float x,float y,float gx,float gy,float pad){
        while(!opened.isEmpty())opened.pop().open=false;
        open(x,y,pad);open(gx,gy,pad);
    }
    private void open(float x,float y,float pad){
        if(tree.totalObjects==0)return;
        near.clear();tree.intersect(x-pad,y-pad,pad*2,pad*2,near);
        for(int i=0;i<near.size;i++){
            Cell c=near.get(i);
            if(!c.group.open&&Mathf.dst2(x,y,c.x,c.y)<=Mathf.sqr(c.r+pad)){
                c.group.open=true;opened.add(c.group);
            }
        }
    }
    boolean clear(float x,float y,float tx,float ty,float pad){
        return tree.totalObjects==0||CourierPath.clear(tree,near,x,y,tx,ty,pad);
    }
}
