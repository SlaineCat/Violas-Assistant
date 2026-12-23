package viola;

import arc.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import java.io.*;
import java.util.*;
import mindustry.content.*;
import mindustry.ctype.UnlockableContent;
import mindustry.game.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.io.SaveIO;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.BaseDialog;
import mindustry.world.Block;
import mindustry.world.blocks.storage.CoreBlock;
import static mindustry.Vars.*;

final class ChallengeDialog {
    private final ChallengePlan plan;
    private final BaseDialog dialog;
    private boolean generating;
    private String query="";
    private int category;
    private final String[] categories={Lang.t("建筑","Blocks"),Lang.t("单位","Units"),Lang.t("物品","Items"),Lang.t("液体","Liquids")};

    static void install(){
        ChallengeImports.install();ChallengeDifficulty.install();
        ChallengeBrowser.install(s->new ChallengeDialog(new ChallengePlan(s)).setup());
        Events.run(Trigger.afterGameUpdate,ChallengeGame::update);
        ui.paused.shown(()->{
            if(net.client()||state.isEditor()||ChallengePlan.sector(state.rules)==null)return;
            ChallengeAbandon.attach();
            ui.paused.cont.row();
            ui.paused.cont.button(Lang.t("本局科技","Tech"),Icon.tree,()->{
                var p=ChallengePlan.current();
                if(p!=null&&!net.client())new ChallengeDialog(p).research(true);
            }).width(220).height(48);
            ui.paused.cont.button(Lang.t("本局难度","Difficulty"),Icon.settings,ChallengeDifficulty::editCurrent).width(220).height(48);
        });
    }
    private ChallengeDialog(ChallengePlan p){plan=p;dialog=new BaseDialog(p.title());}
    private void setup(){
        dialog.addCloseListener();
        dialog.resizedShown(this::layout);
        dialog.show();
    }
    private void layout(){
        var body=dialog.cont;body.clearChildren();
        float w=Core.graphics.getWidth()/Scl.scl(),h=Core.graphics.getHeight()/Scl.scl();
        float left=Math.min(430,w*.44f),side=Math.max(120,Math.min(540,Math.min(h-150,w-left-60)));
        body.pane(t->{
            t.defaults().width(left-24).height(52).pad(3);
            t.button("",Icon.settings,plan.difficulty::show).update(b->b.setText(Lang.t("难度    ","Difficulty    ")+plan.difficulty.label())).row();
            t.button("",Icon.tree,()->research(false)).update(b->b.setText(Lang.t("科技    ","Tech    ")+plan.enabled.size()+" / "+plan.tree.all().size())).row();
            t.table(row->presets(row,()->{})).row();
            if(!plan.tree.optional().isEmpty())t.add(Lang.t("[lightgray]◇ 部分科技取决于通关顺序[]","[lightgray]\u25c7 Depends on campaign route[]")).wrap().height(30).row();
            t.button("",Icon.grid,this::blueprints).update(b->b.setText(Lang.t("核心    ","Core    ")+coreName())).get().getLabel().setEllipsis(true);
            t.row();
            t.button("",Icon.box,()->materials(false)).disabled(b->!plan.valid()).update(b->b.setText(Lang.t("物资    ","Cargo    ")+cargoSummary(false))).row();
            if(plan.sector.planet==Planets.serpulo){
                t.button("",Icon.download,()->materials(true)).update(b->b.setText(Lang.t("外部输入    ","Imports    ")+cargoSummary(true))).row();
            }
            t.add(Brief.text(Lang.t("[lightgray]新建独立存档[]","[lightgray]Creates a separate save[]"),Lang.t("[lightgray]从默认地图开始，新建普通存档。科技和物资只用于本局。[]","[lightgray]Creates a new save with its own tech and supplies.[]"))).wrap().height(46);
        }).width(left).height(side).scrollX(false).padRight(16);
        body.add(ChallengeBrowser.largePreview(plan.sector)).size(side);
        body.row();
        body.button("@back",Icon.left,dialog::hide).size(Math.min(left,180),56).left().padTop(12);
        body.button(Lang.t("开始挑战","Start challenge"),Icon.play,this::start).size(Math.min(side,210),56).right().padTop(12).disabled(b->!plan.valid()||generating);
    }
    private String coreName(){
        if(!plan.valid())return Lang.t("请开启核心科技","Unlock a core first");
        return plan.core().localizedName+(plan.blueprint.tiles.size==1?"":" · "+Strings.stripColors(plan.blueprint.name()).replace("[","[["));
    }
    private String cargoSummary(boolean imports){
        int kinds=0,total=0;
        for(var item:content.items()){
            int amount=imports?plan.rate(item):plan.amount(item);
            if(amount>0){kinds++;total+=amount;}
        }
        return kinds==0?(imports?Lang.t("关闭","Off"):Lang.t("空仓","Empty")):kinds+Lang.t(" 种 · "," types \u00b7 ")+total+(imports?"/min":"");
    }
    private void presets(Table row,Runnable rebuild){
        row.defaults().growX().height(44).pad(1);
        row.button(Lang.t("科技全开","All tech"),()->{plan.preset(true);rebuild.run();});
        row.button(Brief.text(Lang.t("流程可达","Campaign"),Lang.t("按战役流程可解锁","Campaign tech")),()->{plan.preset(false);rebuild.run();});
    }
    private void research(boolean playing){
        var d=new BaseDialog(Lang.t("本局科技","Tech"));d.addCloseButton();
        var list=new Table();var rules=state.rules;
        Runnable rebuild=()->techList(list);
        d.cont.table(t->presets(t,rebuild)).growX().row();
        if(!plan.tree.optional().isEmpty())d.cont.add(Brief.text(Lang.t("[accent]◇[] 取决于通关顺序","[accent]\u25c7[] Depends on campaign route"),Lang.t("[accent]◇[] 取决于通关顺序，流程可达默认开启。","[accent]\u25c7[] Route-dependent tech is included by default."))).pad(6).row();
        d.cont.table(t->{
            for(int i=0;i<categories.length;i++){
                int index=i;
                t.button(categories[i],Styles.flatTogglet,()->{category=index;rebuild.run();}).checked(b->index==category).size(90,44);
            }
            t.field(query,s->{query=s.strip().toLowerCase(Locale.ROOT);rebuild.run();}).width(165).padLeft(8).get().setMessageText(Lang.t("搜索科技","Search tech"));
        }).row();
        d.cont.pane(list).growY().width(556).scrollX(false);rebuild.run();
        if(playing)d.buttons.button(Lang.t("应用","Apply"),Icon.ok,()->{
            if(state.rules!=rules||net.client()||ChallengePlan.sector(rules)!=plan.sector){d.hide();return;}
            plan.apply(rules);if(net.server())Call.setRules(rules);
            ui.hudfrag.blockfrag.rebuild();d.hide();
        }).size(190,64);
        else d.hidden(plan::normalize);
        d.show();
    }
    private void techList(Table list){
        list.clearChildren();list.top().left();
        var sorted=new ArrayList<>(plan.tree.all());
        sorted.sort(Comparator.comparingInt(c->c.id));int count=0;
        for(var c:sorted){
            int group=c instanceof Block?0:c instanceof UnitType?1:c instanceof Item?2:3;
            if(group!=category||!matches(c))continue;
            if(count++%2==0)list.row();
            String label=(plan.tree.optional().contains(c)?"[accent]◇[] ":"")+c.localizedName;
            list.table(t->{
                t.image(c.uiIcon).size(32).padRight(5);
                t.check(label,plan.enabled.contains(c),on->{if(on)plan.enabled.add(c);else plan.enabled.remove(c);}).growX().left().get().getLabel().setWrap(true);
            }).width(260).height(Lang.en()?60:44).left();
        }
        if(count==0)list.add(Lang.t("[lightgray]无匹配科技[]","[lightgray]No matches[]")).pad(15);
    }
    private boolean matches(UnlockableContent c){return query.isEmpty()||c.name.contains(query)||c.localizedName.toLowerCase(Locale.ROOT).contains(query);}
    private void blueprints(){
        var d=new BaseDialog(Lang.t("选择核心和蓝图","Core and schematic"));d.addCloseButton();
        d.cont.pane(t->{
            for(var b:content.blocks())if(b instanceof CoreBlock core&&plan.enabled.contains(core)){
                var bare=ChallengePlan.bare(core);
                t.button(core.localizedName+" · "+core.itemCapacity,()->{plan.select(bare);d.hide();}).width(470).height(48).padTop(8).row();
                for(var s:ChallengePlan.choices(core))if(plan.allowed(s)&&s.tiles.size>1){
                    var row=t.button("",Styles.grayt,()->{plan.select(s);d.hide();}).size(470,96).padTop(3).get();
                    row.clearChildren();row.add(new mindustry.ui.dialogs.SchematicsDialog.SchematicImage(s)).size(82).scaling(Scaling.fit).padRight(10);
                    row.add(Strings.stripColors(s.name()).replace("[","[[")).width(270).ellipsis(true).left();
                    row.add(s.width+"×"+s.height).color(arc.graphics.Color.lightGray);
                    t.row();
                }
            }
            if(t.getCells().isEmpty())t.add(Lang.t("请先开启核心科技","Unlock a core first"));
        }).width(506).growY().scrollX(false);
        d.show();
    }
    private void materials(boolean imports){
        int max=imports?ChallengeImports.maxRate:plan.core().itemCapacity;
        var d=new BaseDialog(imports?Lang.t("外部输入 · 件/min","Imports \u00b7 items/min"):Lang.t("携带物资 · 每种上限 ","Cargo \u00b7 max per item: ")+max);d.addCloseButton();
        d.cont.table(t->{
            if(imports){
                t.button(Lang.t("全部清零","Clear all"),plan::clearRates).size(160,44);
            }else{
                t.button("50%",plan::half).size(160,44);
                t.button("0%",plan::empty).size(160,44);
            }
        }).padBottom(8).row();
        if(imports&&!plan.enabled.contains(Blocks.landingPad))d.cont.add(Lang.t("[accent]尚未开启接收台科技[]","[accent]Landing pad locked[]")).row();
        d.cont.pane(t->{
            int i=0;
            for(var item:content.items())if(plan.enabled.contains(item)){
                if(i++%2==0)t.row();
                t.table(row->{
                    row.image(item.uiIcon).size(28).padRight(4);
                    row.add(item.localizedName).width(Lang.en()?139:96).ellipsis(true).left().tooltip(item.localizedName);
                    row.button("",()->number(item.localizedName+(imports?" /min":""),imports?plan.rate(item):plan.amount(item),max,
                        v->{if(imports)plan.setRate(item,v);else plan.set(item,v);}))
                        .size(104,44).update(b->b.setText(Integer.toString(imports?plan.rate(item):plan.amount(item))));
                }).pad(3);
            }
        }).width(Lang.en()?600:510).maxHeight(430).scrollX(false);d.show();
    }
    private static void number(String name,int value,int max,arc.func.Intc accept){
        ui.showTextInput(name,"0 – "+max,9,""+value,true,s->accept.get(Math.min(max,Math.max(0,Strings.parseInt(s,0)))));
    }
    private void start(){
        if(generating||!state.isMenu()||net.active()||!plan.valid())return;
        generating=true;
        var loading=new BaseDialog(Lang.t("生成区块…","Generating sector\u2026"));loading.addCloseButton();loading.show();
        ChallengeBrowser.fresh(plan.sector).whenComplete((data,error)->Core.app.post(()->{
            generating=false;
            if(!loading.isShown()||!dialog.isShown())return;
            loading.hide();
            if(error!=null){ui.showException(error);return;}
            if(!state.isMenu()||net.active())return;
            ui.loadAnd(()->{
                if(!state.isMenu()||net.active()||!dialog.isShown())return;
                try{
                    SaveIO.load(new ByteArrayInputStream(data),world.context);
                    ChallengeGame.start(plan,control.saves);
                    dialog.hide();ChallengeBrowser.hide();ui.custom.hide();
                    ui.hudfrag.blockfrag.rebuild();
                }catch(Throwable e){
                    Log.err(e);if(state.isMenu())logic.reset();
                    else{dialog.hide();ChallengeBrowser.hide();ui.custom.hide();}
                    ui.showException(e);
                }
            });
        }));
    }
}
