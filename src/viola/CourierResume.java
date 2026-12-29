package viola;

import arc.Core;
import arc.struct.Seq;
import java.util.*;
import mindustry.ai.types.CommandAI;
import mindustry.game.Team;
import mindustry.gen.Unit;
import static mindustry.Vars.*;
import static viola.CourierPlan.*;
import static viola.Lang.t;

/** Only manifests actually interrupted by the player may be reclaimed. Never adopt arbitrary cargo. */
final class CourierResume {
    record Choice(Trip trip,CommandAI ai,String stamp,int queued,boolean orders){}
    private final Map<Unit,Trip> held=new IdentityHashMap<>();
    void clear(){held.clear();}
    int size(){return held.size();}
    void hold(Trip t){held.put(t.unit,t);}
    void prune(Team team){held.values().removeIf(t->t.unit.team!=team||t.id!=t.unit.id||!t.unit.isValid());}
    boolean held(Unit u){return held.containsKey(u);}
    private Choice choice(Trip t,Team team){
        Unit u=t.unit;
        if(!Courier.local()||!Core.settings.getBool(Courier.enabled,false)||player.team()!=team||player.unit()==u||u.id!=t.id
            ||held.get(u)!=t||!CourierFleet.movement(u,team)||u.flag!=t.acceptedFlag||u.flag!=0&&!CourierCargo.oldRoute(u,team)
            ||CourierFleet.limit(u.type,team.data().countType(u.type),false)==0)return null;
        if((u.isShooting||u.hasTarget||u.command().isAttacking())&&u.command().attackTarget==null)return null;
        if(u.stack.amount!=0&&(u.stack.item!=t.item||u.stack.amount>(t.picked?t.load:t.carried)||u.closestCore()==null))return null;
        var ai=u.command();
        boolean orders=ai.hasCommand()||ai.attackTarget!=null||!ai.commandQueue.isEmpty();
        // Even a confirmed host action must not cancel a teammate's orders.
        if(net.active()&&orders)return null;
        return new Choice(t,ai,u.lastCommanded,ai.commandQueue.size,orders);
    }
    List<Choice> choices(Seq<Unit> selected,Team team){
        var list=new ArrayList<Choice>();
        for(var t:held.values())if(selected.isEmpty()||selected.contains(t.unit,true)){
            var c=choice(t,team);if(c!=null)list.add(c);
        }
        return list;
    }
    boolean release(Choice c,Team team,boolean confirmed){
        var t=c.trip;var fresh=choice(t,team);
        if(!c.equals(fresh)||c.stamp!=fresh.stamp||c.orders&&!confirmed)return false;
        if(c.orders)c.ai.clearCommands();
        CourierCargo.permit(t.unit);held.remove(t.unit);return true;
    }
    void show(Courier courier){
        if(!Courier.local()||control==null||control.input==null)return;
        var team=player.team();var selection=control.input.selectedUnits;
        var list=choices(selection,team);
        var legacy=new ArrayList<CourierDepot.Legacy>();
        for(Unit u:selection.isEmpty()?team.data().units:selection)if(courier.availableForReturn(u)&&!CourierCargo.permitted(u)){
            var candidate=CourierDepot.candidate(u,team);if(candidate!=null)legacy.add(candidate);
        }
        if(list.isEmpty()&&legacy.isEmpty()){
            ui.showInfo(t("没有可恢复的外卖员。请先退出直接控制或战斗，使用移动模式，并检查机型上限和携带物品。",
                "No eligible couriers. Leave direct control or combat, use Move mode and check fleet limits and cargo."));return;
        }
        boolean cancel=list.stream().anyMatch(Choice::orders);
        Runnable apply=()->{
            int done=0;
            for(var c:list)if(courier.resume(c,cancel))done++;
            for(var old:legacy)if(courier.reclaim(old))done++;
            ui.showInfo(t("已恢复接单：","Available for delivery: ")+done+" / "+(list.size()+legacy.size()));
        };
        if(!cancel&&legacy.isEmpty()){apply.run();return;}
        String scope=selection.isEmpty()?t("本局被接管的外卖员","Interrupted couriers in this game"):t("选中的外卖员","Selected couriers");
        String message=list.isEmpty()?"":scope+" ×"+list.size();
        if(cancel)message+=t("\n将取消这些单位的移动、攻击指令及后续指令队列。原货先返库。",
            "\nCancels their move, attack and queued orders. Existing cargo returns to a core first.");
        if(!legacy.isEmpty()){
            int flags=(int)legacy.stream().filter(v->v.flag()!=0).count();
            message+=(selection.isEmpty()?t("\n全图空闲候选：","\nIdle candidates across the map: "):t("\n选中范围内的空闲候选：","\nSelected idle candidates: "))+legacy.size()
                +t("，其中旧处理器坐标标记：",", including old processor coordinate flags: ")+flags
                +t("。无法确认原任务。允许这些飞机接单，并将所带硅或相织布送给客户或交回核心？保留原标记。",
                    ". Previous jobs are unknown. Allow dispatch and deliver existing silicon or phase fabric to customers or a core? Flags stay intact.");
        }
        ui.showConfirm(t("恢复配送？","Resume deliveries?"),message.trim(),apply);
    }
}
