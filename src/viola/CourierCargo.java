package viola;

import arc.Core;
import java.util.*;
import mindustry.content.*;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;
import static mindustry.Vars.*;
import static viola.CourierPlan.*;

/** Existing material stays on the unit; never synthesize a transfer or clear a foreign flag. */
final class CourierCargo {
    private record Lease(int id,double flag,String stamp){}
    private static final Map<Unit,Lease> permitted=new IdentityHashMap<>();
    static void clear(){permitted.clear();}
    static void forget(Unit u){permitted.remove(u);}
    static boolean permitted(Unit u){
        var lease=permitted.get(u);
        return lease!=null&&lease.id==u.id&&lease.flag==u.flag&&lease.stamp==u.lastCommanded;
    }
    static boolean oldRoute(Unit u,Team team){
        if(world.height()>1000||u.flag<=0||u.flag>Integer.MAX_VALUE||u.flag!=(int)u.flag)return false;
        int tag=(int)u.flag;
        var b=world.build(tag/1000,tag%1000);
        if(!(b instanceof LogicBuild p)||b.tileX()!=tag/1000||b.tileY()!=tag%1000||p.team!=team||!CourierLogic.marked(p.code))return false;
        for(var link:p.links)if(CourierProcessors.linked(p,link)!=null)return true;
        return false;
    }
    static boolean canAdopt(Unit u,Team team,boolean allowFlag){
        if(!Courier.local()||!Core.settings.getBool(Courier.enabled,false)||player.team()!=team||u==player.unit()
            ||CourierFleet.limit(u.type,team.data().countType(u.type),false)<=0||!CourierFleet.freeMovement(u,team))return false;
        if(u.flag!=0&&(!allowFlag||!oldRoute(u,team)))return false;
        return u.stack.amount==0?u.flag!=0:u.stack.item==Items.silicon||u.stack.item==Items.phaseFabric;
    }
    static void permit(Unit u){if(u.flag!=0)permitted.put(u,new Lease(u.id,u.flag,u.lastCommanded));}
    static void prune(Team team){permitted.keySet().removeIf(u->!u.isValid()||u.team!=team||!permitted(u)||!oldRoute(u,team)||!(u.controller() instanceof mindustry.ai.types.CommandAI));}
    static Trip loaded(Unit u,double now){
        var t=new Trip(u,u.closestCore(),u.stack.item);t.picked=true;t.load=u.stack.amount;t.ready=now+delay;return t;
    }
    // Prefer a short direct handoff over a trip back to a full core. Reserve every destination once.
    static boolean redirect(Trip trip,Iterable<Building> customers,Collection<Trip> busy){
        if(!trip.picked||trip.load<=0||!trip.stops.isEmpty())return false;
        var reserved=new HashSet<Building>();
        for(var t:busy)if(t.item==trip.item)for(var stop:t.stops)reserved.add(stop.key().target());
        Building best=null;float minimum=Float.MAX_VALUE;
        for(var b:customers){
            if(reserved.contains(b)||b.team!=trip.unit.team||!CourierGoods.enabled(b,trip.item))continue;
            int have=b.items.get(trip.item),space=b.getMaximumAccepted(trip.item)-have;
            if(space<=0)continue;
            float score=trip.unit.dst(b)/Math.max(.1f,trip.unit.speed())+have*CourierGoods.period(b,trip.item);
            if(b.block!=Blocks.overdriveDome)score+=10000;
            if(score<minimum){minimum=score;best=b;}
        }
        if(best==null)return false;
        trip.stops.add(new Stop(new Key(best,trip.item),trip.load));trip.awaitingRoom=false;return true;
    }
}
