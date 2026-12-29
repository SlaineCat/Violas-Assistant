package viola;

import arc.Core;
import mindustry.ai.UnitCommand;
import mindustry.ai.types.CommandAI;
import mindustry.content.UnitTypes;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.type.UnitType;
import static mindustry.Vars.*;

/** Borrow idle movement only. Never assign a controller, flag, command, stance or target. */
final class CourierFleet {
    static boolean support(UnitType t){return t==UnitTypes.poly||t==UnitTypes.mega;}
    static int limit(UnitType t,int total,boolean building){
        if(t==UnitTypes.flare)return Core.settings.getBool("va-courier-flare",true)?total:0;
        if(t==UnitTypes.zenith)return Core.settings.getBool("va-courier-zenith",false)?total:0;
        if(!support(t)||building)return 0;
        int cap=Core.settings.getInt(t==UnitTypes.poly?"va-courier-poly":"va-courier-mega",CourierSettings.defaultCap);
        return Math.max(0,Math.min(cap,Math.min(CourierSettings.maxCap,total-Math.max(0,Core.settings.getInt("va-courier-reserve",6)))));
    }
    static boolean building(){
        var u=player.unit();var in=control==null?null:control.input;
        if(u!=null&&u.activelyBuilding()||in!=null&&(in.block!=null||!in.linePlans.isEmpty()||!in.selectPlans.isEmpty()||in.isBreaking()))return true;
        if(!net.active())return false;
        for(var p:mindustry.gen.Groups.player){
            if(p.team()!=player.team())continue;
            var builder=p.unit();
            if(builder!=null&&!builder.plans().isEmpty()||p.previewPlansCurrent!=null&&p.previewPlansCurrent.any())return true;
        }
        return false;
    }
    static boolean piloted(Unit u){
        if(u==player.unit()||u.controller() instanceof Player)return true;
        // During a unit switch the player's reference and the controller can change separately.
        if(net.active())for(var p:mindustry.gen.Groups.player)if(p.unit()==u)return true;
        return false;
    }
    static boolean movable(Unit u,Team team){
        return (u.flag==0||CourierCargo.permitted(u))&&movement(u,team);
    }
    static boolean movement(Unit u,Team team){
        if(u.team!=team||!u.isValid()||!u.type.logicControllable||u.spawnedByCore||!u.isFlying()
            ||u.mineTile!=null||!u.plans().isEmpty()||u instanceof Payloadc p&&p.hasPayload()||!u.shouldUpdateController())return false;
        return u.controller() instanceof CommandAI ai&&ai.getClass()==CommandAI.class&&!piloted(u)
            &&ai.currentCommand()==UnitCommand.moveCommand&&ai.targetBuild==null&&ai.stances.isEmpty();
    }
    static boolean idle(Unit u,Team team){
        return (u.flag==0||CourierCargo.permitted(u))&&freeMovement(u,team);
    }
    static boolean freeMovement(Unit u,Team team){
        if(!movement(u,team)||u.isShooting||u.hasTarget)return false;
        var ai=u.command();
        return !ai.hasCommand()&&ai.commandQueue.isEmpty()&&ai.attackTarget==null&&!ai.isAttacking();
    }
    static float cost(Unit u,Building core,int volume){
        // Builders are a last resort. Large payloads matter only if there is work to consolidate.
        float trips=(float)Math.ceil((float)volume/u.itemCapacity());
        return (support(u.type)?1000000:0)+u.dst(core)/Math.max(.1f,u.speed())+trips*90;
    }
}
