package viola;

import arc.Core;
import arc.files.Fi;
import arc.graphics.*;
import arc.graphics.g2d.TextureRegion;
import arc.scene.ui.layout.*;
import arc.util.*;
import java.io.IOException;
import java.time.*;
import java.util.*;
import mindustry.gen.Icon;
import mindustry.io.MapIO;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.BaseDialog;
import static mindustry.Vars.*;
import static viola.SnapshotIndex.*;

/** A short list for the current world, a read-only library, or an explicit cleanup screen. */
final class SnapshotDialog {
    private final SectorSnapshots owner;
    final Scope scope;
    private final boolean cleanup,library;
    private final BaseDialog dialog;
    private final SnapshotIndex index=new SnapshotIndex();
    private final Set<Item> selected=new LinkedHashSet<>();
    private final Table rows=new Table();
    private final Map<String,List<Item>> groups=new LinkedHashMap<>();
    private final Set<String> expanded=new HashSet<>();
    private LocalDateTime now;
    private long tick;
    private boolean ago;
    SnapshotDialog(SectorSnapshots owner,Scope scope,boolean cleanup){
        this.owner=owner;this.scope=scope;this.cleanup=cleanup;library=scope==null&&!cleanup;
        dialog=new BaseDialog(title());
    }
    String title(){
        if(scope==null)return cleanup?Lang.t("快照清理","Manage snapshots"):Lang.t("载入快照","Load snapshot");
        return (scope.sector()==null?Lang.t("存档快照 · ","Snapshots \u00b7 "):Lang.t("区块快照 · ","Sector snapshots \u00b7 "))+scope.group().replace("[","[[");
    }
    void show(){
        var t=dialog.cont;
        if(scope!=null)t.button(Lang.t("保存快照","Save snapshot"),Icon.save,()->owner.save(this)).width(290).height(48).padBottom(8).row();
        t.pane(rows).grow().minHeight(100).scrollX(false).row();
        if(!library)t.table(actions->{
            actions.defaults().height(46).pad(3);
            actions.button(Lang.t("全选","Select all"),()->{
                if(selected.size()==count())selected.clear();else for(var item:index.items)if(!item.external())selected.add(item);
            }).width(Lang.en()?144:108).disabled(b->count()==0).update(b->b.setText(selected.size()==count()&&count()>0?Lang.t("取消全选","Deselect all"):Lang.t("全选","Select all")));
            actions.button(Lang.t("多选删除","Delete"),()->remove(List.copyOf(selected),Lang.t("删除所选快照","Delete selected snapshots")))
                .width(176).disabled(b->selected.isEmpty()).update(b->b.setText(Lang.t("多选删除 (","Delete (")+selected.size()+")"));
            if(cleanup){
                actions.button(Lang.t("清理回退前快照","Clear auto saves"),()->remove(index.items.stream().filter(Item::passive).toList(),Lang.t("清理回退前自动保存的快照","Delete pre-rollback snapshots")))
                    .width(192).disabled(b->index.items.stream().noneMatch(Item::passive));
                actions.button(Lang.t("全部清理","Clear all"),()->remove(List.copyOf(index.items),Lang.t("清理全部区块和存档快照","Delete snapshots for ALL sectors and saves")))
                    .width(134).disabled(b->index.items.isEmpty());
            }
        }).padTop(8).row();
        dialog.addCloseButton();dialog.update(()->{if(System.currentTimeMillis()>=tick)clockTick();});
        refresh();dialog.show();
    }
    private void clockTick(){now=LocalDateTime.now();tick=System.currentTimeMillis()+1000;}
    private int count(){int n=0;for(var item:index.items)if(!item.external())n++;return n;}
    void hide(){dialog.hide();}
    static boolean includeExternal(boolean cleanup){return !cleanup&&Core.settings.getBool(showX,false);}
    void refresh(){
        selected.clear();groups.clear();clockTick();ago=Core.settings.getBool(relative,true);
        try{index.scan(scope,includeExternal(cleanup));}catch(Exception e){ui.showException(Lang.t("快照读取失败","Could not read snapshots"),e);return;}
        for(var item:index.items)groups.computeIfAbsent(item.group(),k->new ArrayList<>()).add(item);
        if(groups.size()==1)expanded.addAll(groups.keySet());
        rebuild();
    }
    private void rebuild(){
        rows.clear();rows.top();
        if(index.items.isEmpty())rows.add(Lang.t("暂无快照","No snapshots")).pad(24).row();
        if(index.skipped>0)rows.add(Lang.t("[orange]跳过了 ","[orange]Skipped ")+index.skipped+Lang.t(" 个无法读取的文件"," unreadable files")).row();
        for(var group:groups.entrySet()){
            String name=group.getKey();var items=group.getValue();
            if(scope==null){
                boolean open=expanded.contains(name);
                rows.button((open?"− ":"+ ")+name.replace("[","[[")+"  ("+items.size()+")",Styles.flatt,()->{
                    if(!expanded.add(name))expanded.remove(name);rebuild();
                }).height(48).growX().minWidth(460).padTop(6).row();
                if(!open)continue;
            }
            for(var item:items)rows.table(Styles.black6,r->row(r,item)).growX().padBottom(4).row();
        }
    }
    private void row(Table r,Item item){
        r.margin(7);
        if(!library){
            if(item.external())r.add("X").color(Color.gray).width(44);
            else r.check("",selected.contains(item),yes->{if(yes)selected.add(item);else selected.remove(item);})
                .checked(b->selected.contains(item)).width(44);
        }
        r.table(text->{
            text.defaults().left();
            text.add(item.detail().replace("[","[[")).growX().wrap().row();
            text.label(new arc.func.Prov<CharSequence>(){
                LocalDateTime seen;String value;
                public String get(){if(seen!=now){seen=now;value=item.when(now,ago);}return value;}
            }).fontScale(.8f).color(Color.lightGray).padTop(4);
        }).width(Math.min(468,Math.max(228,Core.graphics.getWidth()/Scl.scl()-330))).growX().pad(5);
        if(library){
            r.button(Icon.map,()->preview(item)).size(46).padRight(4);
            r.button(Lang.t("载入","Load"),()->owner.launch(item,this)).size(110,46);
        }else if(!cleanup)r.button(Lang.t("回到此刻","Restore"),()->owner.confirm(item,this)).size(132,46);
    }
    private void remove(List<Item> items,String action){
        if(items.isEmpty())return;
        ui.showConfirm(action+Lang.t("？","?"),Lang.t("共 ","Delete ")+items.size()+Lang.t(" 份，删除后无法恢复。"," snapshots? This cannot be undone."),()->{
            int failed=0;
            for(var item:items)try{SnapshotIndex.delete(item);}catch(Exception e){failed++;Log.warn("Viola: snapshot skipped: @",e);}
            refresh();ui.showInfoFade(Lang.t("已删除 ","Deleted: ")+(items.size()-failed)+Lang.t(" 份","")+(failed>0?Lang.t("，跳过 ",", skipped: ")+failed+Lang.t(" 份",""):""));
        });
    }
    private void preview(Item item){
        if(!state.isMenu())return;
        Pixmap pixels=null;
        try{
            item.verify();var map=MapIO.createMap(new Fi(item.path().toFile()),true);
            if(map.width<=0||map.height<=0||(long)map.width*map.height>16_777_216L)throw new IOException(Lang.t("地图尺寸过大","Map too large"));
            pixels=MapIO.generatePreview(map);
            var popup=new BaseDialog(item.group().replace("[","[["));var texture=new Texture(pixels);
            popup.cont.image(new TextureRegion(texture)).scaling(Scaling.fit).grow().row();
            popup.cont.add(item.detail().replace("[","[[")).pad(8);popup.addCloseButton();
            popup.hidden(()->{popup.cont.clear();texture.dispose();});popup.show();
        }catch(Exception e){ui.showException(Lang.t("无法预览小地图","Map preview unavailable"),e);}
        finally{if(pixels!=null)pixels.dispose();}
    }
}
