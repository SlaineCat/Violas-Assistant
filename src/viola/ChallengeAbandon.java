package viola;

import arc.Core;
import arc.scene.ui.TextButton;
import arc.util.Strings;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;
import mindustry.core.GameState;
import mindustry.game.*;
import mindustry.game.Saves.SaveSlot;
import arc.scene.ui.layout.Cell;
import mindustry.type.Sector;
import static mindustry.Vars.*;
import static viola.Lang.t;

/** One confirmation is valid only for the same live world, ordinary slot and on-disk file. */
record ChallengeAbandon(GameState game,Rules rules,Sector sector,SaveSlot slot,Path path,
                        String name,long stamp,BasicFileAttributes attrs){
    static void attach(){
        if(net.active()||state.isEditor()||ChallengePlan.sector(state.rules)==null)return;
        // Vanilla and X reserve a hidden full-width campaign abandon cell above Back.
        for(Cell<?> cell:ui.paused.cont.getCells()){
            if(cell.get() instanceof TextButton b&&Core.bundle.get("abandon").contentEquals(b.getText())){
                var button=new TextButton(t("放弃","Abandon"),mindustry.ui.Styles.defaultt);
                button.clicked(ChallengeAbandon::confirm);
                button.update(()->button.setDisabled(!eligible(control.saves)));
                cell.setElement(button).width(450).colspan(2).height(55);
                return;
            }
        }
    }
    private static boolean eligible(Saves saves){
        return state.isGame()&&!net.active()&&!state.isEditor()&&!state.isCampaign()&&!state.gameOver
            &&state.playtestingMap==null&&!disableSave&&!saves.isSaving()&&saves.getCurrent()!=null
            &&ChallengePlan.sector(state.rules)!=null;
    }
    private static IOException changed(){return new IOException(t("当前挑战存档已变化，未删除。","Challenge save changed. Nothing was deleted."));}
    static ChallengeAbandon prepare(Saves saves)throws IOException{
        if(!eligible(saves))throw changed();
        var slot=saves.getCurrent();var sector=ChallengePlan.sector(state.rules);
        if(!saves.getSaveSlots().contains(slot,true)||slot.meta==null||slot.isSector()||slot.meta.isMap()||
            ChallengePlan.sector(slot.meta.rules)!=sector||!slot.file.name().matches("[0-9]+\\.msav"))throw changed();
        var root=saveDirectory.file().toPath().toAbsolutePath().normalize();
        var path=slot.file.file().toPath().toAbsolutePath().normalize();
        if(!path.getParent().equals(root)||!path.toRealPath().equals(path)||!root.toRealPath().equals(root))throw changed();
        var attrs=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
        if(!attrs.isRegularFile())throw changed();
        var disk=SectorFiles.meta(path);
        if(disk.isMap()||disk.rules.editor||disk.timestamp!=slot.meta.timestamp||ChallengePlan.sector(disk.rules)!=sector||
           !disk.rules.tags.containsKey(ChallengePlan.key+"tech")||!Objects.equals(disk.tags.get("mapname"),slot.meta.tags.get("mapname")))throw changed();
        return new ChallengeAbandon(state,state.rules,sector,slot,path,slot.getName(),disk.timestamp,attrs);
    }
    void remove(Saves saves)throws IOException{
        var now=prepare(saves);
        if(now.game!=game||now.rules!=rules||now.sector!=sector||now.slot!=slot||!now.path.equals(path)||
            !Objects.equals(now.name,name)||now.stamp!=stamp||now.attrs.size()!=attrs.size()||
            !now.attrs.lastModifiedTime().equals(attrs.lastModifiedTime())||!Objects.equals(now.attrs.fileKey(),attrs.fileKey()))throw changed();
        // SaveSlot.delete also removes the backup and does not check deletion success.
        Files.delete(path);
        saves.resetSave();saves.getSaveSlots().remove(slot,true);
    }
    private static void confirm(){
        try{
            var ticket=prepare(control.saves);
            String label=Strings.stripColors(ticket.name).replace("[","[[");
            ui.showConfirm(t("放弃挑战？","Abandon challenge?"),
                t("将删除当前存档「","Delete the current save “")+label+t("」，丢弃未保存的进度并返回主页。此操作无法撤销。","”, discard unsaved progress and return to the main menu. This cannot be undone."),()->{
                try{ticket.remove(control.saves);logic.reset();ui.paused.hide();}
                catch(IOException|RuntimeException e){ui.showException(t("无法放弃挑战","Could not abandon challenge"),e);}
            });
        }catch(IOException|RuntimeException e){ui.showException(t("无法核实当前存档","Could not verify current save"),e);}
    }
}
