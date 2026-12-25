package viola;

import arc.Core;
import mindustry.core.World;
import mindustry.gen.Building;
import mindustry.world.blocks.distribution.ItemBridge;
import mindustry.world.blocks.distribution.MassDriver;
import mindustry.world.blocks.payloads.PayloadMassDriver;
import static mindustry.Vars.*;

/** Read-only; called both from the draw pass and during Scene.hit, never query Scene here. */
final class LinkFade {
    private static final int reach=3;
    static final String threshold="va-fade-link-pixels";
    static final int defaultPixels=32,minPixels=8,maxPixels=96;

    static boolean at(float x,float y,boolean click){
        if(state==null || !state.isGame() || player==null || world==null || control==null || control.input==null)return false;
        var in=control.input;
        if(in.commandMode || in.isBreaking() || in.isPlacing() || in.isUsingSchematic()
            || !in.selectPlans.isEmpty() || !in.linePlans.isEmpty())return false;
        var selected=in.config.isShown()?in.config.getSelected():null;
        float pixels=Core.camera.width>0?Core.graphics.getWidth()*tilesize/Core.camera.width:0;
        return active(selected,pixels,x,y,click);
    }

    static boolean active(Building selected,float pixels,float x,float y,boolean click){
        // Even without the visual effect, never steal the source click or a configured destination.
        int tx=World.toTile(x),ty=World.toTile(y);
        if(click && linkable(world.build(tx,ty)))return true;
        boolean enabled=Core.settings.getBool("va-fade-enabled",true) && Core.settings.getInt("va-fade-radius",8)>0;
        if(selected!=null)return (click || enabled) && linkable(selected);
        int limit=arc.math.Mathf.clamp(Core.settings.getInt(threshold,defaultPixels),minPixels,maxPixels);
        if(!enabled || pixels<limit || (click && !Core.settings.getBool("va-fade-panels",true)))return false;
        // Walk occupied tiles, not building origins: large launchers also count at their outer edges.
        for(int i=tx-reach;i<=tx+reach;i++)for(int j=ty-reach;j<=ty+reach;j++){
            float dx=i*tilesize-x,dy=j*tilesize-y;
            if(dx*dx+dy*dy<=reach*reach*tilesize*tilesize && linkable(world.build(i,j)))return true;
        }
        return false;
    }

    private static boolean linkable(Building b){
        // LiquidBridge and BufferedItemBridge inherit ItemBridge; the automatic DirectionBridge family does not.
        return b!=null && b.team==player.team() && (b.block instanceof ItemBridge || b.block instanceof MassDriver
            || b.block instanceof PayloadMassDriver) && b.block.configurable && b.tile!=null && b.isValid()
            && b.interactable(player.team()) && b.shouldShowConfigure(player);
    }
}
