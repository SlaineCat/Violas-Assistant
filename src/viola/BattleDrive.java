package viola;

import arc.math.Angles;
import arc.math.geom.Vec2;
import arc.struct.Seq;
import arc.util.Time;
import java.util.IdentityHashMap;
import mindustry.gen.Unit;

/** One steering step per game update, even when CommandAI already aimed at the final click. */
final class BattleDrive {
    private static final class Pose {
        int id,frame;
        float angle,speed;
        boolean protectedRoute;
    }
    private final IdentityHashMap<Unit,Pose> poses=new IdentityHashMap<>();
    private final Vec2 thrust=new Vec2();
    private int frame;

    void reset(){poses.clear();}
    void before(Seq<Unit> ordered){
        frame++;
        for(Unit u:ordered){
            if(u==null||u.type==null||u.type.flying)continue;
            Pose p=poses.computeIfAbsent(u,k->new Pose());
            p.frame=frame;p.id=u.id;p.angle=u.rotation;p.speed=u.vel.len();p.protectedRoute=false;
        }
        poses.values().removeIf(p->p.frame!=frame);
    }
    void markSafeRoute(Unit u){
        Pose p=poses.get(u);
        if(p!=null&&p.id==u.id)p.protectedRoute=true;
    }
    boolean followsSafeRoute(Unit u){
        Pose p=poses.get(u);
        return p!=null&&p.id==u.id&&p.protectedRoute;
    }
    void drive(Unit u,Vec2 wish,float distance){
        drive(u,wish,distance,false);
    }
    void drive(Unit u,Vec2 wish,float distance,boolean stopped){
        steer(u,wish,distance,stopped,false);
    }
    void steer(Unit u,Vec2 wish,float distance,boolean stopped,boolean passage){
        Pose p=poses.get(u);
        if(p!=null&&p.id!=u.id)p=null;
        float speed=wish.len();
        if(u.type.omniMovement){
            if(stopped)u.vel.setZero();else u.vel.set(wish);
            if(speed>.001f&&!u.hasTarget&&!u.isShooting){
                if(p!=null)u.rotation=p.angle;
                u.lookAt(wish.angle());
            }
            return;
        }
        float prior=p==null?u.vel.len():p.speed;
        if(p!=null)u.rotation=p.angle;
        if(speed<.00001f){u.vel.setZero();return;}
        float angle=wish.angle(),dt=Math.max(.01f,Time.delta);
        float step=Math.max(0,u.type.rotateSpeed*dt*u.speedMultiplier);
        if(u.type.rotateMoveFirst){
            u.lookAt(angle);
            float error=Angles.angleDist(u.rotation,angle);
            if(stopped||error>(passage?48f:3f)){u.vel.setZero();return;}
            if(error>3f){
                // Bound the arc by the distance left before the next corner.
                speed=Math.min(speed,distance*.82f*step/(dt*error));
                if(error>35)speed*=.3f;
            }
        }else{
            if(stopped){u.vel.setZero();return;}
            // A ship turns under forward thrust. Shorten its arc at a tight waypoint,
            // keeping room to align with the next stretch before crossing the lip.
            float error=Angles.angleDist(u.rotation,angle);
            if(error>.05f){
                float room=Math.min(4f,distance*.36f);
                speed=Math.min(speed,room*step/(dt*Math.max(step,error)));
                float side=u.hitSize<11?.2f:.08f;
                speed=Math.min(speed,side/(dt*Math.max(.0001f,Math.abs(arc.math.Mathf.sinDeg(error)))));
            }
        }
        u.vel.trns(u.rotation,Math.min(speed,prior));
        if(u.type.rotateMoveFirst)u.moveAt(thrust.trns(u.rotation,speed));
        else u.movePref(thrust.trns(angle,speed));
    }
}
