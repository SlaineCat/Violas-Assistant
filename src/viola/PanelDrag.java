package viola;

import arc.Core;
import arc.func.Boolp;
import arc.input.KeyCode;
import arc.math.geom.Vec2;
import arc.scene.Element;
import arc.scene.event.InputEvent;
import arc.scene.event.InputListener;
import mindustry.input.Binding;
import static mindustry.Vars.*;

/** A hit-only HUD layer behind the native controls. Arc owns pointer capture. */
final class PanelDrag extends Element {
    private final Overlay overlay;
    private final Boolp enabled;
    private final Vec2 point=new Vec2();

    PanelDrag(Overlay overlay,Boolp enabled){
        this.overlay=overlay;this.enabled=enabled;
        setFillParent(true);
        addListener(new InputListener(){
            @Override public boolean touchDown(InputEvent event,float x,float y,int pointer,KeyCode key){
                if(pointer!=0||key!=KeyCode.mouseLeft||!available())return false;
                worldPoint(x,y);
                var entry=overlay.hit(point.x,point.y);
                if(entry==null)return false;
                overlay.begin(entry,point.x,point.y);
                return true;
            }
            @Override public void touchDragged(InputEvent event,float x,float y,int pointer){
                if(pointer!=0||!overlay.dragging())return;
                if(!available()){overlay.finish();return;}
                worldPoint(x,y);
                overlay.move(point.x,point.y,PanelGrid.snapPixels()*Core.camera.width/Core.graphics.getWidth());
            }
            @Override public void touchUp(InputEvent event,float x,float y,int pointer,KeyCode key){
                if(pointer==0&&key==KeyCode.mouseLeft)overlay.finish();
            }
        });
        update(()->{
            if(overlay.dragging()&&(!available()||!Core.input.keyDown(KeyCode.mouseLeft)))overlay.finish();
        });
    }
    private boolean available(){
        if(mobile||state==null||!state.isGame()||!ui.hudfrag.shown()||!enabled.get()
            ||Core.scene.hasDialog()||Core.scene.hasKeyboard()||ui.chatfrag.shown())return false;
        var in=control.input;
        return !in.commandMode&&!in.isPlacing()&&!in.isBreaking()&&!in.isUsingSchematic()
            &&in.selectPlans.isEmpty()&&in.linePlans.isEmpty()
            &&!Core.input.keyDown(Binding.schematicSelect)&&!Core.input.keyDown(Binding.rebuildSelect);
    }
    private void worldPoint(float x,float y){
        localToStageCoordinates(point.set(x,y));
        toWorld(point,Core.scene.getViewport(),Core.camera,Core.graphics.getWidth(),Core.graphics.getHeight());
    }
    static void toWorld(Vec2 point,arc.util.viewport.Viewport hud,arc.graphics.Camera camera,int width,int height){
        // Invert Scene.screenToStageCoordinates without stageToScreenCoordinates' Y flip.
        hud.project(point);
        camera.unproject(point,0,0,width,height);
    }
    @Override public Element hit(float x,float y,boolean touchable){
        if(!available())return null;
        if(overlay.dragging())return this;
        worldPoint(x,y);
        return overlay.hit(point.x,point.y)==null?null:this;
    }
}
