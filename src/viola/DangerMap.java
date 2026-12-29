package viola;

import arc.math.geom.QuadTree;
import arc.math.geom.Rect;
import arc.struct.Seq;
import java.util.*;
import mindustry.entities.bullet.BulletType;
import mindustry.game.Team;
import mindustry.world.Block;
import mindustry.world.blocks.defense.turrets.Turret;
import static mindustry.Vars.tilesize;

/** Compare disks only within the same team and layer. Keep underlying disks for placement tests. */
final class DangerMap {
    static final int GUN=1,DROP=2;
    private static final double tau=Math.PI*2;
    record Zone(Team team,float x,float y,float radius,boolean spawn,boolean ground,boolean under,float min)
        implements QuadTree.QuadTreeObject {
        Zone {
            // Damage.completeDamage truncates world units to tiles. Keep a center marker for sub-tile radii.
            if(spawn)radius=Math.max(1f,(int)(radius/tilesize)*tilesize);
        }
        public void hitbox(Rect out){out.setCentered(x,y,2*radius);}
        int risk(Team own,float cx,float cy,Block block){
            if(team==own || team==Team.derelict || block.privileged)return 0;
            float dx=Math.abs(cx-x),dy=Math.abs(cy-y);
            if(spawn){
                // Damage.completeDamage rounds the source and tests all occupied tile centers.
                float half=(block.size-1)*tilesize*.5f,r=(int)(radius/tilesize)*tilesize;
                dx=Math.max(0,dx-half);dy=Math.max(0,dy-half);
                return dx*dx+dy*dy<=r*r?DROP:0;
            }
            if(!ground || !block.targetable || (!under && block.underBullets))return 0;
            float edge=radius+block.size*tilesize*.5f,d2=dx*dx+dy*dy;
            return d2<edge*edge && d2>=min*min?GUN:0;
        }
    }
    static boolean attacks(Block block,BulletType ammo){
        return block instanceof Turret t && t.targetGround && t.targetBlocks && (ammo==null||ammo.targetBlocks);
    }
    // Keep the actual intersection angles until tessellation, including the exact 0/2π seam.
    record Arc(Zone zone,double start,double end){}
    private record Span(double lo,double hi){}
    final List<Zone> zones;
    final List<Arc> arcs=new ArrayList<>();
    private final Seq<Zone> nearby=new Seq<>(Zone.class);
    private final QuadTree<Zone> tree;
    DangerMap(List<Zone> input){this(input,true);}
    DangerMap(List<Zone> input,boolean gunEdges){
        zones=List.copyOf(input);
        Rect bounds=new Rect(-1,-1,2,2),box=new Rect();
        for(var z:zones){z.hitbox(box);bounds.merge(box);}
        tree=new QuadTree<>(bounds.grow(1));
        // Duplicate geometries share a boundary, but may have different targeting rules.
        var unique=new LinkedHashMap<Disk,Zone>();
        for(var z:zones){
            tree.insert(z);
            if(gunEdges||z.spawn)unique.putIfAbsent(new Disk(z.team,z.x,z.y,z.radius,z.spawn),z);
        }
        var spans=new ArrayList<Span>();
        for(var z:unique.values())boundary(z,box,spans);
        nearby.clear();
    }
    private record Disk(Team team,float x,float y,float radius,boolean spawn){}
    private void boundary(Zone a,Rect box,List<Span> spans){
        spans.clear();nearby.clear();a.hitbox(box);tree.intersect(box,nearby);
        for(int i=0;i<nearby.size;i++){
            Zone b=nearby.get(i);
            if(a==b||a.team!=b.team||a.spawn!=b.spawn)continue;
            double dx=b.x-a.x,dy=b.y-a.y,r=a.radius,s=b.radius,d=Math.sqrt(dx*dx+dy*dy);
            if(d==0 && r==s)continue;
            if(d+r<=s)return;
            if(d>=r+s||d+s<=r)continue;
            double mid=Math.atan2(dy,dx),h=Math.acos(Math.max(-1,Math.min(1,(d*d+r*r-s*s)/(2*d*r))));
            double start=mid-h;if(start<0)start+=tau;
            double end=start+2*h;
            spans.add(new Span(start,Math.min(tau,end)));
            if(end>tau)spans.add(new Span(0,end-tau));
        }
        spans.sort(Comparator.comparingDouble(Span::lo));
        double at=0;
        for(Span s:spans){emit(a,at,s.lo);at=Math.max(at,s.hi);}
        emit(a,at,tau);
    }
    private void emit(Zone a,double start,double end){
        if(end-start>1e-6)arcs.add(new Arc(a,start,end));
    }
    void query(float x,float y,float margin,Seq<Zone> result){
        result.clear();tree.intersect(x-margin,y-margin,2*margin,2*margin,result);
    }
    int risk(Team own,int tx,int ty,Block block){
        float x=tx*tilesize+block.offset,y=ty*tilesize+block.offset,w=block.size*tilesize;
        nearby.clear();tree.intersect(x-w/2,y-w/2,w,w,nearby);
        int flags=0;
        for(int i=0;i<nearby.size && flags!=(GUN|DROP);i++)flags|=nearby.get(i).risk(own,x,y,block);
        return flags;
    }
}
