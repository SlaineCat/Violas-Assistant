package viola;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.*;
import arc.math.Mat;
import arc.math.geom.Rect;
import arc.scene.Element;
import arc.scene.event.Touchable;
import arc.scene.ui.layout.Scl;
import arc.util.Log;
import mindustry.ui.Fonts;
import static mindustry.Vars.*;

/** A second draw of the selected table, never an interactive map panel or a second sample. */
final class SelectionHud extends Element {
    private final Overlay overlay;
    private final Mat prior=new Mat(),matrix=new Mat();
    private final Rect screen=new Rect();
    private final Color colorBefore=new Color(),mixBefore=new Color();
    private boolean failed;

    SelectionHud(Overlay overlay){
        this.overlay=overlay;touchable=Touchable.disabled;setFillParent(true);
    }
    // Both supported HUDs reserve a 36-unit pause strip. Always leave it free to avoid a jump on pause.
    static float place(Rect source,float width,float height,float uiScale,float marginTop,Rect out){
        float top=height-marginTop-44*uiScale;
        if(source.width<=0||source.height<=0||top<=0||width<=0)return 0;
        float scale=Math.min(4f*uiScale,Math.min(width*.62f/source.width,top*.34f/source.height));
        float w=source.width*scale,h=source.height*scale;
        out.set((width-w)*.5f,top-h,w,h);
        return scale;
    }
    static void transform(Mat matrix,Rect source,Rect dest,float scale){
        matrix.translate(dest.x,dest.y).scale(scale,scale).translate(-source.x,-source.y);
    }
    @Override public void draw(){
        var layout=overlay.focus;
        if(layout==null||failed||!state.isGame()||!ui.hudfrag.shown()||parentAlpha<=0)return;
        try{
            render(layout,Fonts.outline,Core.scene.getWidth(),Core.scene.getHeight(),Scl.scl(),Core.scene.marginTop);
        }catch(RuntimeException|LinkageError ex){
            failed=true;Log.err("Viola: selected panel HUD disabled",ex);
        }
    }
    void render(PanelLayout layout,Font font,float width,float height,float scale,float inset){
        float factor=place(layout.box,width,height,scale,inset,screen);
        if(factor<=0)return;
        float sx=font.getScaleX(),sy=font.getScaleY(),stroke=Lines.getStroke();
        boolean integer=font.usesIntegerPositions();
        prior.set(Draw.trans());colorBefore.set(Draw.getColor());mixBefore.set(Draw.getMixColor());
        try{
            transform(matrix.set(prior),layout.box,screen,factor);
            Draw.trans(matrix);Draw.mixcol();
            font.setUseIntegerPositions(false);font.getData().setScale(layout.fontScale());
            // A dark backing keeps the selected numbers distinct even over a bright factory.
            Draw.color(Overlay.panel,.70f);Fill.rect(layout.box);
            layout.draw(font);
        }finally{
            font.getData().setScale(sx,sy);font.setUseIntegerPositions(integer);
            Lines.stroke(stroke);Draw.color(colorBefore);Draw.mixcol(mixBefore,mixBefore.a);Draw.trans(prior);
        }
    }
}
