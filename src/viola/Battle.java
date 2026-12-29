package viola;

import arc.Core;
import arc.Events;
import arc.input.KeyBind;
import arc.input.KeyCode;
import arc.util.Log;
import mindustry.game.EventType.*;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Player;
import mindustry.net.Administration.ActionType;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;
import static mindustry.Vars.*;
import static viola.BattleSettings.*;
import static viola.Lang.t;

/** Keep observation, authoritative steering and on-demand forecasts independent. No save state. */
final class Battle {
    private final BattleStats stats=new BattleStats();
    private final BattleTargets targets=new BattleTargets();
    private final BattleFire fire=new BattleFire();
    private final BattleForecast forecast=new BattleForecast();
    final BattleOrders orders=new BattleOrders();
    private final BattleTraffic passage=new BattleTraffic();
    private final BattleWall edge=new BattleWall(passage.drive);
    private final BattleHud hud=new BattleHud(targets);
    private KeyBind estimate;
    private Team own;
    private Player local;
    private Team motionTeam;
    private int scope;
    private boolean online,lanes,avoid;
    private boolean observationFailed,movementFailed;

    void install(){
        estimate=KeyBind.add("va-battle-forecast",KeyCode.insert,"viola");
        stats.install();targets.install();ui.hudGroup.addChild(hud);
        Events.on(WorldLoadBeginEvent.class,e->reset());Events.on(ResetEvent.class,e->reset());
        installMotion();
        Events.run(Trigger.update,this::observe);
        Events.run(Trigger.drawOver,hud::markers);
    }
    void installMotion(){
        if(netServer!=null)netServer.admins.addActionFilter(action->{
            if(action.type==ActionType.commandUnits)try{
                if(ready()&&online)orders.capture(action);
            }catch(RuntimeException|LinkageError ex){suspend(ex);}
            return true;
        });
        Events.on(PlayerLeave.class,e->orders.leave(e.player));
        Events.on(UnitControlEvent.class,e->orders.release(e.unit));
        Events.on(HostEvent.class,e->clearMotion());
        Events.run(Trigger.unitCommandPosition,this::issued);
        Events.run(Trigger.unitCommandAttack,this::issued);
        Events.run(Trigger.beforeGameUpdate,this::before);
        Events.run(Trigger.afterGameUpdate,this::steer);
        Events.run(Trigger.update,()->{
            try{
                if(scope!=0&&ready()&&online&&state.isPaused())orders.prune(motionTeam);
            }catch(RuntimeException|LinkageError ex){suspend(ex);}
        });
    }
    private void reset(){
        movementFailed=false;clearMotion();resetObservation();
    }
    private void resetObservation(){
        own=null;observationFailed=false;
        stats.reset();targets.reset();forecast.reset();hud.reset();
    }
    private void clearMotion(){
        local=null;motionTeam=null;scope=0;
        orders.reset();passage.reset();edge.reset();fire.reset();
    }
    // Check at command time as well as on both sides of the native AI update.
    // Switching from offline to host-only must invalidate the offline selection too.
    private boolean ready(){
        if(movementFailed)return false;
        int mode=Multiplayer.movement();
        boolean routes=on(traffic),wallGuard=on(wall);
        if(state==null||player==null||player.team()==Team.derelict||
            !BattleOrders.allowed(state.isGame(),mode!=Multiplayer.off&&(routes||wallGuard),state.isEditor(),state.gameOver)){
            if(scope!=0)clearMotion();
            return false;
        }
        if(local!=player||motionTeam!=player.team()||scope!=mode||online!=net.active()||lanes!=routes||avoid!=wallGuard){
            clearMotion();
            local=player;motionTeam=player.team();scope=mode;online=net.active();lanes=routes;avoid=wallGuard;
        }
        return true;
    }
    private void issued(){
        try{
            if(!ready())return;
            if(online)orders.beginServer(scope);
            else if(control!=null&&control.input!=null&&control.input.commandMode)
                orders.begin(control.input.selectedUnits,motionTeam);
        }catch(RuntimeException|LinkageError ex){suspend(ex);}
    }
    private void before(){
        try{
            if(ready()&&!state.isPaused())passage.before(orders.current(motionTeam));
        }catch(RuntimeException|LinkageError ex){suspend(ex);}
    }
    private void steer(){
        try{
            if(!ready()||state.isPaused())return;
            var ordered=orders.current(motionTeam);
            if(ordered.isEmpty()){passage.reset();edge.reset();return;}
            fire.update(motionTeam,state.tick);
            if(lanes)passage.steer(ordered,fire,state.tick,avoid);else passage.clearRoutes();
            if(avoid)edge.steer(ordered,fire);else edge.reset();
        }catch(RuntimeException|LinkageError ex){suspend(ex);}
    }
    private void suspend(Throwable ex){
        clearMotion();movementFailed=true;Log.err("Viola: combat steering suspended for this map",ex);
        if(ui!=null)ui.showInfoToast(t("移动辅助出错，已恢复原版指挥。","Movement assistance stopped. Using native commands."),4);
    }
    static boolean forecastTarget(Building hover,Team team){
        return hover instanceof CoreBuild&&BattleTargets.enemy(hover,team)&&hover.inMapArea();
    }
    private void observe(){
        if(state==null||!state.isGame()||state.isEditor()||player==null||control==null||control.input==null||player.team()==Team.derelict){
            if(own!=null)resetObservation();return;
        }
        Team team=player.team();
        if(own!=null&&own!=team)resetObservation();
        own=team;
        var input=control.input;
        boolean available=ui.hudfrag.shown()&&!Core.scene.hasDialog()&&!Core.scene.hasKeyboard()&&!Core.scene.hasMouse()
            &&!ui.chatfrag.shown()&&(ui.consolefrag==null||!ui.consolefrag.shown());
        Building hover=available?world.buildWorld(Core.input.mouseWorldX(),Core.input.mouseWorldY()):null;
        boolean selected=input.commandMode&&input.selectedUnits.contains(u->BattleTargets.live(u)&&u.team==team);
        boolean core=forecastTarget(hover,team);
        if(!observationFailed)try{
            if(on(squad))stats.update(input.selectedUnits,team,state.tick,input.commandMode);else stats.reset();
            targets.update(input.selectedUnits,team,state.tick,input.commandMode,
                on(BattleSettings.hover)&&hover!=null&&hover.inMapArea()?hover:null);
            hud.sample(stats.view(),input.selectedUnits,state.tick,
                selected&&core&&on(hint)&&!estimate.isUnset()?estimate.value.key:null);
        }catch(RuntimeException|LinkageError ex){
            observationFailed=true;stats.reset();targets.reset();hud.reset();
            Log.err("Viola: combat readout suspended for this map",ex);
        }
        if(selected&&available&&!estimate.isUnset()&&Core.input.keyTap(estimate)){
            if(!core){ui.showInfoToast(t("指向敌方核心","Point at an enemy core"),2);return;}
            try{
                fire.update(team,state.tick);forecast.show(input.selectedUnits,hover,fire);
            }catch(RuntimeException|LinkageError ex){
                forecast.reset();Log.err("Viola: assault estimate unavailable",ex);
                ui.showInfoToast(t("无法预估这个目标。","Could not estimate this target."),3);
            }
        }
    }
}
