package viola;

import arc.Events;
import arc.func.Cons;
import arc.scene.ui.layout.Table;
import arc.util.*;
import java.util.*;
import mindustry.content.Blocks;
import mindustry.game.EventType.Trigger;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.BaseDialog;
import mindustry.ui.fragments.BlockConfigFragment;
import mindustry.world.blocks.campaign.LaunchPad.LaunchPadBuild;
import mindustry.world.blocks.logic.LogicBlock;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;
import static java.nio.charset.StandardCharsets.UTF_8;
import static mindustry.Vars.*;
import static viola.Lang.t;

/** Only an explicit checkbox change writes code. Reading links never migrates a program. */
final class LaunchProcessor {
    private LaunchProcessor(){}
    private static final String header="stop\nset violaLaunchV1 \"";
    private static final Map<String,Boolean> checked=new WeakHashMap<>();
    private static boolean installed,unavailable;
    private static BlockConfigFragment fragment;
    private static Table configTable;

    // Reuse the courier's inert, checksummed backup format, with a distinct first variable.
    static boolean reserved(String code){return code.startsWith(header);}
    private static String restore(String code){
        if(!reserved(code)||code.length()>102400)return null;
        String original=CourierLogic.restore(CourierLogic.header+code.substring(header.length()));
        return original==null||reserved(original)||original.startsWith(CourierLogic.header)?null:original;
    }
    private static String mark(String code){
        String backup=CourierLogic.mark(code);
        return backup==null?null:header+backup.substring(CourierLogic.header.length());
    }
    static boolean marked(LogicBuild p){
        return p!=null&&reserved(p.code)&&checked.computeIfAbsent(p.code,s->restore(s)!=null);
    }
    private static boolean local(){
        return state!=null&&state.isGame()&&state.isCampaign()&&LaunchPlan.allowed(state.getSector());
    }
    static boolean active(LogicBuild p){
        return marked(p)&&local()&&CourierProcessors.usable(p,p.team);
    }
    static void eachPad(LogicBuild p,Cons<LaunchPadBuild> action){
        if(!active(p))return;
        links(p,action);
    }
    static void links(LogicBuild p,Cons<LaunchPadBuild> action){
        for(var link:p.links){
            if(!link.valid||!(world.build(link.x,link.y) instanceof LaunchPadBuild pad))continue;
            // A pad paused by the planner must still be discoverable when demand returns.
            if((pad.block==Blocks.launchPad||pad.block==Blocks.advancedLaunchPad)&&pad.team==p.team
                &&(link.lastBuild==null||link.lastBuild==pad)&&p.validLink(pad)&&pad.allowUpdate()
                &&world.build(pad.pos())==pad&&!state.rules.isBanned(pad.block))action.get(pad);
        }
    }

    private record Link(String name,int x,int y,boolean valid,Building target){}
    record Plan(LogicBuild processor,Team team,int pos,List<Link> links,String before,String after){
        boolean apply(){
            if(!equals(preview(processor)))return false;
            processor.updateCode(after);
            if(after.equals(processor.code))return true;
            processor.updateCode(before);
            return false;
        }
    }
    private static boolean configurable(LogicBuild p){
        return local()&&CourierProcessors.configurable(p,p.team)&&!p.code.startsWith(CourierLogic.header);
    }
    static Plan preview(LogicBuild p){
        if(!configurable(p)||p.links.size>6000)return null;
        String after=reserved(p.code)?restore(p.code):mark(p.code);
        if(after==null)return null;
        var links=new ArrayList<Link>();
        for(var link:p.links){
            if(link.name==null||link.name.getBytes(UTF_8).length>64)return null;
            links.add(new Link(link.name,link.x,link.y,link.valid,world.build(link.x,link.y)));
        }
        var relative=p.relativeConnections();
        if(LogicBlock.compress(after,relative).length>16000||LogicBlock.compress(p.code,relative).length>16000)return null;
        return new Plan(p,p.team,p.pos(),links,p.code,after);
    }

    static void install(){
        if(installed||headless)return;
        installed=true;
        Events.run(Trigger.update,LaunchProcessor::configure);
    }
    private static void configure(){
        if(unavailable||control==null||control.input==null)return;
        var config=control.input.config;
        if(config==null||!config.isShown()||!(config.getSelected() instanceof LogicBuild p)
            ||!local()||!CourierProcessors.configurable(p,p.team))return;
        if(fragment!=config){
            try{configTable=Reflect.get(BlockConfigFragment.class,config,"table");fragment=config;}
            catch(RuntimeException e){unavailable=true;Log.err("Viola: launch configuration unavailable",e);return;}
        }
        if(configTable==null||configTable.find("viola-launch")!=null)return;
        configTable.row();
        configTable.table(Styles.black6,row->{
            var box=row.check(t("使用 Viola 的统筹规划发射","Use Viola’s coordinated launches"),marked(p),on->toggle(p,on)).pad(6).get();
            box.setProgrammaticChangeEvents(false);
            box.update(()->{box.setChecked(marked(p));box.setDisabled(!configurable(p));});
        }).name("viola-launch");
        configTable.pack();
    }
    private static void toggle(LogicBuild p,boolean enable){
        if(enable==marked(p))return;
        var plan=preview(p);
        if(plan==null){
            ui.showInfo(t("配置不可用、过长或备份损坏，未更改。","Unavailable, oversized or damaged configuration. Nothing changed."));return;
        }
        Runnable apply=()->{if(!plan.apply())ui.showInfo(t("处理器或连接已变化，未更改。","Processor or links changed. Nothing applied."));};
        if(plan.before.isEmpty()||plan.after.isEmpty()){apply.run();return;}
        if(enable){
            ui.showConfirm(t("停用并备份原代码？","Replace and back up the program?"),Brief.text(
                t("原代码将停用。分享蓝图也会分享备份。取消勾选可恢复，改写标记会丢失备份。",
                  "The program will stop. Shared schematics include its backup. Uncheck to restore. Editing the marker can erase the backup."),
                t("原代码将停用，Viola 会控制已连接的发射台。备份随处理器保存，分享蓝图也会分享备份。取消勾选可按当前连接恢复原代码，改写标记会丢失备份。",
                  "Viola will stop the program and control linked launch pads. The backup stays on the processor and travels with shared schematics. Uncheck to restore with current links. Editing the marker can erase the backup.")),apply);
        }else{
            var dialog=new BaseDialog(t("恢复原代码？","Restore original program?"));
            dialog.cont.add(Brief.text(t("以下代码将按当前连接运行，请核对来源。","This code will run with current links. Check its source."),
                t("将移除发射标记，按当前连接运行备份代码。若来自蓝图，请先核对内容和来源。",
                  "Removes the launch marker and runs the backup with current links. Check the program and its schematic source first."))).wrap().width(480).row();
            dialog.cont.pane(table->table.add(plan.after.replace("[","[[")).left()).width(480).maxHeight(300);
            dialog.addCloseButton();dialog.buttons.button(t("恢复并运行","Restore and run"),()->{dialog.hide();apply.run();});dialog.show();
        }
    }
}
