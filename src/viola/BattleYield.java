package viola;

import arc.math.geom.*;
import arc.struct.Seq;
import arc.util.Time;
import mindustry.core.World;
import mindustry.gen.Groups;
import mindustry.gen.Unit;
import mindustry.gen.WaterMovec;
import static java.lang.Math.*;
import static mindustry.Vars.*;

/** A pull-off is local to a move order. A waiting vehicle never changes a command or backs down a channel. */
final class BattleYield {
    private final Vec2 wish=new Vec2();
    private final Rect box=new Rect();
    private float x,y;
    private double until;
    private boolean parked;
    private double retry;
    boolean ready(double tick){return !parked&&tick>=retry;}

    // Project the faster unit's approach onto the slower hull. Prefer the nearer shoulder.
    boolean plan(Unit u,Unit fast,float dx,float dy,Seq<Unit> column,BattleTraffic.Risk risk,double tick){
        retry=tick+30;
        float len=(float)hypot(dx,dy);
        if(len<.001f||risk==null)return false;
        dx/=len;dy/=len;
        float rx=u.x-fast.x,ry=u.y-fast.y;
        float along=rx*dx+ry*dy,side=ry*dx-rx*dy;
        float gap=(u.hitSize+fast.hitSize)*.6f+2;
        if(along<0||along>gap+10*tilesize||abs(side)>=gap)return false;
        for(int i=0;i<2;i++){
            float shift=(side<0?-1:1)*(i==0?1:-1)*gap-side;
            if(abs(shift)>8*tilesize)continue;
            float px=u.x-dy*shift,py=u.y+dx*shift;
            if(!clear(u,px,py,risk)||occupied(u,px,py))continue;
            boolean occupied=false;
            for(int k=0;k<column.size;k++){
                Unit other=column.get(k);
                if(other==null||other==u||other.collisionLayer()!=u.collisionLayer())continue;
                if(blocks(u,other,px,py)){occupied=true;break;}
            }
            if(occupied)continue;
            x=px;y=py;parked=true;
            retry=Double.POSITIVE_INFINITY;
            until=tick+Math.min(300,120+abs(shift)*2/max(.01f,u.speed()));
            return true;
        }
        return false;
    }
    private boolean blocks(Unit u,Unit other,float px,float py){
        if(other==u||other.collisionLayer()!=u.collisionLayer()||!other.isValid())return false;
        float dx=px-u.x,dy=py-u.y,length=dx*dx+dy*dy;
        float t=arc.math.Mathf.clamp(((other.x-u.x)*dx+(other.y-u.y)*dy)/max(.001f,length));
        return t>0&&other.within(u.x+t*dx,u.y+t*dy,(u.hitSize+other.hitSize)*.6f);
    }
    private boolean occupied(Unit u,float px,float py){
        // The native spatial index also includes idle and independently commanded bodies.
        float pad=u.hitSize*.6f+2*tilesize;
        return Groups.unit.intersect(min(u.x,px)-pad,min(u.y,py)-pad,abs(px-u.x)+2*pad,abs(py-u.y)+2*pad,
            (Unit other)->{return blocks(u,other,px,py);});
    }
    boolean move(Unit u,BattleDrive drive,BattleTraffic.Risk risk,double tick){
        if(!parked)return false;
        float distance=u.dst(x,y);
        if(distance<1||tick>=until||!clear(u,x,y,risk)||occupied(u,x,y)){
            parked=false;return false;
        }
        wish.set(x-u.x,y-u.y).scl(1/max(.01f,Time.delta)).limit(u.speed());
        drive.drive(u,wish,distance);
        if(risk.at(u,u.x+u.vel.x*Time.delta,u.y+u.vel.y*Time.delta)!=0)u.vel.setZero();
        return true;
    }
    boolean clear(Unit u,float px,float py,BattleTraffic.Risk risk){
        u.hitboxTile(box);
        float r=box.width*.5f-.001f;
        int n=1+(int)(u.dst(px,py)/2);
        if(n>48||risk==null)return false;
        for(int i=0;i<=n;i++){
            float a=u.x+(px-u.x)*i/n,b=u.y+(py-u.y)*i/n;
            if(risk.at(u,a,b)!=0)return false;
            for(int j=World.toTile(a-r);j<=World.toTile(a+r);j++)
                for(int k=World.toTile(b-r);k<=World.toTile(b+r);k++){
                    var t=world.tile(j,k);
                    if(!BattleTraffic.known(u,t)||!t.inMapArea()||!u.canPass(j,k)||t.floor().damages()
                        ||t.isDeep()&&!(u instanceof WaterMovec)&&!u.type.hovering&&u.canDrown())return false;
                }
        }
        return true;
    }
}
