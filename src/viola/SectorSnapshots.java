package viola;

import arc.files.Fi;
import arc.util.Log;
import java.io.IOException;
import java.nio.file.*;
import mindustry.core.GameState.State;
import mindustry.game.Saves;
import mindustry.game.Saves.SaveSlot;
import mindustry.net.WorldReloader;
import mindustry.type.Sector;
import static mindustry.Vars.*;
import static viola.SnapshotIndex.*;

/** Single-world checkpoints. The host alone changes the world; clients use vanilla reload packets. */
final class SectorSnapshots {
    private boolean busy;
    private Sector restoring;
    static boolean authority(boolean online,boolean server){return !online||server;}
    private boolean available(){
        return !busy&&state.isGame()&&!state.gameOver&&!state.isEditor()&&authority(net.active(),net.server())
            &&(state.isPaused()||net.server())&&!control.saves.isSaving()&&!disableSave;
    }
    private boolean ready(Scope scope){return available()&&scope.equals(Scope.current());}
    void hook(){
        // Restore the core inventory before the native campaign SaveLoadEvent applies sector.info.
        arc.Events.on(mindustry.game.EventType.WorldLoadEvent.class,e->{
            if(restoring==null)return;
            if(state.rules.sector!=restoring||state.rules.defaultTeam.core()==null)
                throw new IllegalStateException(Lang.t("快照区块不匹配或无核心","Wrong sector or missing core"));
            restoring.info.prepare(restoring);
        });
    }
    void install(){
        hook();QuickEntry.install(()->{
            if(available())new SnapshotDialog(this,Scope.current(),false).show();
            else ui.showInfoFade(Lang.t("当前无法存读快照","Snapshots unavailable"));
        },this::library);
    }
    void library(){
        if(state.isMenu()&&!net.active()&&!busy)new SnapshotDialog(this,null,false).show();
    }
    void cleanup(){new SnapshotDialog(this,null,true).show();}
    void save(SnapshotDialog dialog){
        Scope scope=dialog.scope;
        ui.showTextInput(dialog.title(),Lang.t("快照名称","Snapshot name"),36,Lang.t("手动","Manual"),name->{
            if(!ready(scope))return;
            try{SectorFiles.save(scope,name,false);dialog.refresh();}
            catch(Exception e){ui.showException(Lang.t("保存快照失败","Could not save snapshot"),e);}
        });
    }
    // Copy before launching. Neither Saves.current nor any save operation ever targets the archive.
    static SaveSlot copy(Saves saves,Item item,String name)throws IOException{
        item.verify();var path=SectorFiles.detached(item.path(),item.sector());
        try{
            Fi target=saves.getNextSlotFile();var slot=saves.new SaveSlot(target);
            slot.meta=SectorFiles.meta(path);
            if(slot.meta.timePlayed!=item.played()||slot.meta.wave!=item.wave()||slot.meta.timestamp!=item.timestamp())
                throw new IOException(Lang.t("快照已变化，请刷新","Snapshot changed. Refresh the list."));
            Files.move(path,target.file().toPath());
            slot.setName(name);slot.setAutosave(false);saves.getSaveSlots().add(slot);
            return slot;
        }finally{SectorFiles.discard(path,item.sector());}
    }
    void launch(Item item,SnapshotDialog dialog){
        if(!state.isMenu()||net.active()||busy)return;
        ui.showTextInput(Lang.t("载入快照","Load snapshot"),Lang.t("新存档名称","New save name"),100,item.group(),value->{
            if(!state.isMenu()||net.active()||busy)return;
            try{
                String name=clean(value);if(name.isBlank())name=item.group();
                SaveSlot slot=copy(control.saves,item,name);
                dialog.hide();
                if(ui.load.isShown())ui.load.rebuild();
                ui.load.runLoadSave(slot);
            }catch(Exception e){ui.showException(Lang.t("无法创建存档副本","Could not create save copy"),e);}
        });
    }
    void confirm(Item item,SnapshotDialog dialog){
        if(!ready(dialog.scope)||!dialog.scope.accepts(item))return;
        var game=state;boolean host=net.active();
        ui.showConfirm(Lang.t("回到此刻？","Restore this snapshot?"),item.detail()+Lang.t("\n将先保存当前进度。","\nCurrent progress will be saved first.")+(host?Lang.t("所有玩家将一起回退。"," All players will roll back together."):""),()->{
            if(game==state&&net.active()==host&&ready(dialog.scope))restore(item,dialog,host);
        });
    }
    private void restore(Item item,SnapshotDialog dialog,boolean host){
        busy=true;
        var saves=control.saves;var scope=dialog.scope;var s=scope.sector();
        try{
            item.verify();SectorFiles.validate(item.path(),s);
            if(SectorFiles.meta(item.path()).timestamp!=item.timestamp())throw new IOException(Lang.t("快照已变化，请刷新","Snapshot changed. Refresh the list."));
            SaveSlot slot=saves.getCurrent();
            if(s!=null){
                var canonical=saves.getSectorFile(s);
                slot=saves.getSaveSlots().find(a->a.file.equals(canonical)&&a.meta!=null&&a.getSector()==s);
                if(slot==null)throw new IOException(Lang.t("请先正常保存一次战役","Save this campaign sector first"));
            }else if(slot!=null&&slot.isSector())throw new IOException(Lang.t("存档类型不匹配","Save type mismatch"));
            Path safety=SectorFiles.save(scope,"回退前",true);
            boolean paused=state.isPaused();
            dialog.hide();ui.paused.hide();
            var reload=host?new WorldReloader():null;
            Throwable problem=null;
            try{
                if(host)reload.begin();
                restoreWorld(saves,slot,item.path(),s);
            }catch(Exception|LinkageError error){
                problem=error;
                try{restoreWorld(saves,slot,safety,s);}
                catch(Exception|LinkageError second){
                    error.addSuppressed(second);saves.resetSave();if(host)net.closeServer();state.set(State.menu);logic.reset();
                    ui.showException(Lang.t("回退失败，操作前快照：","Restore failed. Safety copy: ")+safety,error);return;
                }
            }
            if(host){state.set(paused?State.paused:State.playing);reload.end();}
            if(problem!=null)ui.showException(Lang.t("已恢复到回退前","Restored the pre-rollback state"),problem);
            else ui.showInfoFade(Lang.t("已回到第 ","Restored wave ")+state.wave+Lang.t(" 波",""));
        }catch(Exception ex){Log.err(ex);ui.showException(Lang.t("快照操作失败","Snapshot operation failed"),ex);}
        finally{busy=false;}
    }
    void restoreWorld(Saves saves,SaveSlot slot,Path source,Sector sector)throws IOException{
        if(slot!=null){load(slot,source,sector);return;}
        // Fresh custom games stay unslotted. No preview, save file or autosave target is allocated.
        SectorFiles.validate(source,null);
        try(var stream=mindustry.io.SaveIO.getStream(new Fi(source.toFile()))){
            mindustry.io.SaveIO.load(stream,world.context);
        }
        saves.resetSave();state.set(State.paused);
    }
    void load(SaveSlot slot,Path source,Sector s)throws IOException{
        Fi original=slot.file;var prior=slot.meta;
        var input=new Fi(source.toFile());
        var redirect=new Fi(original.file()){
            @Override public java.io.BufferedInputStream read(int size){return input.read(size);}
            @Override public java.io.InputStream read(){return input.read();}
            @Override public Fi sibling(String name){throw new IllegalStateException(Lang.t("拒绝回退到其他槽位的备份","Cannot load another slot's backup"));}
        };
        restoring=s;
        try{
            slot.file=redirect;slot.load();
            if(state.rules.sector!=s||state.isEditor()||(s!=null&&state.rules.defaultTeam.core()==null))
                throw new IOException(Lang.t("快照与当前游戏不匹配","Snapshot does not match this game"));
            if(s!=null)s.save=slot;
            state.set(State.paused);
        }catch(RuntimeException|IOException|LinkageError error){slot.meta=prior;throw error;}
        finally{slot.file=original;restoring=null;}
    }
}
