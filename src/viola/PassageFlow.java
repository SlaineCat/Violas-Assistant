package viola;

import arc.math.geom.*;
import arc.struct.*;
import arc.util.Time;
import java.util.*;
import mindustry.ai.PathfindQueue;
import mindustry.ai.UnitCommand;
import mindustry.ai.UnitStance;
import mindustry.ai.types.CommandAI;
import mindustry.core.World;
import mindustry.gen.Unit;
import mindustry.gen.WaterMovec;
import mindustry.type.UnitType;
import static mindustry.Vars.*;

/** Reverse fields for destinations behind switchbacks. No writes to tiles, units' positions,
 * orders, formation offsets, controllers or physics footprints. Short lanes stay in BattleTraffic. */
final class PassageFlow {
    private static final int T=tilesize,maxFields=16,maxVisited=100000;
    private record Key(int destination,Class<?> movement,boolean drowns,UnitType type,float gx,float gy){}
    private static final class Field {
        final PathfindQueue queue=new PathfindQueue();
        final IntIntMap lengths=new IntIntMap(),cost=new IntIntMap(),next=new IntIntMap();
        final IntSet done=new IntSet();
        final int goal;
        final ArrayList<BattleFire.Gun> nearby=new ArrayList<>();
        final List<BattleFire.Gun> small;
        final BattleFire fire;
        final Vec2 target;
        final float margin;
        Field fallback;
        double last,retry=Double.POSITIVE_INFINITY;
        Field(Driver d,BattleFire fire){
            goal=d.key.destination;target=new Vec2(d.gx,d.gy);margin=d.u.hitSize*.5f+1.5f;
            this.fire=fire;small=fire!=null&&fire.guns().size()<=8?fire.guns():null;
            lengths.put(goal,0);cost.put(goal,0);next.put(goal,goal);queue.add(goal,0);
        }
        boolean safe(Unit u,float x,float y){
            if(fire==null||fire.guns().isEmpty())return true;
            if(small==null)fire.nearby(x,y,margin,nearby);
            var guns=small==null?nearby:small;
            for(int i=0;i<guns.size();i++){
                var g=guns.get(i);
                float dx=g.x()-x,dy=g.y()-y,r=g.range()+margin;
                if(dx*dx+dy*dy>r*r)continue;
                float inner=g.minRange()-margin;
                if(inner>0&&dx*dx+dy*dy<inner*inner)continue;
                if(fire.covers(g,u)&&!BattleWall.permit(g,target,0,margin))return false;
            }
            return true;
        }
        boolean extend(Unit u,int start,PassageFlow search){
            while(!queue.empty()&&!done.contains(start)&&done.size<maxVisited&&search.budget>0){
                int pos=queue.poll();search.budget--;
                if(!done.add(pos))continue;
                int x=Point2.x(pos),y=Point2.y(pos),length=lengths.get(pos,0);
                int base=cost.get(pos,0),toward=next.get(pos,pos);
                int dx=x-Point2.x(toward),dy=y-Point2.y(toward);
                for(int i=0;i<8;i++){
                    var step=Geometry.d8[i];int a=x+step.x,b=y+step.y,n=Point2.pack(a,b);
                    if(done.contains(n))continue;
                    boolean diagonal=step.x!=0&&step.y!=0;
                    int distance=length+(diagonal?14:10);
                    // Prefer fewer turns among safe routes. Keep physical length separate
                    // for queue order and the detour test across different movement types.
                    int penalty=pos==goal||u.type.omniMovement?0:12*(Math.abs(dx-step.x)+Math.abs(dy-step.y));
                    int score=base+(diagonal?14:10)+penalty;
                    if(cost.get(n,Integer.MAX_VALUE)<=score||!walk(u,a,b)||!safe(u,a*T,b*T))continue;
                    if(diagonal&&(!walk(u,x,b)||!walk(u,a,y)))continue;
                    lengths.put(n,distance);cost.put(n,score);next.put(n,pos);queue.add(n,score);
                }
            }
            return done.contains(start);
        }
    }
    private static final class Driver {
        final Unit u;
        final int id;
        final CommandAI ai;
        final Vec2 target;
        final String stamp;
        final int queued;
        final float gx,gy,radius;
        final Key key;
        final Vec2 want=new Vec2();
        int seen,cell;
        float rank,watchX,watchY,distance;
        double since,rest,release;
        boolean scheduled,protectedRoute,braking;
        BattleYield pull;
        Field route;
        int branch,join;
        double branchUntil,retryBranch;
        boolean active,checked,finished;
        Driver(Unit unit,CommandAI ai){
            u=unit;id=u.id;this.ai=ai;target=ai.targetPos;stamp=u.lastCommanded;queued=ai.commandQueue.size;
            gx=target.x;gy=target.y;var footprint=new Rect();u.hitboxTile(footprint);radius=footprint.width/2;
            key=new Key(Point2.pack(World.toTile(gx),World.toTile(gy)),u.solidity().getClass(),u.canDrown(),u.type,gx,gy);
        }
        boolean current(Unit unit,CommandAI a){
            return queued==a.commandQueue.size&&id==unit.id&&key.type==unit.type&&ai==a&&target==a.targetPos&&gx==target.x&&gy==target.y&&stamp==unit.lastCommanded;
        }
    }
    private final LinkedHashMap<Key,Field> fields=new LinkedHashMap<>();
    private final IdentityHashMap<Unit,Driver> drivers=new IdentityHashMap<>();
    private final ArrayList<Driver> moving=new ArrayList<>();
    private final Seq<Unit> nativeOrders=new Seq<>(Unit.class);
    private final int[] lookahead=new int[6];
    private final IntMap<Seq<Driver>> front=new IntMap<>();
    private final ArrayList<Seq<Driver>> pool=new ArrayList<>();
    private int used,plans,samples;
    private final IntSet trunk=new IntSet();
    private final BattleYield probe=new BattleYield();
    private static final Comparator<Driver> priority=Comparator.comparingDouble((Driver d)->d.rank).thenComparingInt(d->d.id);
    private int frame,budget,tiles,floors,scheduleCursor;
    private Object grid;
    private BattleFire threats;
    private BattleTraffic.Risk clearance;
    private int fireRevision;
    private double last,refresh;

    private void clearFront(){for(int i=0;i<used;i++)pool.get(i).clear();front.clear();used=0;}
    void reset(){fields.clear();drivers.clear();moving.clear();nativeOrders.clear();clearFront();frame=scheduleCursor=0;grid=null;threats=null;clearance=null;refresh=0;}
    private static boolean walk(Unit u,int x,int y){
        var t=world.tile(x,y);
        return t!=null&&t.inMapArea()&&BattleTerrain.pass(u,t)&&!t.floor().damages()&&
            (!t.isDeep()||u instanceof WaterMovec||u.type.hovering||!u.canDrown());
    }
    private static boolean relevant(Unit u,CommandAI ai){
        return u.isValid()&&u.type!=null&&!u.type.flying&&u.isGrounded()&&u.solidity()!=null&&ai.targetPos!=null&&ai.attackTarget==null
            &&ai.currentCommand()==UnitCommand.moveCommand&&!ai.hasStance(UnitStance.ram)&&!ai.hasStance(UnitStance.patrol)
            &&!ai.hasStance(UnitStance.holdPosition)&&!ai.hasStance(UnitStance.boost)&&!(ai.hasStance(UnitStance.pursueTarget)&&u.hasTarget)
            &&(ai.targetBuild==null||ai.targetBuild.block==null||!ai.targetBuild.block.acceptsUnitPayloads);
    }
    Seq<Unit> select(Seq<Unit> ordered,double tick){return select(ordered,tick,null);}
    Seq<Unit> select(Seq<Unit> ordered,double tick,BattleFire fire){return select(ordered,tick,fire,true);}
    Seq<Unit> select(Seq<Unit> ordered,double tick,BattleFire hazards,boolean avoid){
        BattleFire fire=avoid?hazards:null;
        if(grid!=world.tiles||tick<last||tick-last>30)reset();
        clearance=hazards==null?null:hazards::clearanceRisk;
        // Construction on another front must not restart a large flood every tick. The next
        // stretch is always checked live, even while waiting for a fresh field.
        if(grid==null||threats!=fire||fire!=null&&fireRevision!=fire.revision()||tick>=refresh&&(tiles!=world.tileChanges||floors!=world.floorChanges)){
            fields.clear();grid=world.tiles;tiles=world.tileChanges;floors=world.floorChanges;
            threats=fire;fireRevision=fire==null?0:fire.revision();
            refresh=tick+45;
            for(var d:drivers.values())if(!d.finished)d.checked=false;
        }
        fields.values().removeIf(f->tick>=f.retry);
        last=tick;frame++;budget=12288;nativeOrders.clear();moving.clear();
        for(int i=0;i<ordered.size;i++){
            Unit u=ordered.get(i);
            if(u==null||!(u.controller() instanceof CommandAI ai)||!relevant(u,ai)){nativeOrders.add(u);continue;}
            Driver d=drivers.get(u);
            if(d==null||!d.current(u,ai)){d=new Driver(u,ai);drivers.put(u,d);d.since=tick;d.watchX=u.x;d.watchY=u.y;}
            d.seen=frame;
            if(prepare(d,tick))moving.add(d);else nativeOrders.add(u);
        }
        drivers.values().removeIf(d->d.seen!=frame);
        fields.values().removeIf(f->tick-f.last>45);
        schedule(ordered,tick);
        moving.sort(priority);
        return nativeOrders;
    }
    private static boolean roomToPass(Unit u,int x,int y){
        for(int i=-1;i<=1;i+=2)for(int j=-1;j<=1;j+=2)
            if(walk(u,x+i,y)&&walk(u,x,y+j)&&walk(u,x+i,y+j))return true;
        return false;
    }
    // Time to clear an approach includes the tail of the hull and one quarter turn.
    private static float pace(Unit u){
        float travel=12*T;
        float turn=u.type.omniMovement?0:90/Math.max(.1f,u.type.rotateSpeed*u.speedMultiplier);
        return travel/((travel+.6f*u.hitSize)/u.speed()+turn);
    }
    // Stagger departures only in the approach area. A faster unit may itself be
    // obstructed, so cap the delay and reconsider as it passes or leaves the order.
    private void schedule(Seq<Unit> ordered,double tick){
        int budget=8192,count=moving.size(),plans=8;
        for(int j=0;j<count;j++){
            int index=(j+scheduleCursor)%count;
            Driver d=moving.get(index);
            if(d.scheduled&&tick>=d.release)continue;
            Unit u=d.u;
            float speed=pace(u),delay=0;
            if(speed<=0)continue;
            if(d.scheduled&&frame%15!=0)continue;
            boolean first=!d.scheduled;
            Driver follower=null;
            float best=Float.MAX_VALUE;
            if(!roomToPass(u,u.tileX(),u.tileY())||threats!=null&&threats.danger(u,u.x,u.y)>0){
                d.release=0;d.scheduled=true;continue;
            }
            // Finish a whole comparison before recording a departure. Resume with the
            // next driver when a large order spans several updates.
            if(budget<ordered.size&&budget<8192){scheduleCursor=index;return;}
            budget-=ordered.size;
            for(int i=0;i<ordered.size;i++){
                Unit fast=ordered.get(i);
                Driver other=drivers.get(fast);
                if(other==null||other.finished||!first&&(!other.active||other.rank<d.rank-7*T))continue;
                if(other.key.destination!=d.key.destination||u.collisionLayer()!=fast.collisionLayer()||
                    !u.within(fast,32*T))continue;
                float fastPace=pace(fast);
                if(fastPace<=speed*1.12f)continue;
                float behind=other.active?other.rank-d.rank:fast.dst(d.gx,d.gy)-u.dst(d.gx,d.gy);
                if(behind>Math.min(24*T,32*T*(fastPace/speed-1)))continue;
                // Large hulls need a longer merge gap than light units.
                delay+=Math.min(100,(fast.hitSize*1.2f+2)/fast.speed()+(u.hitSize>16?59:14));
                if(other.active&&other.want.dot(u.x-fast.x,u.y-fast.y)>0){
                    float eta=u.dst(fast)/fast.speed();
                    if(eta<best){best=eta;follower=other;}
                }
            }
            d.scheduled=true;
            if(delay==0)d.release=0;
            else{
                if(first)d.release=tick+Math.min(2070,delay+48);
                if(follower!=null&&(d.pull==null||d.pull.ready(tick))&&plans>0&&d.ai.commandQueue.isEmpty()){
                    plans--;
                    if(d.pull==null)d.pull=new BattleYield();
                    d.pull.plan(u,follower.u,follower.want.x,follower.want.y,ordered,clearance,tick);
                }
            }
        }
    }
    private boolean prepare(Driver d,double tick){
        Unit u=d.u;int x=u.tileX(),y=u.tileY();d.cell=Point2.pack(x,y);
        float distance=u.dst(d.gx,d.gy);
        if(d.finished||distance<T*1.5f||!walk(u,x,y)||d.rest>tick)return false;
        if(!u.within(d.watchX,d.watchY,T*.6f)){
            d.since=tick;d.watchX=u.x;d.watchY=u.y;
        }
        boolean stalled=tick-d.since>=75;
        if(!d.active&&d.checked&&!stalled)return false;
        if(!d.checked){
            int goal=d.key.destination;
            if(!walk(u,Point2.x(goal),Point2.y(goal))||distance>256*T){d.rest=tick+60;return false;}
        }
        var field=fields.get(d.key);
        if(field==null){
            if(fields.size()>=maxFields)return false;
            fields.put(d.key,field=new Field(d,threats));
        }
        field.last=tick;
        if((!d.checked||!d.active&&stalled)&&clear(d,d.gx,d.gy,field)){
            d.active=false;d.checked=true;d.since=tick;return false;
        }
        if(!field.extend(u,d.cell,this)){
            // Exhaust the entire safe component before relaxing avoidance. A single unit
            // already inside a gun must not erase the safe field used by the rest of the group.
            if(!field.queue.empty()||field.fire==null||field.fire.guns().isEmpty()){
                if(field.queue.empty()||field.done.size>=maxVisited){
                    d.rest=tick+60;field.retry=Math.min(field.retry,d.rest);
                }
                return false;
            }
            field.retry=Math.min(field.retry,tick+60);
            if(field.fallback==null)field.fallback=new Field(d,null);
            field=field.fallback;
            if(!field.extend(u,d.cell,this)){
                if(field.queue.empty()||field.done.size>=maxVisited)d.rest=tick+60;
                return false;
            }
        }
        int length=field.lengths.get(d.cell,0);
        if(!d.checked||!d.active&&stalled){
            d.checked=true;
            // A large detour needs intermediate guidance even before the first bottleneck.
            d.active=stalled||length>distance*10/T+35||turns(field,d)||
                field.fire!=null&&!field.fire.guns().isEmpty()&&clear(d,d.gx,d.gy,null);
        }
        if(!d.active)return false;
        if(d.route!=field){d.route=field;d.branchUntil=0;}
        d.protectedRoute=field.fire!=null;
        // Keep a compact group together until its centre has cleared the exit. Hand back
        // the native formation sooner for a large force, or its own front row blocks it.
        float release=Math.max(T*2.5f,u.hitSize*.8f);
        if(d.ai.group!=null&&d.ai.group.units.size>12)release=Math.max(release,T*10);
        if(distance<release&&clear(d,d.gx,d.gy,field)){d.finished=true;return false;}
        // Doors can change solidity without a tile revision. Discard a stale edge
        // before taking a shortcut past it and rebuild on the next update.
        int into=field.next.get(d.cell,d.cell);
        if(!edge(u,d.cell,into)){
            fields.remove(d.key);d.checked=false;return false;
        }
        int p=d.cell,best=p,n=0;
        while(n<lookahead.length&&p!=field.goal){p=field.next.get(p,p);lookahead[n++]=p;}
        while(n>0){
            p=lookahead[--n];
            if(clear(d,Point2.x(p)*T,Point2.y(p)*T,field)){best=p;break;}
        }
        float ax=Point2.x(best)*T,ay=Point2.y(best)*T;
        if(best==d.cell&&u.within(ax,ay,.05f)&&stalled){d.checked=false;d.rest=tick+20;d.since=tick;return false;}
        // At a short, monotone staircase the two axes can make progress in turn.
        // Aim beyond the inside lip while the native collision resolves each axis.
        d.want.set(ax-u.x,ay-u.y);
        d.distance=d.want.len();
        if(!stalled&&!u.type.omniMovement&&best!=field.goal&&d.distance<2*T){
            if(u instanceof WaterMovec&&d.radius<3.8f){
                int ahead=best;
                for(int i=0;i<2;i++){
                    int next=field.next.get(ahead,ahead);
                    float bx=Point2.x(next)*T,by=Point2.y(next)*T;
                    if(next==ahead||Math.abs(bx-u.x)+.15f<Math.abs(ax-u.x)||Math.abs(by-u.y)+.15f<Math.abs(ay-u.y)
                        ||!u.within(bx,by,3*T)||!slide(d,field,bx,by))break;
                    ax=bx;ay=by;ahead=next;
                }
                d.distance=d.want.set(ax-u.x,ay-u.y).len();
            }else{
                int next=field.next.get(best,best);
                float bx=Point2.x(next)*T,by=Point2.y(next)*T;
                float nx=bx-ax,ny=by-ay;
                if((nx==0||ny==0)&&d.want.dot(nx,ny)>=-1&&slide(d,field,bx,by)){
                    // Preserve enough of the incoming component to clear the lip.
                    d.want.add(nx*Math.min(1f,d.distance*.62f/T),ny*Math.min(1f,d.distance*.62f/T));
                    d.distance=Math.max(d.distance,T);
                }
            }
        }
        d.rank=field.lengths.get(best,length)*T*.1f+u.dst(Point2.x(best)*T,Point2.y(best)*T);
        if(stalled&&u.type.omniMovement&&best!=d.cell){
            // Separation can pin a hovering unit against the lip. Align with the next
            // centreline before applying forward thrust again.
            int next=field.next.get(d.cell,d.cell);
            float dx=Point2.x(next)*T-u.x,dy=Point2.y(next)*T-u.y;
            if(Point2.x(next)==x&&Math.abs(dx)>.05f)d.want.x=dx;
            if(Point2.y(next)==y&&Math.abs(dy)>.05f)d.want.y=dy;
        }
        d.want.scl(1/Math.max(.01f,Time.delta)).limit(u.speed());
        return true;
    }
    private static boolean edge(Unit u,int from,int to){
        int x=Point2.x(from),y=Point2.y(from),a=Point2.x(to),b=Point2.y(to);
        return walk(u,a,b)&&(x==a||y==b||walk(u,x,b)&&walk(u,a,y));
    }
    private static boolean slide(Driver d,Field f,float bx,float by){
        Unit u=d.u;
        float r=d.radius;
        int left=World.toTile(Math.min(u.x,bx)-r),right=World.toTile(Math.max(u.x,bx)+r);
        int bottom=World.toTile(Math.min(u.y,by)-r),top=World.toTile(Math.max(u.y,by)+r);
        boolean wall=false;
        for(int x=left;x<=right;x++)for(int y=bottom;y<=top;y++){
            if(!f.safe(u,x*T,y*T))return false;
            if(!walk(u,x,y)){
                if(u.canPass(x,y))return false;
                wall=true;
            }
        }
        return wall;
    }
    private static boolean turns(Field f,Driver d){
        int p=d.cell,changes=0,dx=0,dy=0;
        for(int i=0;i<160&&p!=f.goal;i++){
            int n=f.next.get(p,p);int nx=Point2.x(n)-Point2.x(p),ny=Point2.y(n)-Point2.y(p);
            if(i>0&&nx*dx+ny*dy<=0&&++changes>=2)return true;
            dx=nx;dy=ny;p=n;
        }
        return false;
    }
    // Sweep the real tile footprint. A tank can thread a one-tile opening only with its
    // centre within ~0.1 world units of the centreline. Never cut a blocked inside corner.
    private static boolean clear(Driver d,float x,float y,Field field){
        Unit u=d.u;float dx=x-u.x,dy=y-u.y,r=d.radius;
        int steps=1+(int)(Math.max(Math.abs(dx),Math.abs(dy))/2);
        if(steps>1024)return false;
        for(int i=1;i<=steps;i++){
            float a=u.x+dx*i/steps,b=u.y+dy*i/steps;
            if(field!=null&&!field.safe(u,a,b))return false;
            int l=World.toTile(a-r),h=World.toTile(a+r),bottom=World.toTile(b-r),top=World.toTile(b+r);
            for(int j=l;j<=h;j++)for(int k=bottom;k<=top;k++)if(!walk(u,j,k))return false;
        }
        return true;
    }
    // Native separation can wedge two hulls across a corner. The follower can
    // vacate one adjacent centre, even when a diagonal retreat would hit a wall.
    private boolean makeRoom(Driver d,float dx,float dy){
        Unit u=d.u;
        int x=u.tileX(),y=u.tileY(),best=d.cell;
        // A shoulder may be perpendicular to the contact normal. At an inner
        // corner an upstream step can be the only way to release that contact.
        float score=-.25f*T;
        for(int i=0;i<4;i++){
            var step=Geometry.d4[i];
            float gain=-dx*step.x-dy*step.y;
            if(gain<=score)continue;
            int cell=Point2.pack(x+step.x,y+step.y);
            if(gain<=0&&d.route.lengths.get(cell,0)<=d.route.lengths.get(d.cell,0))continue;
            if(!probe.clear(u,(x+step.x)*T,(y+step.y)*T,clearance))continue;
            score=gain;best=cell;
        }
        if(best==d.cell)return false;
        d.branch=d.join=best;d.branchUntil=last+180;d.retryBranch=last+240;
        return followBranch(d);
    }
    private boolean canSplit(Driver d){
        return clearance!=null&&d.ai.commandQueue.isEmpty()&&d.ai.targetBuild==null;
    }
    private boolean reaches(Driver d,int cell,int join){
        for(int i=0;i<=24;i++){
            int x=Point2.x(cell),y=Point2.y(cell);
            if(!BattleTraffic.known(d.u,world.tile(x,y))||clearance.at(d.u,x*T,y*T)!=0)return false;
            if(cell==join)return true;
            int next=d.route.next.get(cell,cell);
            if(next==cell||!edge(d.u,cell,next))return false;
            int a=Point2.x(next),b=Point2.y(next);
            if(x!=a&&y!=b&&(!BattleTraffic.known(d.u,world.tile(x,b))||!BattleTraffic.known(d.u,world.tile(a,y))))return false;
            if(clearance.at(d.u,(x+a)*T*.5f,(y+b)*T*.5f)!=0)return false;
            cell=next;
        }
        return false;
    }
    private boolean followBranch(Driver d){
        if(last>=d.branchUntil)return false;
        float x=Point2.x(d.branch)*T,y=Point2.y(d.branch)*T;
        if(!canSplit(d)||d.u.within(x,y,T*.45f)||!probe.clear(d.u,x,y,clearance)||!reaches(d,d.branch,d.join)){
            d.branchUntil=0;return false;
        }
        d.distance=d.want.set(x-d.u.x,y-d.u.y).len();
        d.want.limit(d.u.speed());
        return true;
    }
    // Try a visible waypoint whose existing flow rejoins this route beyond the queue.
    // Only risk-free detours qualify, so neither peak nor cumulative exposure can rise.
    private boolean branch(Driver d,Driver ahead){
        Unit u=d.u,other=ahead.u;
        Field f=d.route;
        int p=d.cell;
        trunk.clear();
        for(int i=0;i<24&&p!=f.goal;i++){
            p=f.next.get(p,p);trunk.add(p);
        }
        float len=d.want.len();
        if(len<.001f)return false;
        float dx=d.want.x/len,dy=d.want.y/len;
        float width=(u.hitSize+other.hitSize)*.6f+2;
        float best=d.rank+Math.min(8*T,width+3*T)+Math.min(5*T,(float)(last-ahead.since)*u.speed()*.5f);
        int chosen=d.cell;
        for(int side=2;side<=7&&samples>0;side++)for(int sign=-1;sign<=1;sign+=2){
            for(int step=0;step<=6;step+=2){
                int a=World.toTile(u.x+(dx*step-dy*sign*side)*T);
                int b=World.toTile(u.y+(dy*step+dx*sign*side)*T);
                int cell=Point2.pack(a,b);
                if(!f.done.contains(cell)||trunk.contains(cell))continue;
                float x=a*T,y=b*T;
                float turn=arc.math.Angles.angleDist(u.rotation,u.angleTo(x,y));
                float cost=u.dst(x,y)+f.lengths.get(cell,0)*T*.1f;
                if(!u.type.omniMovement)cost+=turn*u.speed()/Math.max(.1f,u.type.rotateSpeed*u.speedMultiplier);
                if(!u.type.omniMovement&&turn>Math.max(35,120-u.hitSize*2))continue;
                if(cost>=best||!probe.clear(u,x,y,clearance))continue;
                // Refuse a diagonal shortcut through the very hull we meant to pass.
                float vx=x-u.x,vy=y-u.y;
                float t=arc.math.Mathf.clamp(((other.x-u.x)*vx+(other.y-u.y)*vy)/(vx*vx+vy*vy));
                if(other.dst(u.x+t*vx,u.y+t*vy)<Math.min(width,u.dst(other)-.01f))continue;
                int q=cell;
                for(int k=0;k<24&&samples-->0;k++){
                    int tx=Point2.x(q),ty=Point2.y(q);
                    if(other.within(tx*T,ty*T,width)||!BattleTraffic.known(u,world.tile(tx,ty))||
                        !walk(u,tx,ty)||clearance.at(u,tx*T,ty*T)!=0)break;
                    if(trunk.contains(q)){
                        if((tx*T-other.x)*dx+(ty*T-other.y)*dy>0){best=cost;chosen=cell;d.join=q;}
                        break;
                    }
                    q=f.next.get(q,q);
                }
            }
        }
        if(chosen==d.cell)return false;
        d.branch=chosen;d.branchUntil=last+150;d.retryBranch=last+180;
        return followBranch(d);
    }
    void guide(BattleDrive drive){
        clearFront();plans=3;samples=1024;
        float maxRadius=0;
        for(int i=0;i<moving.size();i++){
            var d=moving.get(i);Unit u=d.u;Vec2 v=d.want;
            int x=(int)(u.x/64),y=(int)(u.y/64);
            float radius=u.hitSize*.6f;
            float speed=u.speed();
            if(speed<=0||u.vel.len()>speed*1.7f)continue;
            // A parked unit in the open approach still has a physics body, but
            // does not reserve the lane. A pushed unit at a bend must move first.
            if(last<d.release){
                int a=u.tileX(),b=u.tileY();
                if(roomToPass(u,a,b)){
                    if(d.pull==null||!d.pull.move(u,drive,clearance,last))drive.drive(u,v,d.distance,true);
                }else d.release=0;
            }
            boolean waiting=last<d.release;
            boolean changing=!waiting&&followBranch(d);
            Driver obstacle=null;
            float nearest=Float.MAX_VALUE;
            int range=(int)((maxRadius+radius+5*T)/64)+1;
            // A leading hull reserves room around a bend, including across a thin wall:
            // PhysicsProcess separates overlapping bodies even on opposite sides of a corner.
            float limit=v.len(),dt=Math.max(.01f,Time.delta);
            if(!waiting)for(int a=x-range;a<=x+range;a++)for(int b=y-range;b<=y+range;b++){
                var row=front.get(Point2.pack(a,b));if(row==null)continue;
                for(int j=0;j<row.size;j++){
                    var ahead=row.get(j);Unit other=ahead.u;
                    if(ahead.key.destination!=d.key.destination||other.collisionLayer()!=u.collisionLayer())continue;
                    float space=other.hitSize*.6f+radius+(u.hitSize<=12?2:Math.max(1,(u.hitSize+other.hitSize)*.025f));
                    float dx=other.x-u.x,dy=other.y-u.y;
                    float range2=dx*dx+dy*dy;
                    if(!changing&&(!ahead.braking||last-ahead.since>480)&&last-d.since>240&&last-ahead.since>240&&last>=d.retryBranch&&range2<space*space&&
                        plans>0&&canSplit(d)&&last>=ahead.release){
                        plans--;d.retryBranch=last+30;
                        if(makeRoom(d,dx,dy)){changing=true;obstacle=null;limit=0;}
                    }
                    if(v.dot(dx,dy)<=0||changing&&v.dot(dx,dy)<.05f*space*v.len()||range2>(space+5*T)*(space+5*T))continue;
                    if(!changing&&range2<nearest&&Math.abs(v.crs(dx,dy))<v.len()*space&&
                        (last<ahead.release||pace(other)*1.15f<pace(u)||last-ahead.since>90&&last-d.since>45)){
                        nearest=range2;obstacle=ahead;
                    }
                    if(last<ahead.release||range2>(space+speed*dt+2)*(space+speed*dt+2))continue;
                    float gap=(float)Math.sqrt(range2)-space;
                    // The leader may turn into a wall on this step. Spend only the
                    // clearance already present, keeping its measured speed as a pace.
                    float lead=Math.max(0,other.vel.dot(dx,dy)/Math.max(.01f,gap+space));
                    limit=Math.min(limit,Math.max(0,Math.min(gap/dt,lead+gap*.5f)));
                }
            }
            int key=Point2.pack(x,y);var row=front.get(key);
            if(row==null){if(used==pool.size())pool.add(new Seq<>());front.put(key,row=pool.get(used++));}
            row.add(d);maxRadius=Math.max(maxRadius,radius);
            if(waiting)continue;
            if(obstacle!=null&&d.distance>T&&last>=d.retryBranch&&plans>0&&samples>0&&canSplit(d)&&roomToPass(u,u.tileX(),u.tileY())){
                plans--;d.retryBranch=last+24;
                if(branch(d,obstacle))limit=0;
            }
            boolean stopped=d.braking=limit<.001f;
            if(!stopped)v.limit(limit);
            // In a hull-width elbow the next segment becomes visible only for a
            // fraction of a tile. If the bow keeps circling it, crawl through the
            // turn, spending at most the remaining lateral slack on forward thrust.
            float room=d.distance;
            if(!changing&&d.distance>1&&last-d.since>=75&&u instanceof WaterMovec&&u.within(u.tileX()*T,u.tileY()*T,T*.5f))
                room=Math.min(room,Math.max(.05f,T*.5f-d.radius));
            drive.steer(u,v,room,stopped,!changing);
            if(changing&&clearance.at(u,u.x+u.vel.x*dt,u.y+u.vel.y*dt)!=0)u.vel.setZero();
            if(d.protectedRoute){
                // Constrain the actual heading as well as the ideal route. A tank may
                // start pushing before fully aligned and a ship turns under power.
                if(!d.route.safe(u,u.x+u.vel.x*dt,u.y+u.vel.y*dt)&&d.route.safe(u,u.x,u.y))
                    u.vel.setZero();
                drive.markSafeRoute(u);
            }
        }
    }
}
