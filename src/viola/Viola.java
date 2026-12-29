package viola;

import arc.Core;
import arc.Events;
import arc.input.KeyBind;
import arc.input.KeyCode;
import arc.util.Log;
import java.util.*;
import mindustry.core.World;
import mindustry.game.EventType.*;
import mindustry.game.Team;
import mindustry.mod.Mod;
import mindustry.ui.dialogs.SettingsMenuDialog.SettingsTable;
import static mindustry.Vars.*;
import static viola.Flow.*;

public final class Viola extends Mod {
    private final FieldState field=new FieldState();
    private final Groups groups=new Groups();
    private final Projection projection=new Projection(groups);
    private final Coverage coverage=new Coverage();
    private final Threats threats=new Threats();
    private final History history=new History();
    private final Capture capture=new Capture();
    private final PlacementFade fade=new PlacementFade();
    private final PanelMemory panels=new PanelMemory(groups);
    private final Overlay overlay=new Overlay(fade,panels);
    private List<Cluster> clusters=List.of();
    private Integer anchor;
    private Team team;
    private long next,signature;
    private final PlacementHints hints=new PlacementHints();
    private boolean failed;
    private KeyBind select,join,remove,auto,visibility,master,fogKey;
    static KeyBind sectorKey;

    public Viola(){
        if(headless)return;
        projection.register(new Factories());
        projection.register(new Rates());
        mindustry.io.SaveVersion.addCustomChunk("violas-assistant-history-v1",history);
        mindustry.io.SaveVersion.addCustomChunk("violas-assistant-panels-v1",panels);
        Events.on(WorldLoadBeginEvent.class,e->{history.discard();panels.discard();});
        Events.run(Trigger.afterGameUpdate,this::measure);
        Events.run(Trigger.update,capture::update);
        Events.on(DisposeEvent.class,e->field.dispose());
        Events.on(ClientLoadEvent.class,e->setup());
        Events.on(WorldLoadEvent.class,e->reset());
        Events.on(ResetEvent.class,e->{history.discard();panels.discard();reset();});
        Events.on(TilePreChangeEvent.class,e->panels.beforeChange(e.tile));
        Events.on(TileChangeEvent.class,e->{projection.invalidate();next=0;});
        Events.run(Trigger.postDraw,hints::restore);
        Events.run(Trigger.preDraw,hints::restore);
        Events.run(Trigger.update,()->guard(false));
        Events.run(Trigger.drawOver,()->guard(true));
    }
    /** Register on the main thread. Most recently registered provider wins. */
    public void register(Provider provider){projection.register(Objects.requireNonNull(provider));next=0;}
    /** Borrowed snapshot; callers must treat clusters and members as read-only. */
    public List<Cluster> snapshot(){return Collections.unmodifiableList(clusters);}
    private final MixerFix mixerFix=new MixerFix();
    private void setup(){
        Lang.install();
        var courier=new Courier();courier.install(coverage);
        mixerFix.load();
        PhysicsFix.install();
        ErekirHealth.install();
        new CameraFix().install();
        select=KeyBind.add("va-select",KeyCode.f2,"viola");
        join=KeyBind.add("va-join",KeyCode.f3,"viola");
        remove=KeyBind.add("va-remove",KeyCode.f4,"viola");
        auto=KeyBind.add("va-auto",KeyCode.f7,"viola");
        visibility=KeyBind.add("va-visibility",KeyCode.f9,"viola");
        master=KeyBind.add("va-master",KeyCode.f10,"viola");
        sectorKey=KeyBind.add("va-sector-labels",KeyCode.unset,"viola");
        fogKey=KeyBind.add("va-fog",KeyCode.unset,"viola");
        FogSwitch.install();
        capture.setup();field.setup();
        var dragLayer=new PanelDrag(overlay,()->!failed&&!coverage.active()
            &&Core.settings.getBool("va-enabled",true)&&Core.settings.getInt("va-opacity",90)>0);
        ui.hudGroup.addChild(dragLayer);dragLayer.toBack();
        ui.hudGroup.addChild(new SelectionHud(overlay));
        coverage.install(KeyBind.add("va-coverage",KeyCode.apostrophe,"viola"),join);
        threats.install();
        new Battle().install();
        fade.install();
        CoverageRings.install(coverage::projectorShown,coverage::healing);
        var snapshots=new SectorSnapshots();snapshots.install();
        new PlanetTools().install();
        LaunchPlan.install();
        ChallengeDialog.install();
        ViolaMenu.install(ChallengeBrowser::open,snapshots::library);
        boolean gear=XGear.install();
        ui.settings.addCategory("Viola's Assistant",t->{
            t.checkPref(Brief.key,true,v->Core.app.post(()->refreshSettings(t)));
            t.checkPref("va-capture",true,capture::enabled);
            t.sliderPref("va-seconds",10,1,60,1,i->i+" s");
            t.checkPref("va-history",true);
            t.checkPref("va-enabled",true); t.checkPref("va-actual",true);
            t.sliderPref("va-gap",3,0,20,1,Integer::toString);
            t.checkPref("va-paste-group",false);
            t.checkPref("va-native",false);
            t.checkPref("va-sector-labels",false);
            t.checkPref("va-auto-coverage",true);
            heading(t,"va-battle-title");
            t.checkPref(Threats.key,true);
            BattleSettings.add(t);
            heading(t,"va-courier-title");
            CourierSettings.add(t,courier);
            Multiplayer.add(t);
            heading(t,"va-visual");
            PreviewPulse.add(t);
            t.checkPref("va-round",true);
            t.sliderPref("va-fill",5,0,60,1,i->i+"%");
            t.sliderPref("va-opacity",90,10,100,5,i->i+"%");
            t.sliderPref("va-font",100,60,180,5,i->i+"%");
            t.sliderPref("va-panel-grid",0,0,1,1,i->i==1?Lang.t("按格子对齐","Tile grid"):Lang.t("只吸附其他框","Other panels"));
            t.sliderPref("va-panel-snap",35,0,120,1,i->i==0?Lang.t("关闭","Off"):i*.5f+" px");
            t.sliderPref("va-panel-radius",8,1,32,1,i->i+Lang.t(" 格"," tiles"));
            t.checkPref("va-panel-tiles",true);
            t.sliderPref("va-align-name",0,0,2,1,Viola::alignment);
            t.sliderPref("va-align-value",2,0,2,1,Viola::alignment);
            t.checkPref("va-join-unit",false);
            t.sliderPref("va-align-unit",0,0,2,1,Viola::alignment);
            heading(t,"va-sl");
            t.checkPref(SnapshotIndex.relative,true);
            t.checkPref(SnapshotIndex.showX,false);
            t.pref(new SettingsTable.Setting("va-sl-clean"){
                @Override public void add(SettingsTable table){
                    table.button(title,snapshots::cleanup).growX().height(48).row();
                }
            });
            heading(t,"va-fade");
            t.checkPref("va-fade-enabled",true);
            t.sliderPref("va-fade-radius",8,1,40,1,i->i+Lang.t(" 格"," tiles"));
            t.sliderPref(LinkFade.threshold,LinkFade.defaultPixels,LinkFade.minPixels,LinkFade.maxPixels,1,i->i+" px");
            t.checkPref("va-fade-panels",true);
            t.checkPref("va-fade-edges",false);
            for(String key:fadeKeys)t.sliderPref(key,fadeDefault(key),0,100,5,
                i->i==0?Lang.t("隐藏","Hidden"):i==100?Lang.t("正常","Normal"):i+"%");
            heading(t,"va-vanilla-fixes");
            t.checkPref(MixerFix.key,true,mixerFix::apply);
            t.checkPref(PhysicsFix.key,true);
            t.checkPref(ErekirHealth.key,true);
            t.checkPref("va-camera-fix",true);
            if(gear){heading(t,"va-x");t.checkPref(XGear.key,false);}
            refreshSettings(t);
        });
    }
    static String alignment(int i){return i==0?Lang.t("左对齐","Left"):i==1?Lang.t("居中","Center"):Lang.t("右对齐","Right");}
    private static final List<String> fadeKeys=List.of("va-fade-fire","va-fade-units","va-fade-link-units","va-fade-effects","va-fade-bullets");
    private static int fadeDefault(String key){return key.equals("va-fade-fire")||key.equals("va-fade-link-units")?0:100;}
    private static void heading(SettingsTable t,String key){
        t.pref(new SettingsTable.Setting(key){
            @Override public void add(SettingsTable table){
                table.add(title).color(mindustry.graphics.Pal.accent).left().padTop(18f).padBottom(6f).row();
            }
        });
    }
    static void defaults(){
        Core.settings.put(Brief.key,true);PreviewPulse.defaults();
        Core.settings.put(SnapshotIndex.relative,true);
        Core.settings.put(SnapshotIndex.showX,false);
        Core.settings.put("va-paste-group",false);
        Core.settings.put("va-fade-enabled",true);
        Core.settings.put("va-fade-radius",8);
        Core.settings.put(LinkFade.threshold,LinkFade.defaultPixels);
        Core.settings.put("va-fade-panels",true);
        Core.settings.put("va-fade-edges",false);
        for(String key:fadeKeys)Core.settings.put(key,fadeDefault(key));
        Core.settings.put(MixerFix.key,true);
        Core.settings.put(PhysicsFix.key,true);
        Core.settings.put(ErekirHealth.key,true);
        Core.settings.put("va-camera-fix",true);
        Core.settings.put(XGear.key,false);
        Core.settings.put("va-sector-labels",false);
        Core.settings.put("va-auto-coverage",true);CourierSettings.defaults();BattleSettings.defaults();Multiplayer.defaults();
        Core.settings.put(Threats.key,true);
        Core.settings.put(TurretPanel.fillKey,true);Core.settings.put(TurretPanel.alphaKey,TurretPanel.initial);
        Core.settings.put("va-panel-grid",0);Core.settings.put("va-panel-snap",35);
        Core.settings.put("va-panel-radius",8);Core.settings.put("va-panel-tiles",true);
        Core.settings.put("va-align-name",0);Core.settings.put("va-align-value",2);
        Core.settings.put("va-join-unit",false);Core.settings.put("va-align-unit",0);
        Core.settings.put("va-seconds",10);Core.settings.put("va-history",true);Core.settings.put("va-capture",true);
        Core.settings.put("va-enabled",true);Core.settings.put("va-actual",true);
        Core.settings.put("va-round",true);Core.settings.put("va-native",false);
        Core.settings.put("va-gap",3);Core.settings.put("va-fill",5);
        Core.settings.put("va-font",100);Core.settings.put("va-opacity",90);
    }
    private void resetButton(SettingsTable t){
        arc.scene.ui.layout.Cell<?> cell=t.getCells().peek();
        if(!(cell.get() instanceof arc.scene.ui.TextButton))return;
        var button=new arc.scene.ui.TextButton(Core.bundle.get("settings.reset",Lang.t("恢复默认设置","Reset to defaults")));
        cell.setElement(button);
        button.clicked(()->Core.app.post(()->{
            defaults();mixerFix.load();capture.enabled(true);next=0;
            refreshSettings(t);
        }));
    }
    private void refreshSettings(SettingsTable t){
        var rows=t.getSettings();
        for(var setting:rows)Brief.apply(setting);
        // X skips rebuilds when the setting count has not changed.
        var last=rows.pop();
        try{t.rebuild();}finally{rows.add(last);}
        t.rebuild();resetButton(t);
    }
    private void measure(){
        if(failed||master==null||player==null||team!=player.team()||!state.isGame()||!history.due(arc.util.Time.delta))return;
        try{
            // Ignore hypothetical removals, projections and cursor position in the physical sample.
            var live=projection.sampleWorld(System.nanoTime()/1000000);
            int n=History.window();history.restore(live,team.id,n);history.record(live,team.id,n);
            next=0;
        }catch(RuntimeException|LinkageError e){
            failed=true;Log.err("Viola: sampling suspended until next map",e);
        }
    }
    private void reset(){
        history.clear();field.reset();overlay.reset();
        anchor=null;team=null;clusters=List.of();panels.reset();projection.reset();failed=false;next=0;
    }
    private Cluster selected(){
        if(anchor!=null)for(Cluster c:clusters)for(Site s:c.sites)if(s.key()==anchor)return c;
        return null;
    }
    private void guard(boolean draw){
        if(draw)overlay.focus=null;
        if(master==null||failed||state==null||!state.isGame()||player==null||player.unit()==null)return;
        try{
            if(draw){
                if(groups.paste.after())next=0;
                if(!ui.hudfrag.shown())return;
                threats.draw(coverage);
                if(field.active){
                    try{field.draw(projection,history);}catch(RuntimeException|LinkageError err){
                        field.reset();Log.err("Viola: resource map switched off",err);
                    }
                }
                if(!coverage.active()&&Core.settings.getBool("va-enabled",true)){
                    refresh(false);
                    hints.schedule();
                    overlay.draw(clusters,selected(),threats.alerts);
                }else if(!threats.alerts.isEmpty())overlay.draw(List.of(),null,threats.alerts);
            }else update();
        }catch(RuntimeException|LinkageError e){
            failed=true;Log.err("Viola's Assistant: overlay suspended until next map",e);
            if(draw){arc.graphics.g2d.Draw.reset();arc.graphics.g2d.Lines.stroke(1);}
        }
    }
    private void update(){
        if(team!=player.team()){reset();team=player.team();}
        boolean shortcuts=!Core.scene.hasDialog()&&!Core.scene.hasKeyboard()&&!ui.chatfrag.shown()
            &&(ui.consolefrag==null||!ui.consolefrag.shown());
        boolean keys=shortcuts&&(!Core.scene.hasMouse()||Core.scene.getHoverElement() instanceof PanelDrag);
        if(shortcuts){
            if(!fogKey.isUnset()&&Core.input.keyTap(fogKey))FogSwitch.input();
            threats.input();
            boolean wasField=field.active;
            field.input();
            if(!wasField && field.active)coverage.close();
            else{
                coverage.input();
                if(coverage.active() && field.active)field.toggle();
            }
        }
        boolean enabled=Core.settings.getBool("va-enabled",true);
        if(shortcuts&&!master.isUnset()&&Core.input.keyTap(master)){
            enabled=!enabled;Core.settings.put("va-enabled",enabled);notice(enabled?"on":"off");next=0;
        }
        boolean cycle=shortcuts&&!join.isUnset()&&Core.input.keyTap(join);
        if(groups.paste.before(cycle)){
            notice(groups.paste.unified()?"paste-unified":"paste-auto");next=0;return;
        }
        if(coverage.active()){
            if(cycle){
                if(keys&&enabled&&anchor!=null&&control.input.block==null)refresh(true);
                else coverage.toggleSupply();
            }
            return;
        }
        if(!enabled)return;
        boolean action=keys&&(Core.input.keyTap(select)||Core.input.keyTap(join)||Core.input.keyTap(remove)||Core.input.keyTap(auto)||Core.input.keyTap(visibility));
        if(action)refresh(true);
    }
    // Inspect the current input after DesktopInput.update, immediately before rendering.
    private void refresh(boolean action){
        long now=System.nanoTime()/1000000;
        int gap=Core.settings.getInt("va-gap",3);
        int n=History.window();
        long stamp=(projection.stamp()*31+gap)*401+n;
        if(!action&&stamp==signature&&now<next)return;
        signature=stamp;next=now+1000;
        List<Site> sites=projection.collect(now);
        if(history.waiting()&&!sites.isEmpty())history.restore(sites,player.team().id,n);
        history.apply(sites,n);
        panels.apply(sites,player.team().id);
        clusters=groups.group(sites,gap);
        if(anchor!=null&&selected()==null)anchor=null;
        if(action){
            int x=World.toTile(Core.input.mouseWorldX()),y=World.toTile(Core.input.mouseWorldY());
            for(Cluster c:clusters)for(Site s:c.sites){
                if(x<s.left()||x>=s.left()+s.block.size||y<s.bottom()||y>=s.bottom()+s.block.size)continue;
                if(coverage.active()&&(anchor==null||selected()==c)){coverage.toggleSupply();return;}
                if(Core.input.keyTap(select)){anchor=s.key();notice("selected");}
                else if(Core.input.keyTap(join)){
                    Cluster target=selected();
                    if(target==null)notice("first");else{groups.join(target,s);notice("joined");}
                }else if(Core.input.keyTap(remove)){groups.detach(s);notice("removed");}
                else if(Core.input.keyTap(auto)){
                    groups.restore(c);anchor=null;notice("auto");
                }else{groups.toggle(c);notice(c.hidden?"hidden":"shown");}
                clusters=groups.group(sites,gap);return;
            }
            if(coverage.active()){coverage.toggleSupply();return;}
            anchor=null;notice("cleared");
        }
    }
    private void notice(String message){
        String text=Brief.notice(message,Core.bundle.get("va."+message));
        if(!text.isEmpty())ui.showInfoFade(text,1.7f);
    }
}
