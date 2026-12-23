package viola;

import arc.Core;
import arc.Events;
import mindustry.game.EventType.*;
import mindustry.input.Binding;
import mindustry.input.DesktopInput;
import static mindustry.Vars.*;

/** DesktopInput bypasses paused pan for ANY dialog, chat or field, then follows the player.
 * Hold the offset before Control.update; let the engine move the camera itself. */
final class CameraFix {
    private DesktopInput borrowed;
    void install(){
        Events.run(Trigger.update,()->{
            if(!state.isGame()||state.gameOver||player==null||player.dead()||!(control.input instanceof DesktopInput in)
                ||in.spectating!=null||in.locked()){release();return;}
            boolean moving=!Core.scene.hasDialog()&&!Core.scene.hasField()&&!ui.chatfrag.shown()
                && (Core.input.axis(Binding.moveX)!=0 || Core.input.axis(Binding.moveY)!=0 || Core.input.keyDown(Binding.mouseMove));
            update(in,state.isPaused(),moving,Core.camera.position.dst2(player));
        });
        Events.on(ResetEvent.class,e->release());
        Events.on(WorldLoadBeginEvent.class,e->release());
    }
    void update(DesktopInput in,boolean paused,boolean moving,float distance2){
        if(borrowed!=in)release();
        if(in==null)return;
        if(!in.panning || Core.settings.getBool("detach-camera",false))borrowed=null;
        if(Core.settings.getBool("detach-camera",false))return;
        if(!Core.settings.getBool("va-camera-fix",true)||(!paused&&moving)){release();return;}
        if(paused && !in.panning && distance2>.01f){borrowed=in;in.panning=true;}
    }
    private void release(){if(borrowed!=null)borrowed.panning=false;borrowed=null;}
}
