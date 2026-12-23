package viola;

import arc.Core;
import arc.graphics.g2d.Draw;
import mindustry.core.Renderer;
import mindustry.core.World;
import mindustry.graphics.Layer;
import mindustry.world.Block;
import mindustry.world.blocks.production.*;
import static mindustry.Vars.*;

/** Desktop 160.8 invokes drawPlace in the sorted Layer.plans callback.
 * Block.drawPlaceText checks renderer.pixelate before touching the font.
 * Scope this guard to the callback, never the renderer update or world pass. */
final class PlacementHints {
    private Renderer guarded;
    private boolean original;
    void restore(){
        if(guarded!=null){guarded.pixelate=original;guarded=null;}
    }
    private void begin(){
        if(guarded!=null||renderer==null)return;
        guarded=renderer;original=guarded.pixelate;guarded.pixelate=true;
    }
    static boolean harvest(Block b){return b instanceof Drill||b instanceof Pump||b instanceof BeamDrill||b instanceof WallCrafter;}
    void schedule(){
        var in=control.input;Block b=in.block;
        if(mobile||!harvest(b)||in.isBreaking()||Core.settings.getBool("va-native",false))return;
        int x=World.toTile(Core.input.mouseWorldX()-b.offset),y=World.toTile(Core.input.mouseWorldY()-b.offset);
        var tile=world.tile(x,y);
        if(tile==null)return;
        // Keep tier warnings on ores this drill cannot mine, including beam drills.
        if(b instanceof Drill||b instanceof BeamDrill){
            try{if(!b.canPlaceOn(tile,player.team(),in.rotation))return;}
            catch(RuntimeException ignored){return;}
        }
        float z=Draw.z();
        try{Draw.drawRange(Layer.plans,this::begin,this::restore);}
        finally{Draw.z(z);}
    }
}
