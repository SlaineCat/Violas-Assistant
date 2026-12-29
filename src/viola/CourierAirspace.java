package viola;

import arc.math.Mathf;
import arc.math.geom.*;
import arc.struct.Seq;
import java.util.*;
import mindustry.game.Team;
import mindustry.gen.Groups;
import mindustry.gen.Unit;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.defense.turrets.BaseTurret.BaseTurretBuild;
import static mindustry.Vars.*;

/** One per dispatcher. Only steer()'s own courier receives movement input. */
final class CourierAirspace {
    private static final class Flight {
        final ArrayList<Vec2> path=new ArrayList<>();
        float gx,gy,radius;
        double retry,last;
    }
    private final IdentityHashMap<Unit,Flight> flights=new IdentityHashMap<>();
    private final ArrayList<BaseTurretBuild> guns=new ArrayList<>();
    private final Seq<Unit> neighbors=new Seq<>(Unit.class);
    private final Vec2 aim=new Vec2(),yieldPoint=new Vec2();
    private Team own;
    private CourierPath space;
    private double now,scan,cleanup,traffic;
    private Set<Unit> couriers=Collections.emptySet();
    void couriers(Set<Unit> units){couriers=units;}
    private int buildings,budget;

    void clear(){
        own=null;space=null;flights.clear();neighbors.clear();guns.clear();buildings=-1;scan=cleanup=traffic=0;
    }
    void update(Team team,double tick){
        if(team==null||state==null||state.rules==null||world==null){clear();return;}
        if(own!=team||tick<now)clear();
        if(space==null){
            own=team;var r=state.rules;
            int x=r.limitMapArea?r.limitX:0,y=r.limitMapArea?r.limitY:0;
            int w=r.limitMapArea?r.limitWidth:world.width(),h=r.limitMapArea?r.limitHeight:world.height();
            space=new CourierPath(x*tilesize,y*tilesize,(x+w-1)*tilesize,(y+h-1)*tilesize);
        }
        now=tick;budget=4096;
        if(now>=cleanup){flights.values().removeIf(f->now-f.last>120);cleanup=now+120;}
        // Refresh membership less often than visibility and range. Never inspect hidden ammo or weapons.
        int size=Groups.build==null?0:Groups.build.size();
        if(now>=scan||buildings!=size){
            scan=now+15;buildings=size;guns.clear();
            for(int i=0;i<buildings;i++)if(Groups.build.index(i) instanceof BaseTurretBuild b)guns.add(b);
        }
        space.reset();
        for(int i=0;i<guns.size();i++){
            var b=guns.get(i);
            if(b.team==own||b.team==Team.derelict||!b.isValid()||state.rules.fog&&b.inFogTo(own))continue;
            if(b.block instanceof Turret t&&t.targetAir||b.block instanceof TractorBeamTurret beam&&beam.targetAir)
                space.add(b.x,b.y,b.range());
        }
        boolean refresh=now>=traffic;
        if(refresh){space.crowds.reset();traffic=now+6;}
        if(Groups.unit==null)return;
        for(int i=0;i<Groups.unit.size();i++){
            Unit u=Groups.unit.index(i);
            if(u.team==own){
                if(refresh&&!couriers.contains(u))space.crowds.add(u);
                continue;
            }
            if(u.team==Team.derelict||u.dead||state.rules.fog&&u.inFogTo(own))continue;
            if(!u.type.canAttack||!u.type.targetAir)continue;
            float range=0;
            for(int j=0;j<u.type.weapons.size;j++){
                var w=u.type.weapons.get(j);
                if(!w.noAttack&&w.bullet!=null&&w.bullet.collidesAir)
                    range=Math.max(range,w.range()+Mathf.len(w.x,w.y));
            }
            if(range>0)space.add(u.x,u.y,Math.max(range,u.range()));
        }
        if(refresh)space.crowds.finish();
    }

    private float margin(Unit u){return u.hitSize*.5f+4+u.speed()*.5f/Math.max(.03f,u.type.accel);}
    boolean danger(Unit u){
        return space!=null&&u.team==own&&!space.clear(u.x,u.y,u.x,u.y,margin(u));
    }
    boolean steer(Unit u,Position destination,float radius){
        if(space==null||u.team!=own)return false;
        float x=u.x,y=u.y,gx=destination.getX(),gy=destination.getY();
        // Leave enough room to brake after a turn or transfer. Don't wait for the next search to escape.
        float pad=margin(u);
        if(space.escape(x,y,pad,aim)){
            flights.remove(u);
            // A Flare's rotateMove applies thrust in its OLD direction first. Brake and turn instead
            // of flying deeper into the disk while swinging through a large heading change.
            if(!u.type.omniMovement&&arc.math.Angles.angleDist(u.rotation,u.angleTo(aim))>45){
                u.approach(Vec2.ZERO);u.lookAt(u.angleTo(aim));
            }else fly(u,aim);
            return false;
        }
        Position target=destination;
        space.crowds.endpoints(x,y,gx,gy,pad);
        if(space.inside(gx,gy)&&space.passable(x,y,gx,gy,pad)){
            flights.remove(u);
        }else{
            var f=flights.computeIfAbsent(u,key->new Flight());f.last=now;
            if(f.gx!=gx||f.gy!=gy||f.radius!=radius){
                f.gx=gx;f.gy=gy;f.radius=radius;f.retry=now;f.path.clear();
            }
            if(!space.inside(gx,gy)||!route(u,f,pad)){
                u.approach(Vec2.ZERO);return false;
            }
            target=f.path.get(f.path.size()-1);
        }
        fly(u,avoid(u,target,pad));return true;
    }
    private void fly(Unit u,Position p){u.command().moveTo(p,0,20);u.command().faceMovement();}

    private boolean route(Unit u,Flight f,float pad){
        var path=f.path;
        if(!path.isEmpty()){
            int last=path.size()-1;
            while(last>0){
                var next=path.get(last-1);
                if(!space.passable(u.x,u.y,next.x,next.y,pad))break;
                path.remove(last--);
            }
            var p=path.get(last);
            if(!u.within(p,4)&&space.passable(u.x,u.y,p.x,p.y,pad))return true;
            path.clear();
        }
        if(now<f.retry||budget<2048)return false;
        budget-=space.plan(u.x,u.y,f.gx,f.gy,f.radius,pad,path,2048);
        if(path.isEmpty()){f.retry=now+24;return false;}
        // Pull the string once, then check the next shortcut and the active leg against live disks each tick.
        for(int i=0;i<path.size()-1;i++){
            var p=path.get(i);
            if(space.passable(u.x,u.y,p.x,p.y,pad)){path.subList(i+1,path.size()).clear();break;}
        }
        return true;
    }

    // Closest approach in relative motion. No controller filter: command, logic and other couriers all count.
    private Position avoid(Unit u,Position target,float pad){
        float x=u.x,y=u.y,speed=u.speed(),look=12,reach=look*speed+40;
        var tree=own.data().unitTree;
        if(tree==null)return target;
        neighbors.clear();tree.intersect(x-reach,y-reach,2*reach,2*reach,neighbors);
        if(neighbors.isEmpty())return target;
        aim.set(target).sub(x,y).nor();float dx=aim.x,dy=aim.y;
        float first=look+1,side=0;
        for(int i=0;i<neighbors.size;i++){
            var v=neighbors.get(i);
            if(v==u||v.dead||!v.isFlying())continue;
            float rx=v.x-x,ry=v.y-y,vx=dx*speed-v.vel.x,vy=dy*speed-v.vel.y;
            // Do not swerve in lockstep with a coincident or parallel formation. Avoid only
            // closing traffic; the native physics step separates already overlapping units.
            if(rx*rx+ry*ry<.01f||vx*vx+vy*vy<.25f)continue;
            float gap=(u.hitSize+v.hitSize)*.5f+2;
            float t=(rx*vx+ry*vy)/Math.max(.001f,vx*vx+vy*vy);
            if(t<0||t>look||t>=first||Mathf.dst2(rx,ry,t*vx,t*vy)>=gap*gap)continue;
            float offset=dx*ry-dy*rx;
            if(rx*dx+ry*dy<0)continue;
            // Prefer the right side within a small dead band to avoid weaving on a tail chase.
            first=t;side=offset>=-gap*.15f?-1:1;
        }
        if(side==0)return target;
        // Both members of a head-on pair pass to their own right. Never swerve into fire or off-map.
        float ahead=Math.max(12,speed*Math.min(look,first+3)),lateral=Math.max(12,speed*5);
        for(int i=0;i<2;i++,side=-side){
            yieldPoint.set(x+dx*ahead-dy*side*lateral,y+dy*ahead+dx*side*lateral);
            if(space.inside(yieldPoint.x,yieldPoint.y)&&space.passable(x,y,yieldPoint.x,yieldPoint.y,pad))return yieldPoint;
        }
        return target;
    }
}
