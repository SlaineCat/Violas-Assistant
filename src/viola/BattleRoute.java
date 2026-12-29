package viola;

import arc.math.Mathf;
import arc.math.geom.*;
import arc.struct.IntIntMap;
import arc.util.Time;
import java.util.*;
import mindustry.ai.PathfindQueue;
import mindustry.ai.types.CommandAI;
import mindustry.core.World;
import mindustry.gen.*;
import static mindustry.Vars.*;
import static viola.BattleFire.Gun;

/** Game-thread proof of a walkable detour. Never issue path requests on the controller's behalf. */
final class BattleRoute {
    private static final int T=tilesize, limit=8192;
    private final IdentityHashMap<Unit,Plan> plans=new IdentityHashMap<>();
    private final PathfindQueue open=new PathfindQueue();
    private final IntIntMap cost=new IntIntMap(),parent=new IntIntMap();
    private final ArrayList<Gun> nearby=new ArrayList<>();
    private final Vec2 wish=new Vec2();
    private final Rect box=new Rect();
    private int frame,budget,searches;
    private float now;

    private static final class Plan {
        final Position goal,queued;
        final CommandAI ai;
        final String stamp;
        final int count,id;
        final float x,y,reach,pad;
        int seen,tiles,floors,guns,index,probe;
        int[] path;
        float retry,yieldUntil,best,progress,gx,gy,radius;
        Plan(Unit u,Position dest,float reach,float pad){
            ai=u.command();stamp=u.lastCommanded;id=u.id;goal=dest;x=dest.getX();y=dest.getY();
            count=ai.commandQueue.size;queued=count==0?null:ai.commandQueue.first();
            this.reach=reach;this.pad=pad;
        }
        boolean matches(Unit u,Position dest,float range,float margin){
            return u.id==id&&u.controller()==ai&&stamp==u.lastCommanded&&goal==dest&&x==dest.getX()&&y==dest.getY()
                &&reach==range&&pad==margin&&count==ai.commandQueue.size&&(count==0||queued==ai.commandQueue.first());
        }
    }

    void reset(){plans.clear();nearby.clear();frame=0;now=0;}
    void begin(){frame++;now+=Time.delta;budget=limit;searches=4;}
    void end(){nearby.clear();plans.values().removeIf(p->p.seen!=frame);}

    // Only intervene on an approaching edge or while actually following a safe route.
    void steer(Unit u,Position dest,float reach,float pad,float thrust,BattleFire fire,Gun approaching,BattleDrive drive){
        Plan p=plans.get(u);
        if(p!=null&&!p.matches(u,dest,reach,pad))p=null;
        if(p==null){
            if(approaching==null)return;
            plans.put(u,p=new Plan(u,dest,reach,pad));
        }
        p.seen=frame;
        if(now<p.yieldUntil)return;
        if(p.path!=null&&(p.guns!=fire.guns().size()||(frame+u.id)%10==0)){
            // A different turret elsewhere must not keep an obsolete detour alive.
            fire.nearby(p.gx,p.gy,0,nearby);
            boolean valid=false;
            for(int i=0;i<nearby.size();i++){
                Gun g=nearby.get(i);
                if(g.x()==p.gx&&g.y()==p.gy&&g.range()+pad==p.radius&&fire.covers(g,u)){valid=true;break;}
            }
            p.guns=fire.guns().size();
            if(!valid){p.path=null;p.retry=now;}
        }
        if(p.path!=null){
            // Hand a clear exit back to the native controller, including formation spacing.
            if((p.gx-u.x)*(p.x-u.x)+(p.gy-u.y)*(p.y-u.y)<=0&&!u.within(p.gx,p.gy,p.radius+3*T)){
                plans.remove(u);return;
            }
            // Check even distant sections incrementally: don't follow a formerly safe fork
            // all the way to a sealed exit. This also catches edits with no change event.
            for(int i=0;i<12;i++){
                p.probe=Math.max(p.index,p.probe);
                int cell=p.path[p.probe++],x=Point2.x(cell),y=Point2.y(cell);
                if(!walk(u,x,y)||!safe(u,p,fire,x*T,y*T)){p.path=null;p.retry=now;break;}
                if(p.probe>=p.path.length){p.probe=p.index;break;}
            }
        }
        if(p.path==null){
            if(approaching==null||searches<=0||budget<limit/2)return;
            if(now<p.retry&&p.tiles==world.tileChanges&&p.floors==world.floorChanges&&p.guns==fire.guns().size()
                &&p.gx==approaching.x()&&p.gy==approaching.y()&&p.radius==approaching.range()+pad)return;
            searches--;p.tiles=world.tileChanges;p.floors=world.floorChanges;p.guns=fire.guns().size();
            p.gx=approaching.x();p.gy=approaching.y();p.radius=approaching.range()+pad;
            p.path=search(u,p,fire);p.retry=now+60;
            if(p.path==null)return;
            p.probe=p.index=0;p.progress=now;p.best=Float.MAX_VALUE;
        }
        // Validate the next stretch against live terrain and coverage, even between index rebuilds.
        u.hitboxTile(box);
        int next=Math.min(p.path.length-1,p.index+6);
        for(;next>=p.index;next--){
            int pos=p.path[next];
            float x=Point2.x(pos)*T,y=Point2.y(pos)*T;
            if(clear(u,p,fire,x,y,next==p.index))break;
        }
        if(next<p.index){p.path=null;p.retry=now+10;return;}
        int pos=p.path[next];
        wish.set(Point2.x(pos)*T-u.x,Point2.y(pos)*T-u.y);
        float distance=wish.len();
        if(next>p.index||distance<p.best-1){p.progress=now;p.best=distance;p.index=next;}
        if(now-p.progress>150){p.path=null;p.yieldUntil=now+180;return;}
        if(distance<1f&&next==p.path.length-1){plans.remove(u);return;}
        wish.limit(u.speed());
        if(u.type.omniMovement)wish.set(u.vel.approach(wish,2*thrust));
        drive.drive(u,wish,distance);
    }

    // Native ControlPathfinder owns the real order; its costs cannot exclude per-unit circles.
    // Sparse weighted A*, cardinal steps (no diagonal squeezing), bounded across the entire squad.
    private int[] search(Unit u,Plan p,BattleFire fire){
        open.clear();cost.clear();parent.clear();
        float arrival=Math.max(p.reach,T*.75f);
        // A click just outside the raw circle may put the hull inside. Aim for the nearest
        // safe tile beside that point, not the opposite (approach) side of the whole tower.
        if(p.reach==0){
            fire.nearby(p.x,p.y,p.pad+T*.75f,nearby);
            for(int i=0;i<nearby.size();i++){
                Gun g=nearby.get(i);
                if(fire.covers(g,u)&&!BattleWall.permit(g,p.goal,0,p.pad))
                    arrival=Math.max(arrival,g.range()+p.pad+T*1.5f-Mathf.dst(p.x,p.y,g.x(),g.y()));
            }
        }
        int sx=u.tileX(),sy=u.tileY(),start=Point2.pack(sx,sy);
        open.add(start,0);cost.put(start,0);
        while(!open.empty()&&budget>0){
            budget--;
            int pos=open.poll(),x=Point2.x(pos),y=Point2.y(pos),d=cost.get(pos,-1);
            if(d<0)continue;
            cost.put(pos,-1);
            if(Mathf.within(x*T,y*T,p.x,p.y,arrival)){
                int[] path=new int[d+1];
                for(int i=d;i>=0;i--){path[i]=pos;pos=parent.get(pos,start);}
                return path;
            }
            for(int i=0;i<4;i++){
                int a=x+Geometry.d4x[i],b=y+Geometry.d4y[i],n=Point2.pack(a,b);
                if(cost.get(n,Integer.MAX_VALUE)<=d+1)continue;
                if(!walk(u,a,b)||!safe(u,p,fire,a*T,b*T)){cost.put(n,-1);continue;}
                cost.put(n,d+1);parent.put(n,pos);
                open.add(n,d+1+1.2f*(Math.abs(a-p.x/T)+Math.abs(b-p.y/T)));
            }
        }
        return null;
    }
    private static boolean walk(Unit u,int x,int y){
        var tile=world.tile(x,y);
        return tile!=null&&tile.inMapArea()&&BattleTerrain.pass(u,tile)&&!tile.floor().damages()
            &&(!tile.isDeep()||!u.canDrown()||u.type.hovering||u instanceof WaterMovec);
    }
    private boolean safe(Unit u,Plan p,BattleFire fire,float x,float y){
        return safe(u,p,fire,x,y,p.pad);
    }
    private boolean safe(Unit u,Plan p,BattleFire fire,float x,float y,float margin){
        fire.nearby(x,y,margin,nearby);
        for(int i=0;i<nearby.size();i++){
            Gun g=nearby.get(i);
            if(g.minRange()>margin&&Mathf.within(x,y,g.x(),g.y(),g.minRange()-margin))continue;
            if(fire.covers(g,u)&&!BattleWall.permit(g,p.goal,p.reach,p.pad))return false;
        }
        return true;
    }
    private boolean clear(Unit u,Plan p,BattleFire fire,float x,float y,boolean following){
        float dx=x-u.x,dy=y-u.y;
        int steps=1+(int)(Mathf.len(dx,dy)/2);
        if(steps>40)return false;
        float r=box.width*.5f;
        for(int i=1;i<=steps;i++){
            float a=u.x+dx*i/steps,b=u.y+dy*i/steps;
            int left=World.toTile(a-r),right=World.toTile(a+r),bottom=World.toTile(b-r),top=World.toTile(b+r);
            for(int j=left;j<=right;j++)for(int k=bottom;k<=top;k++)if(!walk(u,j,k))return false;
            // A curved step can use part of the 1.5-unit buffer on the current
            // segment. Keep a full unit beyond the hull and plan new cuts at full margin.
            if(!safe(u,p,fire,a,b,following?p.pad-.5f:p.pad))return false;
        }
        return true;
    }
}
