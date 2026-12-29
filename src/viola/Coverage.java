package viola;

import arc.*;
import arc.graphics.Color;
import arc.graphics.g2d.*;
import arc.math.geom.Rect;
import arc.scene.event.Touchable;
import arc.scene.ui.layout.Table;
import arc.struct.*;
import arc.util.*;
import mindustry.game.EventType.*;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.ui.Fonts;
import mindustry.ui.Styles;
import mindustry.world.Block;
import mindustry.world.blocks.defense.*;
import viola.CoverageMap.Source;
import viola.CoverageTabs.Page;
import static mindustry.Vars.*;

/** Independent HUD layer; the host arbitrates hotkeys with the resource field. */
final class Coverage {
    private static final Color[] colors={Color.valueOf("ff4358"),Color.valueOf("42dbff"),Color.valueOf("64ff96"),
        Color.valueOf("ffda54"),Color.valueOf("8d97ff"),Color.valueOf("af86ff"),Color.valueOf("d178ff"),
        Color.valueOf("f975ee"),Color.valueOf("ff71aa")};
    private static final Color stopped=Color.valueOf("ffa04d"),idle=Color.valueOf("a3b0bf");
    static Color speedColor(CoverageMap map,float speed){return colors[map.tier(speed)];}
    static float previewAlpha(long millis){
        return PreviewPulse.alpha(millis);
    }
    static void speedFill(CoverageMap map,CoveragePreview preview,Building b,float alpha,Color out){
        if(preview.improves(b)){
            out.set(speedColor(map,preview.predicted(b))).a(alpha);
        }else{
            Color c=speedColor(map,b.timeScale());
            out.set(c).a(c==colors[0]?.79f:.61f);
        }
    }
    static Color repairColor(boolean damaged){return damaged?colors[2]:colors[1];}
    static void repairFill(CoverageMap map,CoveragePreview preview,Building b,float alpha,Color out){
        if(preview.improvesRepair(b))out.set(repairColor(b.damaged())).a(alpha);
        else{
            Color c=b.damaged()?(map.healing(b)?colors[2]:colors[0]):map.repair(b)>0?colors[1]:idle;
            out.set(c).a(c==idle?.16f:c==colors[0]?.79f:.61f);
        }
    }
    private final Color fill=new Color();
    private String[][] tiers={{"",""},{"",""}};
    private final CoverageMap map=new CoverageMap();
    private final CoveragePreview preview=new CoveragePreview(map);
    private final Rect view=new Rect();
    private final Seq<Building> visible=new Seq<>(Building.class);
    private final IntMap<String> numbers=new IntMap<>();
    private final Color saved=new Color(),mix=new Color(),ink=new Color();
    private arc.input.KeyBind key,toggle;
    private final CoverageMode options=preview.mode;
    private final CoverageIntent intent=new CoverageIntent();
    final TurretPanel turrets=new TurretPanel();
    private boolean filled;
    private int opacity=50;
    private Team team;
    private Page page=Page.SPEED;
    private CoverageTabs tabs;
    private Table buttons;
    private long nextTabs;
    private boolean heal,folded,ranges=true,labels=true;
    private long next;
    private Building hover;
    private String legend="",summary="",detail="";

    boolean active(){return team!=null;}
    void close(){
        intent.close();team=null;next=0;hover=null;visible.clear();map.clear();preview.clear();numbers.clear();
        legend=summary=detail="";
    }
    void input(){
        if(player==null||!state.isGame()||Core.scene.hasDialog()||Core.scene.hasKeyboard()||ui.chatfrag.shown()
            ||ui.consolefrag!=null&&ui.consolefrag.shown())return;
        var in=control.input;
        intent.command(player.team(),in.commandMode,in.selectedUnits,Time.millis());
        var action=intent.observe(in.block,in.selectPlans,player.unit().plans(),
            Core.scene.hasMouse()?Float.NaN:Core.input.mouseWorldX(),Core.input.mouseWorldY(),Core.settings.getBool("va-auto-coverage",true));
        if(key!=null&&!key.isUnset()&&Core.input.keyTap(key)){
            if(active())close();else open(null);
        }else switch(action){
            case SPEED -> open(Page.SPEED);
            case REPAIR -> open(Page.REPAIR);
            case CLOSE -> close();
            case KEEP -> {}
        }
    }
    private void open(Page requested){
        refreshTabs();
        Page target=requested;
        if(requested==null){
            var in=control.input;
            Building pointed=Core.scene.hasMouse()?null:world.buildWorld(Core.input.mouseWorldX(),Core.input.mouseWorldY());
            target=intent.opening(tabs,in.block,in.selectPlans,player.team(),pointed,player.unit());
        }
        if(!tabs.enabled(target)){if(intent.leaveRepair(control.input.block))close();return;}
        team=player.team();mode(target,requested==null);
    }
    private void refreshTabs(){
        nextTabs=Time.millis()+500;
        var fresh=CoverageTabs.current();
        if(fresh.equals(tabs))return;
        tabs=fresh;buttons.clearChildren();
        for(Page target:tabs.order()){
            String label=Lang.en()&&target==Page.REPAIR?"Repair":target.label();
            buttons.button(label,Styles.flatTogglet,()->{if(tabs.enabled(target))mode(target,true);})
                .checked(b->page==target).growX().height(36);
        }
        if(active()&&!tabs.enabled(page))mode(tabs.first(),true);
    }
    boolean turretsShown(){return page==Page.TURRETS&&shown();}
    boolean projectorShown(){return page.projector()&&shown();}
    boolean healing(){return heal;}
    void toggleSupply(){
        if(active()&&page.projector()&&options.canSwitch(heal)){options.enhanced=!options.enhanced;next=0;}
    }
    private String supplyLabel(){
        String materials=heal&&options.silicon?(options.phase?Lang.t("硅 / 相织布","Silicon / phase"):Lang.t("硅","Silicon")):Lang.t("相织布","Phase fabric");
        String binding=toggle==null||toggle.isUnset()?"":" [lightgray][["+toggle.value.key+"][]";
        return (options.enhanced?Lang.t("预计使用","With "):Lang.t("预计不用","Without "))+materials+binding;
    }
    boolean shown(){return active()&&state.isGame()&&player!=null&&team==player.team()&&ui.hudfrag.shown();}
    private String title(){
        return FieldUI.hudTitle(Lang.t("范围效果","Coverage"),heal?Lang.t("治疗","Repair"):page.label(),key);
    }
    void install(arc.input.KeyBind binding,arc.input.KeyBind supplyKey){
        key=binding;toggle=supplyKey;
        filled=Core.settings.getBool("va-coverage-fill",false);
        opacity=arc.math.Mathf.clamp(Core.settings.getInt("va-coverage-opacity",50),0,100);
        Events.on(WorldLoadBeginEvent.class,e->reset());Events.on(ResetEvent.class,e->reset());
        Events.run(Trigger.drawOver,()->{
            if(!active())return;
            if(player==null||team!=player.team()||!state.isGame()){close();return;}
            if(shown())try{draw();}catch(RuntimeException|LinkageError err){
                close();Log.err("Viola: coverage switched off",err);
            }
        });
        Table root=new Table();root.setFillParent(true);root.left();root.touchable=Touchable.childrenOnly;
        root.visible(this::shown);ui.hudGroup.addChild(root);
        root.table(Styles.black8,p->{
            p.margin(9);
            p.table(t->{
                t.label(this::title).growX().wrap().left();
                t.button("±",()->folded=!folded).size(36);
                t.button("×",this::close).size(36).padLeft(4);
            }).growX().row();
            p.collapser(body->{
                body.defaults().growX().padTop(5);
                body.add(buttons=new Table()).row();
                body.collapser(turrets::add,false,()->page==Page.TURRETS).row();
                body.collapser(t->{
                    t.check(Lang.t("范围线","Ranges"),ranges,v->ranges=v).growX();
                    t.check("",labels,v->labels=v).growX().update(b->b.setText(heal?Lang.t("每秒恢复 %","Repair %/s"):Lang.t("倍率数字","Multipliers")));
                },false,()->page.projector()).row();
                body.collapser(t->t.button("",this::toggleSupply).update(b->b.setText(supplyLabel())).growX().height(34),
                    false,()->page.projector()&&options.canSwitch(heal)).row();
                body.collapser(t->{
                    t.check(Lang.t("填充范围","Fill areas"),filled,v->{filled=v;Core.settings.put("va-coverage-fill",v);}).left();
                    t.slider(0,100,1,opacity,v->{opacity=(int)v;Core.settings.put("va-coverage-opacity",opacity);}).growX().padLeft(6);
                    t.label(()->opacity+"%").width(58).right();
                },false,()->page!=Page.TURRETS).row();
                body.label(()->summary).width(318).wrap().left().row();
                body.collapser(grid->{
                    for(int row=0;row<2;row++){
                        for(int col=0;col<2;col++){
                            int r=row,c=col;
                            var tier=grid.label(()->tiers[r][c]).color(colors[2*r+c]).left().padRight(c==0?12:0);
                            if(Lang.en())tier.width(153).wrap();
                        }
                        grid.row();
                    }
                    grid.left();
                },false,()->page==Page.SPEED).row();
                body.label(()->legend).wrap().width(318).left().row();
                body.collapser(t->{
                    t.image().color(Color.gray).height(1).growX().row();
                    t.label(()->detail).width(318).wrap().minHeight(88).left();
                },false,()->page.projector()).row();
            },false,()->!folded).growX();
        }).minWidth(338).padLeft(8);
    }
    private void reset(){close();options.reset();intent.reset();turrets.reset();}
    private void mode(Page target,boolean manual){
        intent.opened(target,manual);page=target;heal=page==Page.REPAIR;
        numbers.clear();next=0;legend=summary=detail="";
        if(!page.projector()){
            map.clear();preview.clear();visible.clear();hover=null;
            if(page==Page.RADAR)legend=radarLegend();
        }
    }
    static String radarLegend(){
        return Brief.text(Lang.t("最大探测范围","Maximum radar range"),
            Lang.t("实线为已建雷达的最大范围，虚线为规划范围。","Solid circles show maximum range for built radars. Dashed circles show plans."));
    }
    static String percent(float value){return Strings.autoFixed(Math.round(value*100)/100f,2)+"%";}
    private static String tint(Color c,String text){return "[#"+c+"]"+text+"[]";}
    private static String mult(float f){return "×"+Strings.autoFixed(f,3);}
    static String[][] speedLegend(CoverageMap map,boolean unlocked){
        String basic=Brief.text(Lang.t("小超 ","Basic "),Lang.t("超速投影 ","Overdrive Projector "));
        String phase=Brief.text(Lang.t("布超 ","Phase "),Lang.t("超速投影（相织布） ","Projector with phase fabric "));
        String dome=Brief.text(Lang.t("大超 ","Dome "),Lang.t("超速穹顶 ","Overdrive Dome "));
        return new String[][]{{Lang.t("未加速","Unboosted"),basic+mult(map.normal)},
            {unlocked?phase+mult(map.phase):"",dome+mult(map.dome)}};
    }
    static String summary(CoverageMap map,boolean heal){
        String gaps=heal?Brief.text(Lang.t("受损无场 ","Damaged, no repair "),Lang.t("受损未获有效覆盖 ","Damaged without repair coverage ")):
            Lang.t("未加速 ","Unboosted ");
        return Brief.text("",Lang.t("己方 · ","Team · "))+gaps+tint(colors[0],map.gaps+" / "+map.total)
            +(heal||map.pending==0?"":"  "+tint(stopped,Lang.t("待脉冲 ","Pending ")+map.pending));
    }
    private void refresh(){
        map.refresh(team,heal);
        summary=summary(map,heal);
        options.unlocks();
        if(!heal)tiers=speedLegend(map,options.phase);
        legend=legend(map,heal,options.phase);
    }
    static String legend(CoverageMap map,boolean heal,boolean fabric){
        String text;
        if(heal){
            text=tint(colors[0],Brief.text(Lang.t("受损无场","No repair"),Lang.t("受损无有效场","Damaged, no coverage")))+
                "   "+tint(colors[2],Lang.t("受损可治疗","Repairable"))+"\n"+
                tint(colors[1],Lang.t("满血有场","Full, covered"))+"   "+tint(idle,Lang.t("满血无场","Full, uncovered"))+
                Brief.text(Lang.t("\n受损后每秒恢复：白字当前，彩字和闪动为预计。","\nRepair per second if damaged: white now, colored and pulsing for projections."),
                    Lang.t("\n受损时每秒恢复的生命上限百分比。白字是当前能力，彩字和闪动表示建成、供足且解除抑制后的预计效果。",
                        "\nPercent of max health repaired per second if damaged. White shows current capacity. Color and pulsing predict full supply after construction and suppression ends."))+
                Brief.text(Lang.t("\n白框：近 1 秒受治疗","\nWhite outline: repaired in last second"),
                    Lang.t("\n白框：近 1 秒有治疗记录","\nWhite outline: received repairs in the last second"));
        }else{
            text=Brief.text(Lang.t("白字是实际倍率，闪动色块是预计覆盖。\n白框表示余效或其他加速。",
                    "White numbers show actual speed. Pulsing shows projected coverage.\nWhite outline: lingering or other boost."),
                Lang.t("白字显示实际倍率。闪动色块和彩字表示建成并供足材料后的预计效果。\n白框表示余效或其他来源的加速。",
                    "White numbers show measured speed. Pulsing tiles and colored text predict full supply after construction.\nWhite outline: lingering boost or another source."));
            if(map.high!=0)text+=Lang.t("\n其他倍率  ","\nOther boosts  ")+(map.low==map.high?tint(colors[6],mult(map.low)):
                tint(colors[4],mult(map.low))+" → "+tint(colors[8],mult(map.high)));
        }
        return text+Lang.t("\n菱形：","\nDiamonds: ")+tint(colors[2],Lang.t("运行","On"))+"  "+tint(stopped,Lang.t("停机","Off"))+
            "  "+tint(colors[0],Lang.t("断电","No power"))+(fabric?"  "+tint(colors[3],Lang.t("金点缺布","Gold dot: no phase fabric")):"");
    }
    static String hint(){
        return Brief.text(Lang.t("[lightgray]指向建筑……[]","[lightgray]Hover over a building…[]"),
            Lang.t("[lightgray]指向己方建筑看状态，指向投影器看供给和范围[]","[lightgray]Hover over a friendly building for status or a projector for supply and range.[]"));
    }
    private String inspect(Building b){
        if(b==null||heal&&!CoverageMap.eligible(b,true)){
            if(heal&&!Core.scene.hasMouse())for(var entry:preview.ghostRates){
                Block block=preview.targets.get(entry.key,preview.plans.get(entry.key));
                float half=block.size*tilesize/2f;
                if(Math.abs(Core.input.mouseWorldX()-CoveragePreview.x(entry.key,block))<=half&&Math.abs(Core.input.mouseWorldY()-CoveragePreview.y(entry.key,block))<=half)
                    return Strings.stripColors(block.localizedName).replace("[","[[")+tint(colors[1],Lang.t("\n预计每秒恢复 ","\nProjected repair per second ")+percent(entry.value));
            }
            return hint();
        }
        String text=Strings.stripColors(b.block.localizedName).replace("[","[[");
        Source source=map.sources.get(b),hit=map.best.get(b);
        if(heal){
            text+="  "+Math.round(b.healthf()*100)+"%"+(b.isHealSuppressed()?Lang.t(" · 受抑制"," · Suppressed"):!b.damaged()?Lang.t(" · 满血"," · Full health"):map.healing(b)?Lang.t(" · 可治疗"," · Repairable"):Lang.t(" · 无有效场"," · No coverage"));
            if(b.wasRecentlyHealed(60))text+=Lang.t(" · 近期治疗"," · Recently repaired");
            if(CoverageMap.eligible(b,true)){
                text+=Lang.t("\n每秒恢复 ","\nRepair per second ")+percent(map.repair(b));
                if(preview.improvesRepair(b))text+=tint(repairColor(b.damaged()),Lang.t(" · 预计 "," · Projected ")+percent(preview.repair(b)));
            }
        }else if(CoverageMap.eligible(b,false)){
            text+=Lang.t("  实际 ","  Actual ")+mult(b.timeScale())+(map.residual(b)?Brief.text(Lang.t(" · 余效或其他"," · Lingering or other"),Lang.t(" · 余效或其他来源"," · Lingering boost or another source")):"");
            if(map.waiting(b))text+=Brief.text(Lang.t(" · 待脉冲"," · Awaiting pulse"),Lang.t(" · 有场待脉冲"," · In range, awaiting pulse"));
            else if(hit!=null&&hit.running()&&hit.boost()>b.timeScale()+.001f)text+=Brief.text(Lang.t("\n尚未达到场倍率","\nBelow field boost"),Lang.t("\n当前场更强 · 尚未达到","\nCurrent boost is below the field's strength"));
            if(preview.hits.containsKey(b)){
                float speed=preview.predicted(b);
                text+="\n"+tint(speedColor(map,speed),Lang.t("预计 ","Projected ")+mult(speed)+(preview.improves(b)?"":Lang.t(" · 无提升"," · No gain")));
            }
        }else if(source==null)return text+Lang.t("\n不可超速","\nCannot be boosted");
        Source s=source!=null?source:hit;
        if(s==null)return text+Brief.text(Lang.t("\n当前无覆盖","\nNo live coverage"),Lang.t("\n当前没有投影器覆盖这里","\nNo projector currently reaches this building"));
        if(source==null)text+="\n"+Strings.stripColors(s.owner().block.localizedName).replace("[","[[");
        text+="\n"+s.status(options.phase)+Lang.t(" · 效能 "," · Efficiency ")+Math.round(s.owner().efficiency*100)+"%";
        text+="\n"+(s.square()?Lang.t("预计边长 ","Projected side "):Lang.t("预计半径 ","Projected radius "))+Strings.autoFixed(options.radius(s.owner().block)*(s.square()?2:1)/tilesize,2)+Lang.t(" 格"," tiles");
        if(!heal&&s.running())text+=Brief.text(Lang.t(" · 脉冲 "," · Pulse "),Lang.t(" · 当前脉冲 "," · Current pulse "))+mult(s.boost());
        return text;
    }
    private void draw(){
        if(Time.millis()>=nextTabs){refreshTabs();if(!active())return;}
        if(page==Page.TURRETS)return; // Threats owns the shared scan and paints the chosen layers.
        if(page==Page.RADAR){drawRadar();return;}
        long now=System.nanoTime()/1_000_000L;
        boolean due=now>=next;
        var tree=team.data().buildingTree;if(tree==null)return;
        Core.camera.bounds(view);visible.clear();tree.intersect(view,visible);
        if(due){refresh();next=now+250;}else map.local(team,heal,view);
        preview.collect(team,view,heal);
        hover=Core.scene.hasMouse()?null:world.buildWorld(Core.input.mouseWorldX(),Core.input.mouseWorldY());
        if(hover!=null&&hover.team!=team)hover=null;
        detail=inspect(hover);
        float z=Draw.z(),stroke=Lines.getStroke();saved.set(Draw.getColor());mix.set(Draw.getMixColor());
        try{
            Draw.mixcol();Draw.z(InfoLayer.base()+.12f);
            Draw.color(Color.black,.45f);Fill.rect(view.x+view.width/2,view.y+view.height/2,view.width,view.height);
            if(filled&&opacity>0){
                for(var s:map.sources.values())area(s.owner().block,s.owner().x,s.owner().y,true,false,false);
                for(var plan:preview.plans)area(plan.value,CoveragePreview.x(plan.key,plan.value),CoveragePreview.y(plan.key,plan.value),true,false,true);
            }
            Lines.stroke(.55f);
            float alpha=previewAlpha(now);
            for(int i=0;i<visible.size;i++){
                Building b=visible.get(i);if(b.team!=team||!CoverageMap.eligible(b,heal))continue;
                float half=b.block.size*tilesize/2f-.45f;
                if(heal)repairFill(map,preview,b,alpha,fill);
                else speedFill(map,preview,b,alpha,fill);
                Draw.color(fill);
                Fill.square(b.x,b.y,half);
                if(heal?b.wasRecentlyHealed(60):map.residual(b)){
                    Draw.color(Color.white);Lines.square(b.x,b.y,half);
                }
            }
            for(var target:preview.targets){
                Block b=target.value;
                Draw.color(heal?(preview.ghostRates.get(target.key,0)>0?colors[1]:idle):speedColor(map,preview.predicted(target.key,b)),alpha);
                Fill.square(CoveragePreview.x(target.key,b),CoveragePreview.y(target.key,b),b.size*tilesize/2f-.45f);
            }
            for(var plan:preview.plans){
                var b=plan.value;float x=CoveragePreview.x(plan.key,b),y=CoveragePreview.y(plan.key,b);
                Draw.color(areaColor(b),alpha);Fill.square(x,y,b.size*tilesize/2f-.45f);
                if(ranges||filled)area(b,x,y,false,false,true);
            }
            Source focus=map.sources.get(hover);if(focus==null)focus=map.best.get(hover);
            for(var s:map.sources.values())drawSource(s,s==focus);
            if(hover!=null){Draw.color(Color.white);Lines.stroke(1);Lines.square(hover.x,hover.y,hover.block.size*tilesize/2f);}
            if(labels)drawNumbers();
        }finally{Lines.stroke(stroke);Draw.color(saved);Draw.mixcol(mix,mix.a);Draw.z(z);}
    }
    private void drawRadar(){
        Core.camera.bounds(view);
        preview.collectRadar(team,view);
        float z=Draw.z(),stroke=Lines.getStroke();saved.set(Draw.getColor());mix.set(Draw.getMixColor());
        try{
            Draw.mixcol();Draw.z(InfoLayer.base()+.12f);
            // Use the team index, including sources outside the camera whose circles cross it.
            for(int pass=filled&&opacity>0?0:1;pass<=1;pass++){
                for(var group:team.data().buildingTypes)if(group.key instanceof Radar){
                    for(var b:group.value)if(b.team==team)area(b.block,b.x,b.y,pass==0,false,false);
                }
                for(var plan:preview.plans)area(plan.value,CoveragePreview.x(plan.key,plan.value),
                    CoveragePreview.y(plan.key,plan.value),pass==0,false,true);
            }
        }finally{Lines.stroke(stroke);Draw.color(saved);Draw.mixcol(mix,mix.a);Draw.z(z);}
    }
    private Color areaColor(Block b){
        if(b instanceof Radar)return mindustry.graphics.Pal.accent;
        if(b instanceof OverdriveProjector p)return speedColor(map,options.speed(p));
        return b instanceof MendProjector p?(options.boost(p)?p.phaseColor:p.baseColor):colors[2];
    }
    private void area(Block b,float x,float y,boolean background,boolean focus,boolean planned){
        float r=options.radius(b);
        if(!view.overlaps(x-r,y-r,2*r,2*r))return;
        boolean square=b instanceof RegenProjector;
        if(background){
            Draw.color(areaColor(b),opacity/100f);
            if(square)Fill.square(x,y,r);else Fill.circle(x,y,r);
        }else{
            Draw.color(focus?Color.white:areaColor(b),focus||planned?1f:.78f);Lines.stroke(focus||planned?1.1f:.55f);
            if(square)Lines.square(x,y,r);else if(planned)Lines.dashCircle(x,y,r);else Lines.circle(x,y,r);
        }
    }
    private void drawSource(Source s,boolean focus){
        Building b=s.owner();float half=b.block.size*tilesize/2f;
        Color c=s.running()?colors[2]:s.unpowered()?colors[0]:stopped;
        if(ranges||filled||focus)area(b.block,b.x,b.y,false,focus,false);
        if(!view.overlaps(b.x-half,b.y-half,half*2,half*2))return;
        Draw.color(Color.black,.85f);Fill.square(b.x,b.y,half*.67f,45);
        Draw.color(c);Fill.square(b.x,b.y,half*.49f,45);
        if(options.phase&&s.noFabric()){Draw.color(colors[3]);Fill.circle(b.x+half*.7f,b.y+half*.7f,2.1f);}
    }
    private String number(float scale){
        int key=Math.round(scale*1000);String text=numbers.get(key);
        if(text==null){text=heal?percent(key/1000f):mult(key/1000f);numbers.put(key,text);}
        return text;
    }
    private boolean drawLabel(Font font,float px,float x,float y,float w,String text,String future,Color color){
        boolean pair=!text.isEmpty()&&!future.isEmpty();
        float cap=Math.min(3.8f,(w-1)/Math.max(text.length(),future.length()));
        if(pair)cap=Math.min(cap,(w-2)/3);
        if(cap*px<6)return false;
        font.getData().setScale(cap*font.getScaleY()/font.getCapHeight());
        if(!text.isEmpty())font.draw(text,x,y+(pair?1.3f:.5f)*cap,Align.center);
        if(!future.isEmpty()){
            font.setColor(color);font.draw(future,x,y+(pair?-.3f:.5f)*cap,Align.center);font.setColor(Color.white);
        }
        return true;
    }
    private void drawNumbers(){
        Font font=Fonts.outline;float sx=font.getScaleX(),sy=font.getScaleY();
        boolean integer=font.usesIntegerPositions();ink.set(font.getColor());
        try{
            font.setUseIntegerPositions(false);font.setColor(Color.white);Draw.color();
            float px=Core.graphics.getWidth()/view.width;
            if(numbers.size>1024)numbers.clear();
            int count=0;
            for(int i=0;i<visible.size&&count<600;i++){
                Building b=visible.get(i);float w=b.block.size*tilesize;
                if(b.team!=team||!CoverageMap.eligible(b,heal)||w*px<32)continue;
                boolean gain=heal?preview.improvesRepair(b):preview.improves(b);
                float actual=heal?map.repair(b):b.timeScale();
                if(!gain&&actual==(heal?0:1))continue;
                float future=heal?preview.repair(b):preview.predicted(b);
                Color color=heal?repairColor(b.damaged()):speedColor(map,future);
                if(drawLabel(font,px,b.x,b.y,w,number(actual),gain?number(future):"",color))count++;
            }
            if(heal)for(var entry:preview.ghostRates){
                if(count>=600)break;
                Block b=preview.targets.get(entry.key,preview.plans.get(entry.key));float w=b.size*tilesize;
                if(entry.value<=0||w*px<32)continue;
                if(drawLabel(font,px,CoveragePreview.x(entry.key,b),CoveragePreview.y(entry.key,b),w,"",number(entry.value),colors[1]))count++;
            }
        }finally{font.getData().setScale(sx,sy);font.setColor(ink);font.setUseIntegerPositions(integer);}
    }
}
