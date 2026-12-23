package viola;

import arc.Events;
import arc.scene.style.Drawable;
import arc.struct.Seq;
import mindustry.game.EventType.ResizeEvent;
import mindustry.gen.Icon;
import mindustry.ui.fragments.MenuFragment.MenuButton;
import static mindustry.Vars.*;

final class ViolaMenu {
    private static ViolaMenu installed;
    private final Entry challenge,snapshots;

    static void install(Runnable challenge,Runnable snapshots){
        if(mobile||headless)return;
        if(installed==null)Events.on(ResizeEvent.class,e->refresh());
        installed=new ViolaMenu(()->play(challenge),()->play(snapshots));
        refresh();
    }
    private static void play(Runnable open){
        // Match MenuFragment.checkPlay without opening the vanilla dialog first.
        if(mods.hasContentErrors())ui.showInfo("@mod.noerrorplay");
        else open.run();
    }
    private static void refresh(){
        if(ui!=null&&ui.menufrag!=null)installed.attach(ui.menufrag.desktopButtons);
    }
    ViolaMenu(Runnable challenge,Runnable snapshots){
        this.challenge=new Entry("@customgame",cyan(Lang.t("区块挑战","Sector Challenge")),Icon.map,challenge);
        this.snapshots=new Entry("@loadgame",cyan(Lang.t("载入快照","Load Snapshot")),Icon.folder,snapshots);
    }
    private static String cyan(String label){return "[#58e8ff]"+label+"[]";}
    void attach(Seq<MenuButton> desktop){
        if(desktop==null)return;
        // Desktop rebuilds normally reuse the model; the submenu is read on click.
        for(var root:desktop){
            if(root==null||!"@play".equals(root.text)||root.submenu==null)continue;
            challenge.place(root.submenu);
            snapshots.place(root.submenu);
            return;
        }
    }
    private static final class Entry extends MenuButton {
        final String anchor;
        Entry(String anchor,String label,Drawable icon,Runnable open){
            super(label,icon,open);
            this.anchor=anchor;
        }
        void place(Seq<MenuButton> buttons){
            // Only move our own entries, never another mod's identically named button.
            int index=buttons.indexOf(b->b!=null&&anchor.equals(b.text));
            if(index>=0&&index+1<buttons.size&&buttons.get(index+1)==this)return;
            var target=index<0?null:buttons.get(index);
            buttons.removeAll(b->b instanceof Entry entry&&anchor.equals(entry.anchor));
            if(target!=null)buttons.insert(buttons.indexOf(target,true)+1,this);
        }
    }
}
