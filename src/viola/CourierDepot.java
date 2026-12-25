package viola;

import arc.math.geom.Vec2;
import java.util.*;
import mindustry.content.Items;
import mindustry.ai.types.LogicAI;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;
import static mindustry.Vars.*;

/** Short-lived parking instructions for known couriers, never for arbitrary aircraft near a core. */
final class CourierDepot {
    // Only the just-replaced processor may relinquish its own active lease. Never infer ownership
    // from a matching unit type, physical proximity, an old flag alone, or a former link.
    record Claim(Unit u,int id,LogicAI ai,String stamp,double flag,boolean ownedFlag){
        boolean release(LogicBuild source){
            if(u.id!=id||!u.isValid()||u.team!=source.team||u.controller()!=ai||ai.controller!=source
                ||u.lastCommanded!=stamp||u.flag!=flag||!CourierLogic.marked(source.code))return false;
            if(ownedFlag)u.flag=0;
            ai.controlTimer=0; // native LogicAI releases on its next update; other processors may rebind
            return true;
        }
    }
    static List<Claim> claims(LogicBuild p){
        var claims=new ArrayList<Claim>();var flags=new HashSet<Double>();
        for(var line:p.code.split("\n")){
            String[] a=line.trim().split("\\s+");
            if(a.length!=7||!a[0].equals("ucontrol")||!a[1].equals("flag"))continue;
            var v=p.executor.optionalVar(a[2]);
            if(v!=null&&!v.isobj&&Double.isFinite(v.numval)&&v.numval!=0)flags.add(v.numval);
        }
        for(Unit u:p.team.data().units)if(u.isValid()&&u.team==p.team&&u.controller() instanceof LogicAI ai&&ai.controller==p)
            claims.add(new Claim(u,u.id,ai,u.lastCommanded,u.flag,flags.contains(u.flag)));
        return claims;
    }
    private record Park(int id,String stamp,CoreBuild core,Vec2 point,double until){}
    private final Map<Unit,Park> parking=new IdentityHashMap<>();
    void clear(){parking.clear();}
    boolean active(){return !parking.isEmpty();}
    void release(Unit u){parking.remove(u);}
    void park(Unit u,double now){
        CoreBuild core=u.closestCore();
        if(core==null||!Courier.validCore(core,u.team)||!u.within(core,10*tilesize)||u.stack.amount!=0)return;
        parking.put(u,new Park(u.id,u.lastCommanded,core,point(u,core),now+180));
    }
    static Vec2 point(Unit u,Building core){
        var point=new Vec2();
        float angle=(u.id*137.508f)%360;
        float radius=(11+Math.floorMod(u.id,4))*tilesize;
        for(int i=0;i<16;i++){
            point.trns(angle+i*137.508f,radius).add(core.x,core.y);
            if(point.x>=tilesize&&point.y>=tilesize&&point.x<(world.width()-1)*tilesize&&point.y<(world.height()-1)*tilesize)return point;
        }
        return point.set(u.x,u.y);
    }
    static void waitOutside(Unit u,CoreBuild core,CourierAirspace air){
        if(air.danger(u)||u.within(core,10*tilesize))air.steer(u,point(u,core),tilesize);
        else u.approach(Vec2.ZERO);
    }
    void update(Team team,double now,boolean building,CourierAirspace air){
        for(var it=parking.entrySet().iterator();it.hasNext();){
            var entry=it.next();var u=entry.getKey();var p=entry.getValue();
            if(u.id!=p.id||u.lastCommanded!=p.stamp||u.stack.amount!=0||u==player.unit()||!Courier.validCore(p.core,team)
                ||!CourierFleet.idle(u,team)||CourierFleet.limit(u.type,team.data().countType(u.type),building)<=0||now>p.until){
                it.remove();continue;
            }
            if(!air.danger(u)&&(u.within(p.point,tilesize)||!u.within(p.core,14*tilesize))){
                u.approach(Vec2.ZERO);if(u.vel.len2()<.1f)it.remove();
            }else air.steer(u,p.point,tilesize);
        }
    }
    // Without a manifest, matching cargo alone never authorizes dispatch.
    record Legacy(Unit unit,int id,String stamp,mindustry.type.Item item,int amount,double flag){}
    static Legacy candidate(Unit u,Team team){
        if(!CourierCargo.canAdopt(u,team,true)||!Courier.validCore(u.closestCore(),team))return null;
        return new Legacy(u,u.id,u.lastCommanded,u.stack.item,u.stack.amount,u.flag);
    }
}
