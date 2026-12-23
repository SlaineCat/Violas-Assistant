package viola;

import arc.Core;
import mindustry.content.*;
import mindustry.game.Objectives.*;

final class MixerFix {
    static final String key="va-mixer-landing";
    private SectorComplete original;
    private OnSector landing;

    void load(){apply(Core.settings.getBool(key,true));}

    void apply(boolean enabled){
        var node=Blocks.blastMixer.techNodes.find(n->n.rootNode==Planets.serpulo.techTree);
        if(node==null)return;
        var goals=node.objectives;
        if(!enabled){
            // Only undo our own replacement, never another mod's landing objective.
            if(landing!=null){
                int i=goals.indexOf(landing,true);
                if(i>=0)goals.set(i,original);
                landing=null;original=null;
            }
            return;
        }
        for(int i=0;i<goals.size;i++){
            var goal=goals.get(i);
            if(goal.getClass()==SectorComplete.class && ((SectorComplete)goal).preset==SectorPresets.facility32m){
                original=(SectorComplete)goal;
                landing=new OnSector(original.preset);
                goals.set(i,landing);
                return;
            }
        }
    }
}
