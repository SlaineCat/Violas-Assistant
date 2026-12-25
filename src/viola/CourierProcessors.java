package viola;

import arc.*;
import arc.scene.ui.layout.Table;
import arc.struct.Seq;
import arc.util.*;
import java.util.ArrayList;
import java.util.List;
import mindustry.content.Blocks;
import mindustry.entities.Units;
import mindustry.game.EventType.Trigger;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.BaseDialog;
import mindustry.ui.fragments.BlockConfigFragment;
import mindustry.world.Block;
import mindustry.world.blocks.logic.LogicBlock;
import mindustry.world.blocks.logic.LogicBlock.*;
import static mindustry.Vars.*;
import static viola.Lang.t;

/** Local only. Neither membership nor the backup depends on coordinates or a global settings registry. */
final class CourierProcessors {
    private CourierProcessors(){}
    private static boolean installed,unavailable;
    private static Table configTable;
    private static BlockConfigFragment fragment;

    private static Courier owner;
    static void install(Courier courier){
        owner=courier;
        if(installed||headless)return;
        installed=true;
        Events.run(Trigger.update,CourierProcessors::configure);
    }

    private static boolean normal(Block block){
        return block==Blocks.microProcessor||block==Blocks.logicProcessor||block==Blocks.hyperProcessor;
    }
    private static boolean live(Building b,Team team){
        return b!=null&&b.tile!=null&&b.team==team&&!b.block.privileged&&b.isValid()&&world.build(b.pos())==b&&b.allowUpdate();
    }
    private static boolean configurable(LogicBuild p,Team team){
        return player!=null&&team==player.team()&&live(p,team)&&normal(p.block)&&p.block.configurable
            &&p.loadBlock==null&&p.shouldShowConfigure(player)&&Units.canInteract(player,p)&&!state.rules.isBanned(p.block);
    }
    static boolean usable(LogicBuild p,Team team){
        return configurable(p,team)&&p.enabled&&p.efficiency>0
            &&(p.block.consPower==null||p.power!=null&&p.power.status>0);
    }
    static Building linked(LogicBuild p,LogicLink link){
        if(!link.valid)return null;
        var b=world.build(link.x,link.y);
        return live(b,p.team)&&p.validLink(b)&&(link.lastBuild==null||link.lastBuild==b)&&CourierGoods.supports(b.block)?b:null;
    }
    private static void each(Team team,arc.func.Cons<LogicBuild> action){
        if(!Courier.local()||player==null||player.team()!=team)return;
        for(Block block:new Block[]{Blocks.microProcessor,Blocks.logicProcessor,Blocks.hyperProcessor}){
            for(var b:team.data().getBuildings(block))if(b instanceof LogicBuild p&&usable(p,team))action.get(p);
        }
    }
    static void targets(Team team,Seq<Building> out){
        each(team,p->collect(p,out));
    }
    static void collect(LogicBuild p,Seq<Building> out){
        if(!CourierLogic.marked(p.code))return;
        for(var link:p.links){
            var b=linked(p,link);
            if(b!=null&&!out.contains(b,true))out.add(b);
        }
    }

    private record Link(String name,int x,int y,boolean valid,Building target){}
    record Plan(LogicBuild processor,Team team,int pos,List<Link> links,String before,String after,String goods){
        // updateCode recompiles in place. Unlike readCompressed it never clears/recreates the links.
        boolean apply(){
            if(!Courier.local()||!equals(preview(processor,goods!=null)))return false;
            var claims=goods==null?List.<CourierDepot.Claim>of():CourierDepot.claims(processor);
            processor.updateCode(after);
            if(after.equals(processor.code)){
                if(owner!=null)owner.retire(processor,claims);
                return true;
            }
            processor.updateCode(before);
            return false;
        }
        String label(){
            var text=new StringBuilder(location(processor)).append(" → ");
            for(Link link:links)if(link.target!=null)text.append(location(link.target)).append("  ");
            return text.append(" · ").append(goods).toString();
        }
    }
    private static String location(Building b){return b.block.localizedName+" ("+b.tileX()+", "+b.tileY()+")";}

    static Plan preview(LogicBuild p,boolean batch){
        if(!(batch?usable(p,p.team):configurable(p,p.team))||p.links.size>6000)return null;
        String goods=batch?CourierLogic.delivery(p):null;
        if(batch&&goods==null)return null;
        String after=p.code.startsWith(CourierLogic.header)?CourierLogic.restore(p.code):CourierLogic.mark(p.code);
        if(after==null)return null;
        var links=new ArrayList<Link>();
        for(var link:p.links){
            if(link.name==null||link.name.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>64)return null;
            links.add(new Link(link.name,link.x,link.y,link.valid,world.build(link.x,link.y)));
        }
        var relative=p.relativeConnections();
        if(LogicBlock.compress(after,relative).length>16000||LogicBlock.compress(p.code,relative).length>16000)return null;
        return new Plan(p,p.team,p.pos(),links,p.code,after,goods);
    }

    private static String off(){
        return Core.settings.getBool("va-courier",false)?"":t("\n[accent]请在设置里开启统筹运输，才会配送。[]","\n[accent]Enable courier delivery in settings to start deliveries.[]");
    }
    private static String notice(){
        return Brief.text(t("原代码会被停用并备份，连接保留。蓝图也带备份。取消勾选可恢复；改写标记会丢失备份。",
            "Replaces code with an inactive backup, including in schematics. Links stay. Uncheck to restore. Editing the marker can erase the backup."),
            t("原逻辑会停用，代码备份随处理器和蓝图保存。关闭总开关也不会运行原代码。取消勾选并确认可恢复原代码，沿用当前连接；改写标记会丢失备份。",
            "Replaces the program with an inactive backup that travels with schematics. Turning delivery off leaves it inactive. Uncheck and confirm to restore the original code with current links. Editing the marker can erase the backup."))+off();
    }

    // Both supported clients build the pencil in this package-private table; no public extension event.
    private static void configure(){
        if(unavailable||control==null||control.input==null)return;
        var config=control.input.config;
        if(config==null||!config.isShown()||!(config.getSelected() instanceof LogicBuild p)||!Courier.local()||!configurable(p,p.team))return;
        if(fragment!=config){
            try{configTable=Reflect.get(BlockConfigFragment.class,config,"table");fragment=config;}
            catch(RuntimeException e){unavailable=true;Log.err("Viola: processor configuration unavailable",e);return;}
        }
        if(configTable==null||configTable.find("viola-courier")!=null)return;
        configTable.row();
        configTable.table(Styles.black6,row->{
            var box=row.check(t("使用 Viola 的统筹规划运输","Use Viola’s coordinated delivery"),CourierLogic.marked(p.code),on->toggle(p,on)).pad(6).get();
            box.setProgrammaticChangeEvents(false);
            box.update(()->{
                box.setChecked(CourierLogic.marked(p.code));
                box.setDisabled(!Courier.local()||!configurable(p,p.team));
            });
            if(!Core.settings.getBool("va-courier",false))row.row().add(off().trim()).padBottom(5);
        }).name("viola-courier");
        configTable.pack();
    }
    private static void toggle(LogicBuild p,boolean enable){
        if(!Courier.local()||enable==CourierLogic.marked(p.code))return;
        var plan=preview(p,false);
        if(plan==null){
            ui.showInfo(t("配置不可用、过长或备份损坏，未更改。","Unavailable, oversized or damaged configuration. Nothing changed."));return;
        }
        Runnable apply=()->{if(!Courier.local()||!plan.apply())ui.showInfo(t("处理器或连接已变化，未更改。","Processor or links changed. Nothing applied."));};
        if(enable){
            if(plan.before.isEmpty())apply.run();
            else ui.showConfirm(t("停用并备份原代码？","Replace and back up the program?"),notice(),apply);
        }else if(plan.after.isEmpty())apply.run();
        else{
            var dialog=new BaseDialog(t("恢复原代码？","Restore original program?"));
            dialog.cont.add(Brief.text(t("将按当前连接执行以下代码，请先核对来源。","This code will run with current links. Check its source."),
                t("将移除运输标记，按当前连接运行备份代码。若来自蓝图，请先核对内容和来源。","Removes the marker and runs the backup with current links. Check the program and its schematic source first."))).wrap().width(480).row();
            dialog.cont.pane(table->table.add(plan.after.replace("[","[[")).left()).width(480).maxHeight(300);
            dialog.addCloseButton();dialog.buttons.button(t("恢复并运行","Restore and run"),()->{dialog.hide();apply.run();});dialog.show();
        }
    }

    static void migrate(){
        if(!Courier.local()||player==null){ui.showInfo(t("请先进入单人地图。","Open a single-player map first."));return;}
        var plans=new ArrayList<Plan>();
        each(player.team(),p->{var plan=preview(p,true);if(plan!=null)plans.add(plan);});
        String scope=Brief.text(t("仅限从己方核心取指定物品、送到对应连接建筑的纯运输逻辑。","Only dedicated delivery routes from friendly cores to matching linked buildings."),
            t("识别从核心向投影器配送的固定或动态选货逻辑。跳过兼有其他功能、目标不明或配置过长的处理器。",
              "Recognizes dedicated core-to-projector deliveries with fixed or dynamic items. Mixed controls, ambiguous targets and oversized configurations are skipped."));
        if(plans.isEmpty()){ui.showInfo(t("没有符合条件的处理器。\n","No eligible processors.\n")+scope);return;}
        var dialog=new BaseDialog(t("迁移外卖逻辑","Migrate delivery programs")+" · "+plans.size());
        String handoff=t("\n只释放这些程序正在控制的运输单位和可核实的绑定标记。","\nReleases only these programs’ current carriers and verified assignment flags.");
        dialog.cont.labelWrap(scope+handoff+"\n"+notice()).width(520).pad(6).row();
        dialog.cont.pane(table->{for(var plan:plans)table.labelWrap(plan.label()).width(485).left().pad(5).row();}).maxHeight(320);
        dialog.addCloseButton();
        dialog.buttons.button(t("全部迁移","Migrate all"),()->ui.showConfirm(t("覆盖这些处理器的代码？","Replace these programs?")+" ("+plans.size()+")",notice()+handoff,()->{
            int done=0;
            for(var plan:plans)if(Courier.local()&&plan.apply())done++;
            dialog.hide();
            ui.showInfo(t("已迁移：","Migrated: ")+done+t("，已变化或不可用，跳过：",". Changed or unavailable, skipped: ")+(plans.size()-done)+off());
        }));
        dialog.show();
    }
}
