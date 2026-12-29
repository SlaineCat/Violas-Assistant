package viola;

import arc.math.Mathf;
import arc.math.geom.*;
import arc.struct.Seq;
import arc.util.Time;
import java.util.ArrayList;
import mindustry.ai.UnitStance;
import mindustry.ai.types.CommandAI;
import mindustry.core.World;
import mindustry.gen.*;
import static mindustry.Vars.*;
import static viola.BattleFire.Gun;

/** Steer around a threatened edge. Never change position, collision, controller, target or waypoints. */
final class BattleWall {
    private final BattleRoute route=new BattleRoute();
    private final BattleDrive drive;
    BattleWall(){this(new BattleDrive());}
    BattleWall(BattleDrive drive){this.drive=drive;}
    private int cursor;
    private final ArrayList<Gun> nearby=new ArrayList<>(),edges=new ArrayList<>();
    private final Vec2 wish=new Vec2();
    private Unit unit;
    private Position dest;
    private float reach,pad,speed,look,thrust;

    void steer(Seq<Unit> ordered,BattleFire fire){
        if(ordered.isEmpty()||fire.guns().isEmpty()){reset();return;}
        route.begin();
        for(int i=0;i<ordered.size;i++){
            Unit u=ordered.get((cursor+i)%ordered.size);
            if(!(u.controller() instanceof CommandAI ai)||u.type.accel<=0||u.speed()<=0||
                ai.hasStance(UnitStance.holdPosition)||ai.hasStance(UnitStance.ram)||ai.hasStance(UnitStance.patrol))continue;
            Teamc hit=ai.attackTarget;
            if(hit!=null&&hit.team()==u.team)continue;
            Position goal=hit==null?ai.targetPos:hit;
            if(goal==null)continue;
            float range=hit instanceof Building?BattleFire.buildingRange(u):hit!=null?u.type.range:0;
            begin(u,goal,Math.max(0,range-2));
            if(!u.isFlying())look=Math.max(look,8*tilesize);
            fire.nearby(u.x,u.y,pad+look,nearby);
            for(int j=0;j<nearby.size();j++){
                Gun g=nearby.get(j);
                if(fire.covers(g,u))consider(g);
            }
            if(u.isFlying())apply();
            else if(!drive.followsSafeRoute(u))ground(fire);
        }
        cursor=(cursor+1)%ordered.size;
        route.end();clear();
    }
    private void clear(){unit=null;dest=null;nearby.clear();edges.clear();}
    void reset(){clear();route.reset();cursor=0;}

    private void ground(BattleFire fire){
        Unit u=unit;
        if(thrust<=0)return;
        if(reach>0&&u.within(dest,reach)){
            float vx=u.vel.x,vy=u.vel.y;
            apply();
            if(!u.type.omniMovement&&(vx!=u.vel.x||vy!=u.vel.y))drive.drive(u,u.vel,tilesize);
            return;
        }
        Gun approaching=null;
        float gx=dest.getX()-u.x,gy=dest.getY()-u.y;
        for(int i=0;i<edges.size();i++){
            Gun g=edges.get(i);
            float dx=g.x()-u.x,dy=g.y()-u.y;
            if(reach==0&&u.within(dest,pad+1.5f*tilesize)&&dest.within(g.x(),g.y(),g.range()+pad+tilesize)&&
                Mathf.len(dx,dy)>=g.range()&&Mathf.len(dx,dy)<=g.range()+pad+tilesize&&u.vel.dot(dx,dy)>0){
                u.vel.approach(wish.setZero(),2*thrust);return;
            }
            // Once committed, do not turn around at the far edge, or fight a retreat.
            if(Mathf.len(dx,dy)<g.range()+u.hitSize*.5f)return;
            float along=gx*dx+gy*dy;
            if(along<=0||u.vel.dot(dx,dy)<=0)continue;
            float t=Math.min(1,along/(gx*gx+gy*gy));
            if(Mathf.len(dx-t*gx,dy-t*gy)<g.range()+pad||Mathf.len(dx,dy)<g.range()+pad+2*tilesize)
                approaching=g;
        }
        route.steer(u,dest,reach,pad,thrust,fire,approaching,drive);
    }

    // A position inside THIS circle is an explicit push. A target building isn't: if the
    // unit can hit it from beyond the edge, the order can be satisfied without diving in.
    static boolean permit(Gun gun,Position goal,float reach,float pad){
        float d=Mathf.dst(goal.getX(),goal.getY(),gun.x(),gun.y());
        return d<=gun.range()&&(reach<=0||d+reach<gun.range()+pad);
    }
    void begin(Unit u,Position goal,float attackRange){
        unit=u;dest=goal;reach=attackRange;edges.clear();
        speed=u.speed();pad=u.hitSize*.5f+1.5f;
        thrust=speed*Mathf.clamp(u.type.accel)*Time.delta;
        // Decelerate before the hull reaches the edge, including the next simulation step.
        look=Math.min(24*tilesize,speed*(Time.delta+1f/Math.max(.025f,u.type.accel))+3);
    }
    void consider(Gun gun){
        float d=unit.dst(gun.x(),gun.y());
        if(d<gun.minRange()-pad||d>gun.range()+pad+look||permit(gun,dest,reach,pad))return;
        edges.add(gun);
    }
    void apply(){
        if(edges.isEmpty()||thrust<=0)return;
        Unit u=unit;Gun closest=null;
        float nx=0,ny=0,gap=Float.POSITIVE_INFINITY;
        for(int i=0;i<edges.size();i++){
            Gun g=edges.get(i);
            float dx=u.x-g.x(),dy=u.y-g.y(),d=Mathf.len(dx,dy);
            if(d<.001f){dx=dest.getX()-u.x;dy=dest.getY()-u.y;d=Math.max(.001f,Mathf.len(dx,dy));}
            float clearance=u.dst(g.x(),g.y())-g.range()-pad;
            float closing=-u.vel.dot(dx/d,dy/d);
            if(clearance>2+Math.max(0,closing)*look/speed)continue;
            if(clearance<gap){gap=clearance;closest=g;nx=dx/d;ny=dy/d;}
        }
        if(closest==null)return;
        float gx=dest.getX()-u.x,gy=dest.getY()-u.y;
        float along=nx*gy-ny*gx;
        float outward=nx*gx+ny*gy;
        float radial=u.vel.dot(nx,ny);
        boolean retreat=gap<0;
        if(!retreat&&radial>=0)return;

        // If we are already able to shoot or the destination is just under the hull margin,
        // brake instead of orbiting. Otherwise retain the forward half of a tangent detour.
        float remaining=Mathf.len(gx,gy)-reach;
        float side=along<0?-1:1;
        float lateral=0;
        if(remaining>pad&&outward<0&&u.vel.len2()>.00001f){
            float beyond=outward+u.dst(closest.x(),closest.y());
            lateral=side*speed*(beyond<0?1f:Mathf.clamp(Math.abs(along)/Math.max(1f,remaining)));
        }else if(outward>=0)lateral=nx*u.vel.y-ny*u.vel.x;
        float away=retreat?speed*Mathf.clamp(.22f-gap/Math.max(4,speed*4)):Math.max(0,radial);
        wish.set(nx*away-ny*lateral,ny*away+nx*lateral).limit(speed);
        // At an intersection, do not solve one threat by steering into the next.
        for(int i=0;i<edges.size();i++){
            Gun g=edges.get(i);if(g==closest)continue;
            float dx=u.x-g.x(),dy=u.y-g.y(),d=Mathf.len(dx,dy);
            if(d<.001f)continue;
            float room=Math.max(0,d-g.range()-pad-1);
            float excess=-wish.dot(dx/d,dy/d)-room*speed/look;
            if(excess>0)wish.add(dx/d*excess,dy/d*excess);
        }
        if(!u.isFlying()&&!passable(u,wish)){
            // On a shore or against a wall, try backing out before stopping.
            wish.set(nx,ny).scl(away);
            if(!passable(u,wish))wish.setZero();
        }
        // The original controller has already spent up to one acceleration step pushing
        // forward. Counter that step, then approach the new heading within one more step.
        u.vel.approach(wish.limit(speed),thrust+Math.min(thrust,Math.max(0,-radial)));
    }
    private static boolean passable(Unit u,Vec2 v){
        if(v.isZero())return true;
        float k=Math.min(tilesize,v.len()*6)/v.len();
        int x=World.toTile(u.x+v.x*k),y=World.toTile(u.y+v.y*k);
        return world.tile(x,y)!=null&&u.canPass(x,y);
    }
}
