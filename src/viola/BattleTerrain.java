package viola;

import mindustry.gen.*;
import mindustry.world.Tile;
import mindustry.world.blocks.defense.AutoDoor;
import mindustry.world.blocks.defense.AutoDoor.AutoDoorBuild;
import static mindustry.Vars.world;

/** Planning only. Movement still collides until the team's proximity scan opens the door. */
final class BattleTerrain {
    static boolean pass(Unit u,Tile t){
        if(t==null)return false;
        if(u.canPass(t.x,t.y))return true;
        if(!(t.build instanceof AutoDoorBuild door)||door.open||door.team!=u.team
            ||!(t.block() instanceof AutoDoor block)||door.block!=block||world.tile(t.x,t.y)!=t
            ||!door.isValid()||!block.update||(!door.enabled&&block.noUpdateDisabled))return false;

        // AutoDoor.groundCheck and Building.timer. Crawlers use legSolid, independent of checkSolid.
        if(!u.isGrounded()||u.type.allowLegStep||u instanceof Crawlc||!Float.isFinite(block.checkInterval))return false;
        // Tile.solid / EntityCollisions.waterSolid with only the door's checkSolid removed.
        return !block.solid&&!t.floor().solid&&(!(u instanceof WaterMovec)||t.floor().isLiquid);
    }
}
