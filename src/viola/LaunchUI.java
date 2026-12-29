package viola;

import arc.Core;
import arc.Events;
import arc.scene.ui.Dialog;
import arc.scene.ui.Label;
import arc.scene.ui.ScrollPane;
import arc.scene.ui.layout.Cell;
import arc.scene.ui.layout.Table;
import mindustry.game.EventType.Trigger;
import mindustry.type.Item;
import mindustry.type.Sector;
import mindustry.ui.dialogs.BaseDialog;

import static mindustry.Vars.*;
import static viola.Lang.t;

final class LaunchUI {
    private static final String marker="va-launch-controls";
    private static Dialog last;

    static void install(){
        ui.paused.shown(()->{
            if(!state.isCampaign())return;
            Sector here=state.getSector();
            if(!LaunchPlan.allowed(here))return;
            var menu=ui.paused.cont;
            menu.row();
            menu.button(title(),()->open(here)).colspan(Math.max(1,menu.getColumns())).width(360).height(46);
        });
        // PlanetDialog.showStats creates a fresh, anonymous BaseDialog on both clients.
        Events.run(Trigger.update,()->{
            Dialog top=ui.planet.isShown()?Core.scene.getDialog():null;
            if(last==top)return;
            last=top;
            Sector source=ui.planet.selected;
            if(top==null||top==ui.planet||source==null||!source.name().contentEquals(top.title.getText())
                ||!LaunchPlan.allowed(source)||top.cont.getCells().size!=1)return;
            if(top.cont.getCells().first().get() instanceof ScrollPane pane && pane.getWidget() instanceof Table stats){
                if(stats.find(marker)!=null)return;
                String time=Core.bundle.get("sectors.time")+" [accent]";
                boolean found=false;
                Cell<?> next=null;
                for(Cell<?> cell:stats.getCells()){
                    if(!(cell.get() instanceof Label label))continue;
                    String text=label.getText().toString();
                    if(text.startsWith(time))found=true;
                    if(found&&(text.equals(Core.bundle.get("sectors.export"))||text.equals(Core.bundle.get("sectors.import"))
                        ||text.equals(Core.bundle.get("sectors.stored")))){next=cell;break;}
                }
                if(!found)return;
                Table controls=insert(stats,next);
                gateButton(controls,source);
                controls.button(title(),()->open(source)).growX().height(44).row();
                if(LaunchPlan.managed(source)||source.info.imports.size>0||hasSupport(source))summary(controls,source);
                stats.invalidateHierarchy();
            }
        });
    }

    // Production may be absent. Insert before the next section without reordering native cells.
    static Table insert(Table stats,Cell<?> next){
        var controls=new Table();
        controls.name=marker;
        if(next==null){
            stats.row();stats.add(controls).left().row();
        }else{
            var heading=next.get();
            Table group=new Table();
            next.setElement(group);
            group.add(controls).left().padBottom(6).row();
            group.add(heading).left();
        }
        return controls;
    }

    static String title(){return t("发射台统筹规划","Launch Pad Planner");}
    static String gateHint(){
        return Brief.text(t("达到储备线才发射，提前装货可能使库存暂时低于储备线。离区可续发已装满的首批，回区扣除台内货物和用油。",
                             "Launch at the reserve. Preloading may take stock below it. A full first batch can launch while away; its cargo and oil are deducted on return."),
            t("本区块共用储备线，按每种物品单独判断。达到后按接收能力发射，低于时先补库。发射台仍会提前装货。\n未验证的台离区时可按进度送出已装满的首批，回区扣除台内货物和用油。持续输出仍需实发并补货。",
              "Each item uses the same reserve. Ship at the reserve, subject to receiver capacity. Refill below it. Pads can preload.\nUnverified pads can finish one full first batch while away. Its cargo and oil are deducted on return. Sustained service needs a real launch and refill."));
    }

    static String[] headings(){return new String[]{t("自产","Local"),t("余量","Surplus"),t("库存变化","Stock Δ"),t("输出","Out"),t("接收","In")};}
    private static boolean hasSupport(Sector s){
        return s.planet.sectors.contains(other->other!=s&&other.info.destination==s&&LaunchPlan.managed(other));
    }
    static String number(float rate,boolean signed){
        if(!Float.isFinite(rate))return "—";
        int n=Math.round(rate*60);
        return (signed&&n>0?"+":"")+n;
    }
    private static void summary(Table parent,Sector s){
        var info=s.info;
        var data=s.isBeingPlayed()?null:LaunchLedger.sample(s);
        int floor=LaunchPlan.threshold(LaunchPlan.gate(s),info.storageCapacity);
        parent.add(t("[accent]物流收支[] · 每分钟","[accent]Logistics[] · per minute")+
            (s.isBeingPlayed()?t(" · 近期"," · recent"):t(" · 离区估算"," · estimated"))).left().padTop(8).row();
        parent.table(table->{
            table.defaults().pad(2);table.add().size(22);
            for(String heading:headings())table.add("[lightgray]"+heading).right().minWidth(57);
            table.row();
            for(Item item:content.items()){
                float out=LaunchLedger.mean(info.export,item),in=LaunchLedger.mean(info.imports,item);
                float raw=LaunchLedger.mean(info.rawProduction,item),net=LaunchLedger.mean(info.production,item);
                if(out==0&&in==0&&raw==0&&net==0&&(data==null||!data.controlled.containsKey(item.name)&&!data.landed.containsKey(item.name)))continue;
                float local=Math.max(0,raw-(data==null?in:data.landed.get(item.name,in)));
                float surplus=LaunchNetwork.surplus(s,item,data!=null&&data.net.containsKey(item.name)?data:null);
                int stock=s.isBeingPlayed()&&state.rules.defaultTeam.core()!=null?state.rules.defaultTeam.core().items.get(item):info.items.get(item);
                int cap=s.isBeingPlayed()&&state.rules.defaultTeam.core()!=null?state.rules.defaultTeam.core().storageCapacity:info.storageCapacity;
                if(cap>0&&stock>=cap)net=Math.min(net,0);
                if(stock==0)net=Math.max(0,net);
                table.image(item.uiIcon).size(22);
                table.add(number(local,false)).right();table.add(number(surplus,false)).right();
                table.add(number(net,true)).right();table.add(number(out,false)).right();table.add(number(in,false)).right().row();
                if(data!=null&&data.controlled.containsKey(item.name)&&out==0){
                    String reason=stock<floor?t("补库中","Replenishing"):s.isAttacked()?t("区块受袭","Under attack"):
                        !LaunchPorts.valid(s,info.destination)?t("没有接收基地","No destination"):
                        LaunchPorts.limit(info.destination,item)<=0?t("等待接收台","Waiting for receiver"):t("暂无外运余量","No spare supply");
                    table.add("[gray]"+reason).colspan(6).left().padLeft(26).row();
                }
            }
        }).left().row();
        if(data!=null&&floor>=0&&!data.first.isEmpty()){
            for(var batch:data.first.values()){
                var cargo=content.item(batch.item);if(cargo==null)continue;
                String note=batch.spent?(batch.landed?t("首批已着陆 #","First batch landed at #"):t("已交接收台 #","Handed to #"))+batch.destination:
                    t("待接收 · 仅此一批","Pending · one batch only");
                parent.add("[accent]"+cargo.localizedName+" × "+batch.amount+"[]  "+note).left().row();
            }
        }
        for(Sector source:s.planet.sectors){
            if(source==s||!source.hasBase())continue;
            var saved=LaunchLedger.sample(source);if(saved==null||saved.first.isEmpty())continue;
            for(var batch:saved.first.values()){
                if(!batch.spent||batch.destination!=s.id)continue;
                Item item=content.item(batch.item);if(item==null)continue;
                String note=batch.landed?t("首批已着陆","First batch landed"):t("首批已交接收台","First batch handed to pad");
                parent.add("[accent]"+item.localizedName+" × "+batch.amount+"[]  "+note+"  ← #"+source.id).left().row();
            }
        }
        parent.add(Brief.text(t("余量为估算，接收按实际着陆记录。","Surplus estimated. Receipts use landing records."),
            t("自产扣除已记录的进口；余量估算扣除本地消耗后的供应。满仓时正增长按 0 显示，输出和着陆可相差一批或更多。",
              "Local excludes recorded imports. Surplus estimates supply after local use. Full storage shows no growth. Dispatch and landing can differ by one or more batches.")))
            .wrap().width(365).left().padBottom(6).row();
    }

    private static void gateButton(Table table,Sector source){
        var row=table.table().width(360).padBottom(4).get();
        table.row();
        row.button(t("溢流门","Overflow gate"),()->edit(source)).growX().height(44);
        row.label(()->{
            String gate=LaunchPlan.gate(source);
            return gate.isEmpty()?t("关","Off"):"[accent]"+gate+"[]";
        }).width(106).padLeft(12);
    }

    private static void edit(Sector source){
        if(!LaunchPlan.allowed(source))return;
        var dialog=new BaseDialog(t("溢流门","Overflow gate"));
        dialog.cont.add(PlanetTools.label(source)).width(400).wrap().row();
        if(!LaunchPlan.managed(source))dialog.cont.add(t("[accent]尚未接入。[] 在本区块用处理器连接高级发射台，勾选「使用 Viola 的统筹规划发射」。",
            "[accent]No managed pads yet.[] Link a processor to an advanced launch pad here and enable “Use Viola’s coordinated launches”."))
            .width(400).wrap().padTop(10).row();
        dialog.cont.add(gateHint()).width(400).wrap().pad(12).row();
        var field=dialog.cont.field(LaunchPlan.gate(source),s->{}).width(260).height(48).get();
        field.setMessageText(t("如 2000 或 90%","e.g. 2000 or 90%"));
        dialog.cont.row();
        dialog.cont.table(row->{
            row.defaults().size(180,48).pad(4);
            row.button(t("关闭溢流门","Turn off"),()->save(dialog,source,""));
            row.button("@ok",()->save(dialog,source,field.getText().strip()));
        });
        dialog.addCloseButton();dialog.show();
    }

    private static void save(BaseDialog dialog,Sector source,String value){
        if(!LaunchPlan.allowed(source)){dialog.hide();return;}
        if(LaunchPlan.gate(source,value))dialog.hide();
        else ui.showInfo(t("请输入有效数量或百分比，如 2000 或 90%。","Enter a valid amount or percentage, e.g. 2000 or 90%."));
    }

    private static void open(Sector target){
        if(!LaunchPlan.allowed(target))return;
        var dialog=new BaseDialog(title());
        dialog.cont.add(t("接收区块：","Receive at: ")+"[accent]"+PlanetTools.label(target)+"[]").width(460).wrap().row();
        gateButton(dialog.cont,target);
        if(LaunchPlan.managed(target)||hasSupport(target)){
            dialog.cont.button(t("查看物流收支","View logistics"),()->{
                var stats=new BaseDialog(PlanetTools.label(target));
                stats.cont.pane(table->summary(table,target)).scrollX(false).growY();stats.addCloseButton();stats.show();
            }).size(360,42).row();
        }
        var list=new Table();
        dialog.cont.pane(list).scrollX(false).growY().width(500).pad(6).row();
        populate(list,target);
        dialog.cont.button(t("全星改向此区块","Redirect all to this sector"),()->{
            if(!LaunchPlan.allowed(target))return;
            ui.showConfirm(title(),confirmation(PlanetTools.label(target)),()->{
                if(!dialog.isShown()||!LaunchPlan.allowed(target))return;
                int count=LaunchPlan.redirect(target);
                populate(list,target);
                ui.showInfoFade(t("已改向的区块：","Redirected sectors: ")+count);
            });
        }).size(360,48);
        dialog.addCloseButton();dialog.show();
    }

    static String confirmation(String target){
        return t("将 S 星其他有发射记录的基地改向 ","Redirect other Serpulo bases with launch records to ")+target+
            t("？原目标会被覆盖，锁定的渠道跳过。","? This overwrites their destinations. Locked routes are skipped.");
    }

    private static void populate(Table list,Sector target){
        list.clearChildren();
        list.top().left();
        list.add(t("[accent]发射 → 当前接收[]","[accent]From → Current destination[]")).left().row();
        route(list,target,target);
        for(Sector source:target.planet.sectors){
            if(source!=target&&LaunchPlan.allowed(source))route(list,source,target);
        }
        list.add(Brief.text(t("无记录？先进入发射区块一次。手动改向会解除原渠道锁定。",
                              "No record? Visit the source once. Manual rerouting breaks the lock."),
            t("没有发射记录的基地会跳过。进入发射区块一次即可检查发射台。锁定只保护当前渠道，仍可在原版界面手动改向。",
              "Bases without launch records are skipped. Visit the source once to check its pads. A lock protects only the current route; you can still redirect it manually.")))
            .width(452).wrap().left().padTop(12).row();
        list.invalidateHierarchy();
    }

    static String status(boolean self,boolean eligible,boolean locked,boolean already){
        if(locked)return t("锁定 · 跳过","Locked · skipped");
        if(self)return t("接收区块 · 跳过","Receiver · skipped");
        if(!eligible)return t("无记录 · 跳过","No record · skipped");
        return already?t("已指向 · 跳过","Already routed · skipped"):t("将改向","Will redirect");
    }

    private static void route(Table list,Sector source,Sector target){
        Sector dest=source.info.destination;
        boolean locked=LaunchPlan.locked(source),eligible=LaunchPlan.eligible(source);
        String current=dest==null?t("未设置","Unset"):PlanetTools.label(dest);
        String note=status(source==target,eligible,locked,dest==target)+(LaunchPlan.managed(source)?t(" · 已接入"," · Managed"):"");
        list.table(row->{
            row.add(PlanetTools.label(source)+" → "+current+"\n[lightgray]"+note+"[]").width(324).wrap().left();
            row.button(locked?t("解锁","Unlock"):t("锁定","Lock"),()->{
                if(!LaunchPlan.allowed(target)||!LaunchPlan.allowed(source))return;
                if(source.info.destination==dest&&LaunchPlan.locked(source)==locked)LaunchPlan.lock(source,!locked);
                populate(list,target);
            }).size(116,44).padLeft(12).disabled(!locked&&(!eligible||dest==null||dest==source||!dest.hasBase()));
        }).padTop(10).left().row();
    }
}
