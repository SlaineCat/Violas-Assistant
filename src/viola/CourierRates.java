package viola;

import arc.Core;
import arc.scene.event.Touchable;
import arc.scene.ui.layout.Table;
import arc.struct.Seq;
import arc.util.Strings;
import java.util.*;
import mindustry.gen.Building;
import mindustry.ui.Styles;
import mindustry.world.Block;
import mindustry.world.blocks.logic.LogicBlock;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;
import static mindustry.Vars.*;

/** Run-length encoded intervals in simulation time. Weight by actual observed building-ticks. */
final class CourierRates {
    static final int window=180*60;
    private static final class Span {
        final int total,off;
        double duration;
        Span(int total,int off){this.total=total;this.off=off;}
    }
    static final class History {
        final ArrayDeque<Span> spans=new ArrayDeque<>();
        double length,observed,down;
        int count,off,downSpans;
        void add(int total,int stopped,double delta){
            if(delta<=0)return;
            Span tail=spans.peekLast();
            if(tail==null||tail.total!=total||tail.off!=stopped){
                tail=new Span(total,stopped);spans.add(tail);if(stopped>0)downSpans++;
            }
            tail.duration+=delta;observed+=total*delta;down+=stopped*delta;length+=delta;
            while(length>window){
                Span first=spans.getFirst();double d=Math.min(length-window,first.duration);
                length-=d;observed-=first.total*d;down-=first.off*d;first.duration-=d;
                if(first.duration<=0){spans.remove();if(first.off>0)downSpans--;}
            }
        }
        String percent(){
            if(observed<=0)return "—";
            if(downSpans==0)return "100%";
            double value=Math.max(0,100*(1-down/observed));
            return value>99.99?">99.99%":Strings.autoFixed((float)value,2)+"%";
        }
    }
    private final Map<Block,History> histories=new LinkedHashMap<>();
    private final Set<Building> customers=new HashSet<>();
    private String text="";
    private float refresh;
    void clear(){linger=0;histories.clear();customers.clear();text="";refresh=0;}
    void links(Seq<Building> destinations){
        customers.clear();
        for(var b:destinations)if(CourierGoods.supports(b.block)&&Core.settings.getBool(CourierGoods.key(b.block),true)){
            customers.add(b);histories.computeIfAbsent(b.block,k->new History());
        }
    }
    void sample(float delta){
        if(!(delta>0)||histories.isEmpty())return;
        for(var h:histories.values()){h.count=0;h.off=0;}
        for(Building b:customers){
            if(!b.isValid()||b.team!=player.team())continue;
            var h=histories.get(b.block);h.count++;
            if(!b.enabled||!(b.efficiency>0))h.off++;
        }
        for(var h:histories.values())h.add(h.count,h.off,delta);
        if((refresh-=delta)>0)return;
        refresh=15;var lines=new StringBuilder();
        for(var entry:histories.entrySet()){
            History h=entry.getValue();if(h.count==0)continue;
            if(lines.length()>0)lines.append('\n');
            lines.append(entry.getKey().localizedName).append("   ").append(h.percent());
        }
        text=lines.toString();
    }
    private static boolean planning(Block b){return CourierGoods.supports(b)||b instanceof LogicBlock&&!b.privileged;}
    private long linger;
    private String diagnostic="";
    private boolean inspect(Coverage coverage){
        if(text.isEmpty()||customers.isEmpty()||!Courier.local()||!Core.settings.getBool(Courier.enabled,false)
            ||!ui.hudfrag.shown()||Core.scene.hasDialog()||control==null||control.input==null)return false;
        var in=control.input;
        if(coverage.shown()||in.commandMode||planning(in.block))return true;
        for(var plan:in.selectPlans)if(!plan.breaking&&planning(plan.block))return true;
        if(in.config.isShown()&&in.config.getSelected() instanceof LogicBuild p&&p.team==player.team()&&!p.block.privileged)return true;
        if(Core.scene.hasMouse())return false;
        var b=world.buildWorld(Core.input.mouseWorldX(),Core.input.mouseWorldY());
        return customers.contains(b)||b instanceof LogicBuild p&&p.team==player.team()&&CourierLogic.marked(p.code);
    }
    void install(Coverage coverage,Courier courier){
        var root=new Table();root.setFillParent(true);root.bottom().left();root.touchable=Touchable.childrenOnly;
        root.visible(()->{
            if(inspect(coverage)){diagnostic=courier.summary();linger=arc.util.Time.millis()+1200;return true;}
            var hit=Core.scene.getHoverElement();
            return Courier.local()&&Core.settings.getBool(Courier.enabled,false)&&ui.hudfrag.shown()&&!Core.scene.hasDialog()
                &&!customers.isEmpty()&&(arc.util.Time.millis()<linger||hit!=null&&hit.isDescendantOf(root));
        });
        root.table(Styles.black8,t->{
            t.touchable=Touchable.childrenOnly;
            t.margin(8);t.label(()->Brief.text(Lang.t("客户运行率 · 3 分钟","Uptime · 3 min"),
                Lang.t("外卖客户运行率 · 最近 3 分钟","Courier customers · Uptime over the last 3 min"))).left().color(mindustry.graphics.Pal.accent).row();
            t.label(()->text).left().row();
            t.collapser(box->{
                box.touchable=Touchable.disabled;
                box.label(()->diagnostic).left().color(mindustry.graphics.Pal.lightOrange);
            },false,()->!diagnostic.isEmpty()).left().row();
            t.button(Core.bundle.get("setting.va-courier-resume.name"),()->courier.recovery.show(courier))
                .height(38).padTop(5).growX();
        }).padLeft(10).padBottom(62);
        ui.hudGroup.addChild(root);
    }
}
