package viola;

import arc.math.geom.Vec2;
import arc.struct.IntMap;
import arc.struct.Seq;
import arc.util.Time;
import mindustry.ai.UnitCommand;
import mindustry.ai.UnitStance;
import mindustry.ai.types.CommandAI;
import mindustry.gen.Teamc;
import mindustry.gen.Unit;
import mindustry.gen.WaterMovec;
import mindustry.world.Tile;

import static java.lang.Math.*;
import static mindustry.Vars.*;

/** Route switchbacks first; use local lanes for straight constrictions. Keep original commands and collisions. */
final class BattleTraffic {
    private static final int T=tilesize, look=7, maxLength=12;
    final BattleDrive drive=new BattleDrive();
    private final PassageFlow flow=new PassageFlow();
    private final IntMap<Driver> drivers=new IntMap<>();
    private final IntMap<Gate> gates=new IntMap<>();
    private final Vec2 wish=new Vec2();
    private int frame, cursor, plans, samples;
    private Risk shoulder;
    private double now;

    interface Risk { float at(Unit unit,float x,float y); }

    // a = coordinate along the passage, b = transverse coordinate. Both in world units.
    private static final class Driver {
        Unit u;
        BattleYield pull;
        double wait;
        CommandAI ai;
        Teamc attack;
        Vec2 target;
        float tx,ty,a,b,entry,exit,side,diameter;
        int seen,sign,queue;
        double check,lastProgress,retry;
        float best;
        Gate gate;
        int bypass;
        float split,splitB,join;
        float forward(){return sign*(a-entry);}
        float rank(){return forward()-abs(b-gate.center)*.35f;}
        float arrival(){
            return (float)hypot(forward(),b-gate.center)/max(.001f,u.speed());
        }
    }

    private static final class Gate {
        final boolean vertical;
        final int first,last,low,high;
        final float center;
        final Seq<Driver> line=new Seq<>();
        int direction;
        double nextSplit;
        Gate(boolean vertical,int first,int last,int low,int high){
            this.vertical=vertical;this.first=first;this.last=last;this.low=low;this.high=high;
            center=(low+high)*T*.5f;
        }
    }

    void before(Seq<Unit> ordered){drive.before(ordered);}
    void reset(){shoulder=null;drive.reset();clearRoutes();}
    void clearRoutes(){flow.reset();resetLanes();}
    private void resetLanes(){drivers.clear();gates.clear();cursor=frame=0;now=0;}

    void steer(Seq<Unit> ordered,BattleFire fire,double tick){
        steer(ordered,fire,tick,true);
    }

    void steer(Seq<Unit> ordered,BattleFire fire,double tick,boolean avoid){
        if(ordered==null||ordered.isEmpty()||world==null||world.tiles==null||state==null||state.rules==null){reset();return;}
        var straight=flow.select(ordered,tick,fire,avoid);
        if(straight.isEmpty())resetLanes();else update(straight,fire==null?null:fire::danger,tick,fire==null?null:fire::clearanceRisk);
        flow.guide(drive);
    }

    void update(Seq<Unit> ordered,Risk risk,double tick){update(ordered,risk,tick,risk);}
    private void update(Seq<Unit> ordered,Risk risk,double tick,Risk clearance){
        if(world==null || world.tiles==null || world.width()==0 || world.height()==0 || state==null || state.rules==null || ordered==null || ordered.isEmpty()){
            reset();return;
        }
        if(tick<now || tick-now>30)resetLanes();
        now=tick;frame++;plans=2;samples=256;shoulder=clearance;
        for(Gate g:gates.values())g.line.clear();
        // Rotate the discovery budget, but service existing queues every frame.
        int scans=32;
        for(int i=0;i<ordered.size;i++){
            Unit u=ordered.get((cursor+i)%ordered.size);
            if(u==null || !u.isValid() || u.type==null || u.type.flying || !u.isGrounded() || u.solidity()==null ||
                !(u.controller() instanceof CommandAI ai) || ai.currentCommand()!=UnitCommand.moveCommand || ai.targetPos==null ||
                ai.hasStance(UnitStance.holdPosition) || ai.hasStance(UnitStance.boost) || ai.hasStance(UnitStance.ram) ||
                ai.hasStance(UnitStance.patrol) || (ai.hasStance(UnitStance.pursueTarget) && u.hasTarget) ||
                (ai.targetBuild!=null && ai.targetBuild.block!=null && ai.targetBuild.block.acceptsUnitPayloads) ||
                (ai.attackTarget!=null && ai.nearAttackTarget(u.x,u.y,u.range())) || u.within(ai.targetPos,T*1.5f))continue;
            Driver d=drivers.get(u.id);
            if(d==null || d.u!=u || d.ai!=ai || d.attack!=ai.attackTarget || d.target!=ai.targetPos || d.tx!=ai.targetPos.x || d.ty!=ai.targetPos.y || d.queue!=ai.commandQueue.size){
                d=new Driver();d.u=u;d.ai=ai;d.attack=ai.attackTarget;d.target=ai.targetPos;d.tx=d.target.x;d.ty=d.target.y;d.queue=ai.commandQueue.size;
                drivers.put(u.id,d);
            }
            if(d.seen==frame)continue;
            d.seen=frame;
            if(d.gate==null && tick>=d.check && scans>0){
                scans--;d.check=tick+8;
                discover(d);
            }
            Gate g=d.gate;
            if(g==null)continue;
            d.a=g.vertical?u.y:u.x;d.b=g.vertical?u.x:u.y;
            if((d.a-d.exit)*d.sign>T*(d.bypass==0?1.5f:3) || d.forward()<-T*(look+2) || abs(d.b-g.center)>T*7 ||
                !free(u,g.vertical,round(d.entry/T),g.low) || !free(u,g.vertical,round(d.exit/T),g.high)){
                d.gate=null;d.bypass=0;continue;
            }
            if(d.forward()>d.best+1){d.lastProgress=now;d.best=d.forward();}
            if(now-d.lastProgress>180){ // blocked exit / changed geometry: give native pathfinding a clean retry
                d.gate=null;d.bypass=0;d.check=now+45;continue;
            }
            g.line.add(d);
        }
        cursor=(cursor+32)%ordered.size;
        var it=drivers.values();while(it.hasNext())if(it.next().seen!=frame)it.remove();
        var active=gates.values();
        while(active.hasNext()){
            Gate g=active.next();
            if(g.line.isEmpty())active.remove();else guide(g,risk,ordered,clearance);
        }
    }

    private static Tile tile(boolean vertical,int a,int b){return vertical?world.tile(b,a):world.tile(a,b);}

    static boolean known(Unit u,Tile t){
        return t!=null && (!state.rules.fog || (fogControl!=null && fogControl.isVisibleTile(u.team,t.x,t.y)));
    }

    private static boolean free(Unit u,boolean v,int a,int b){
        Tile t=tile(v,a,b);
        return known(u,t) && BattleTerrain.pass(u,t) && !t.floor().damages() &&
            (!t.isDeep() || u instanceof WaterMovec || u.type.hovering || !u.type.canDrown);
    }

    private static boolean section(Unit u,boolean v,int a,int lo,int hi){
        if(free(u,v,a,lo-1) || free(u,v,a,hi+1))return false;
        for(int b=lo;b<=hi;b++)if(!free(u,v,a,b))return false;
        return true;
    }

    private void discover(Driver d){
        Unit u=d.u;
        float dx=d.tx-u.x,dy=d.ty-u.y;
        boolean v=abs(dy)>abs(dx);
        int s=(v?dy:dx)>0?1:-1;
        float a=v?u.y:u.x,b=v?u.x:u.y,goal=v?d.ty:d.tx;
        if((v?u.vel.y:u.vel.x)*s<-.1f)return;
        int start=round(a/T),side=round(b/T);
        for(int i=0;i<=look;i++){
            int x=start+i*s,y=side;
            if((goal-x*T)*s<T)break;
            if(!free(u,v,x,y)){
                if(!known(u,tile(v,x,y)) || i==0)return;
                // Search only the immediate lips of the obstruction, never through another wall.
                int toward=(v?d.tx:d.ty)>b?1:-1;
                for(int l=1;l<=2;l++){
                    if(free(u,v,x,side+toward*l)){y=side+toward*l;break;}
                    if(free(u,v,x,side-toward*l)){y=side-toward*l;break;}
                }
                if(y==side)return;
            }
            int lo=y,hi=y;
            while(y-lo<3 && free(u,v,x,lo-1))lo--;
            while(hi-lo<3 && free(u,v,x,hi+1))hi++;
            if(hi-lo>=3){if(y!=side)return;continue;}
            if(!known(u,tile(v,x,lo-1)) || !known(u,tile(v,x,hi+1)))return;
            int first=x,last=x;
            while(last-first<maxLength && section(u,v,first-1,lo,hi))first--;
            while(last-first<maxLength && section(u,v,last+1,lo,hi))last++;
            int entry=s>0?first:last,exit=s>0?last:first;
            if(last-first>=maxLength || (goal-exit*T)*s<T || !free(u,v,exit+s,y))return;
            if((entry*T-a)*s>0){
                float projected=b+((v?d.tx:d.ty)-b)*(entry*T-a)/(goal-a);
                if(abs(projected-(lo+hi)*T*.5f)>T*2.5f)return;
                for(int j=min(side,lo);j<=max(side,hi);j++)if(!free(u,v,entry-s,j))return;
            }
            int key=((first*32768+lo)*2+(v?1:0));
            Gate g=gates.get(key);
            if(g==null){g=new Gate(v,first,last,lo,hi);gates.put(key,g);}
            if(g.last!=last || g.high!=hi)return;
            d.gate=g;d.entry=entry*T;d.exit=exit*T;d.sign=s;d.side=b-g.center;
            // PhysicsProcess uses .6 * hitSize for the body radius (not Unit.physicSize()).
            d.diameter=max(6,u.hitSize*1.2f+.3f);d.lastProgress=now;d.best=(a-d.entry)*s;
            return;
        }
    }

    private void guide(Gate g,Risk risk,Seq<Unit> ordered,Risk clearance){
        g.line.sort((a,b)->{int c=Float.compare(b.rank(),a.rank());return c==0?Integer.compare(a.u.id,b.u.id):c;});
        Driver lead=g.line.first();
        float width=(g.high-g.low+1)*T,largest=0,hull=0;
        boolean retained=false,opposite=false,split=false;
        for(Driver d:g.line){
            largest=max(largest,d.diameter);
            hull=max(hull,min(7.8f,d.u.hitSize*.66f));
            if(d.sign==g.direction)retained=true;
            if(d.sign!=lead.sign)opposite=true;
            if(d.bypass!=0)split=true;
        }
        if(!retained)g.direction=lead.sign;
        float offset=(width-hull)*.47f;
        boolean two=2*offset>=largest;
        Driver first=null;
        if(!two&&!opposite&&!split){
            for(Driver d:g.line){
                if(d.forward()>=0||d.attack!=null)continue;
                if(first==null||d.arrival()<first.arrival())first=d;
            }
        }
        Driver left=null,right=null,waiting=null;
        for(Driver d:g.line){
            int s=d.sign;
            float f=d.forward(),out=(d.a-d.exit)*s;
            if(d.bypass!=0){
                if(risk!=null && d.ai.attackTarget==null && d.ai.targetBuild==null && d.queue==0 && followSplit(d,risk))continue;
                d.bypass=0;d.gate=null;d.check=now+10;continue;
            }
            if(out>T*.98f)continue; // rear has cleared; native formation and destination resume
            if(first!=null&&first!=d&&f<-2*T&&d.attack==null&&d.queue==0&&d.tx==first.tx&&d.ty==first.ty&&
                first.u.speed()>d.u.speed()*1.12f&&clearance!=null&&clearance.at(d.u,d.u.x,d.u.y)==0){
                if((d.pull==null||d.pull.ready(now)&&now<d.wait)&&plans>0){
                    plans--;
                    if(d.pull==null){d.pull=new BattleYield();d.wait=now+150;}
                    float along=d.entry-first.a,side=g.center-first.b;
                    d.pull.plan(d.u,first.u,g.vertical?side:along,g.vertical?along:side,ordered,clearance,now);
                }
                if(d.pull!=null&&now<d.wait&&d.pull.move(d.u,drive,clearance,now))continue;
                if(abs(d.b-g.center)>(d.diameter+first.diameter)*.5f&&now<d.wait){
                    drive.drive(d.u,wish.setZero(),0);continue;
                }
            }
            boolean yielding=opposite && !two && s!=g.direction;
            float lane=g.center;
            if(two)lane+=(opposite?s:(d.side>=0?1:-1))*offset;
            Driver front=yielding?waiting:lane>g.center?right:left;
            float gap=front==null?Float.POSITIVE_INFINITY:front.forward()-f-(front.diameter+d.diameter)*.5f;
            if(!opposite && !split && front!=null && f<-2*T && gap<2*T && now>=g.nextSplit && plans>0 &&
                d.ai.attackTarget==null && d.ai.targetBuild==null && d.queue==0 && risk!=null && ((g.vertical?d.ty:d.tx)-d.exit)*s>=3*T){
                plans--;g.nextSplit=now+12;
                if(chooseSplit(d,risk)){split=true;followSplit(d,risk);continue;}
            }
            float advance=2*T;
            if(yielding){
                // Back out first. Park outside the oncoming lane only after the hull clears the lip.
                float hold=-max(T*2,largest+T);
                advance=hold-f;
                if(f<-T*1.1f){
                    int shift=(int)ceil(largest/T);
                    for(int dir=1;dir>=-1;dir-=2){
                        float pocket=g.center+dir*shift*T;
                        if(clear(d,d.a,d.b,d.a,pocket) && clear(d,d.a,pocket,d.entry+s*hold,pocket)){
                            lane=pocket;break;
                        }
                    }
                }
                waiting=d;
            }else if(lane>g.center)right=d;else left=d;
            if(front!=null){
                if(d.u.hitSize<=12&&f>=-2*T)gap-=1;
                if(now-front.lastProgress<10)d.lastProgress=now;
                advance=min(advance,max(0,gap));
                if(gap<2 && f<0 && !yielding){
                    // Stagger the tail even when two bodies are already wedged against the lip.
                    lane+=max(-T,min(T,d.side));
                    if(gap<0 && f>-1.5f*T)advance=min(advance,-1.5f*T-f);
                }
            }
            float error=lane-d.b;
            float slack=max(.06f,(width-(two?2*offset:0)-min(7.8f,d.u.hitSize*.66f))*.46f);
            if(f<0 && abs(error)>slack && advance>0)advance=min(advance,max(0,-T-f));
            if(!yielding && now-d.lastProgress>30 && f<0 && abs(error)>slack && f>-T)advance=-T-f;
            if(f<-T && !clear(d,d.a,d.b,d.a,lane))error=0;
            if(advance<0 && !clear(d,d.a,d.b,d.a-s*T,d.b))advance=0;
            if(advance>0 && !free(d.u,g.vertical,round(d.a/T)+s,round(d.b/T)))advance=0;
            steerVelocity(d,advance,error);
        }
    }

    private void steerVelocity(Driver d,float advance,float lateral){
        Unit u=d.u;
        float speed=u.speed(),dt=max(.1f,Time.delta);
        if(speed<=0 || u.vel.len()>speed*1.6f)return;
        float forward=d.sign*max(-speed,min(speed,advance/dt));
        float cross=max(-speed,min(speed,lateral/dt));
        wish.set(d.gate.vertical?cross:forward,d.gate.vertical?forward:cross).limit(speed);
        // Blend upstream; use tighter damping at the lip (some tile hitboxes have only .1 world units of slack).
        float gain=min(1,dt*(d.bypass!=0?.84f:d.forward()<-2*T?.32f:.68f));
        if(u.type.omniMovement){
            wish.set(u.vel.lerp(wish,gain));
            if(abs(advance)<.05f){if(d.gate.vertical)wish.y=0;else wish.x=0;}
        }
        drive.drive(u,wish,max(abs(advance),abs(lateral)));
    }

    // Optional parallel passage. Both paths start and end at identical points. Unknown tiles are not free.
    private static boolean clear(Driver d,float a,float b,float endA,float endB){
        int x=round(a/T),y=round(b/T),ex=round(endA/T),ey=round(endB/T);
        for(int i=min(x,ex);i<=max(x,ex);i++)for(int j=min(y,ey);j<=max(y,ey);j++)
            if(!free(d.u,d.gate.vertical,i,j))return false;
        return true;
    }

    private boolean chooseSplit(Driver d,Risk risk){
        Gate g=d.gate;
        d.split=d.a;d.splitB=d.b;d.join=d.exit+d.sign*T*2;
        for(int side=0;side<2;side++){
            int sign=(d.side>=0?1:-1)*(side==0?1:-1);
            int edge=sign>0?g.high:g.low;
            int width=g.high-g.low+2;
            for(int offset=2;offset<=5;offset++){
                int start=edge+sign*offset,end=start+sign*(width-1);
                if(!clear(d,d.entry,start*T,d.exit,end*T))continue;
                int mid=(start+end)*T/2;
                if(abs(mid-g.center)>T*6 || !clear(d,d.split,g.center,d.split,mid) || !clear(d,d.join,mid,d.join,g.center))continue;
                d.bypass=mid;
                if(safe(d,risk)){d.retry=now+5;return true;}
                d.bypass=0;
            }
        }
        return false;
    }

    private boolean followSplit(Driver d,Risk risk){
        float remaining=(d.join-d.a)*d.sign;
        if(remaining<1 && abs(d.b-d.gate.center)<1)return false;
        if(now>=d.retry){d.retry=now+5;if(!safe(d,risk))return false;}
        float lane=remaining<1?d.gate.center:d.bypass;
        float advance=remaining<1 || (d.forward()<-T && abs(d.b-lane)>.5f)?0:remaining;
        steerVelocity(d,advance,lane-d.b);return true;
    }

    private boolean safe(Driver d,Risk risk){
        float base=d.gate.center,alt=d.bypass;
        Exposure direct=new Exposure(),wide=new Exposure();
        return direct.add(d,risk,d.split,d.splitB,d.split,base) && direct.add(d,risk,d.split,base,d.join,base) &&
            wide.add(d,shoulder,d.split,d.splitB,d.split,alt) && wide.add(d,shoulder,d.split,alt,d.join,alt) &&
            wide.add(d,shoulder,d.join,alt,d.join,base) && wide.peak<=direct.peak && wide.total<=direct.total;
    }

    private final class Exposure {
        float peak,total;
        boolean add(Driver d,Risk risk,float a,float b,float ea,float eb){
            boolean v=d.gate.vertical;
            float length=abs(ea-a)+abs(eb-b);
            int count=max(1,(int)ceil(length/(T*.5f)));
            for(int i=0;i<=count;i++){
                float x=a+(ea-a)*i/count,y=b+(eb-b)*i/count;
                int ax=round(x/T),by=round(y/T);
                if(!free(d.u,v,ax,by))return false;
                if(samples--<=0)return false;
                float cost=risk.at(d.u,v?y:x,v?x:y);
                if(!Float.isFinite(cost) || cost<0)return false;
                var floor=tile(v,ax,by).floor();
                float speed=d.u instanceof WaterMovec?(floor.shallow?1:1.3f):
                    d.u.type.hovering?1:(float)pow(floor.speedMultiplier,d.u.type.floorMultiplier);
                if(speed<=0)return false;
                peak=max(peak,cost);total+=cost*length*(i==0 || i==count?.5f:1)/(count*speed);
            }
            return true;
        }
    }
}
