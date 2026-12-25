package viola;

import arc.Core;
import arc.func.Boolf;
import arc.scene.Element;
import arc.scene.ui.TextButton;
import arc.scene.ui.layout.Cell;
import arc.scene.ui.layout.Scl;
import arc.scene.ui.layout.Table;

import static mindustry.Vars.*;

final class QuickEntry{
    static String hint(){
        return Lang.t("快速 Save/Load，在重大决策前可以回档。","Quick Save/Load: save before a major decision so you can roll back.");
    }
    static void install(Runnable quick,Runnable library){
        // PausedDialog's own shown listener clears and rebuilds cont first.
        ui.paused.shown(()->{
            if(!canShow())return;
            String host=Core.bundle.get("hostserver"),invite=Core.bundle.get("invitefriends");
            var pair=splitHost(ui.paused.cont,e->e instanceof TextButton b&&
                (host.contentEquals(b.getText())||invite.contentEquals(b.getText())));
            if(pair!=null){
                pair.button(Lang.t("Viola · 快速 SL","Viola \u00b7 Quick Save/Load"),quick).visible(QuickEntry::canShow).tooltip(hint());
            }
        });
        // The main menu owns ui.load; the pause menu has a separate LoadDialog.
        ui.load.buttons.button(Lang.t("快照…","Snapshots\u2026"),library).margin(10).visible(()->state.isMenu());
    }

    private static boolean canShow(){return allowed(state.isGame(),state.isEditor(),net.active(),net.server());}
    static boolean allowed(boolean game,boolean editor,boolean online,boolean server){
        return game&&!editor&&(!online||server);
    }

    // Keep the original colspan and width. X may add a save/load row and a join button beside quit.
    static Table splitHost(Table menu,Boolf<Element> isHost){
        for(Cell<?> slot:menu.getCells()){
            Element host=slot.get();
            if(!isHost.get(host))continue;
            float height=slot.minHeight()/Scl.scl();
            var pair=new Table();
            slot.setElement(pair).height(height*2+10);
            pair.defaults().growX().height(height);
            pair.add(host).padBottom(10).row();
            return pair;
        }
        return null;
    }
}
