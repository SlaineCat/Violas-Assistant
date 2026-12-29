package viola;

import mindustry.graphics.Layer;
import static mindustry.Vars.state;

/** The native fog pass runs at 155, after overlayUI (120). Keep information above it,
 * without revealing the underlying world or touching the map's fog rules. */
final class InfoLayer {
    static float base(){return state!=null&&state.rules!=null&&state.rules.fog?Layer.fogOfWar:Layer.overlayUI;}
    static float field(){return base()==Layer.fogOfWar?Layer.fogOfWar+.04f:Layer.overlayUI-.2f;}
}
