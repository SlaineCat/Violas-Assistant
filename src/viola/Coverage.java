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
import mindustry.graphics.Layer;
import mindustry.ui.Fonts;
import mindustry.ui.Styles;
import viola.CoverageMap.Source;
import static mindustry.Vars.*;

/** Independent HUD layer; the host arbitrates hotkeys with the resource field. */
final class Coverage {
    private static final Color[] colors={Color.valueOf("ff4358"),Color.valueOf("42dbff"),Color.valueOf("64ff96"),
        Color.valueOf("ffda54"),Color.valueOf("8d97ff"),Color.valueOf("af86ff"),Color.valueOf("d178ff"),
        Color.valueOf("f975ee"),Color.valueOf("ff71aa")};
    private static final Color stopped=Color.valueOf("ffa04d"),idle=Color.valueOf("a3b0bf");
    static Color speedColor(CoverageMap map,float speed){return colors[map.tier(speed)];}
    static float previewAlpha(long millis){
        return .68f-.32f*(float)Math.cos((millis%1800)*Math.PI/900);
    }
    static void speedFill(CoverageMap map,CoveragePreview preview,Building b,float alpha,Color out){
        if(preview.plans.size>0&&preview.improves(b)){
            out.set(speedColor(map,preview.predicted(b))).a(alpha);
        }else{
            Color c=map.waiting(b)?stopped:speedColor(map,b.timeScale());
            out.set(c).a(c==colors[0]?.79f:.61f);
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
    private arc.input.KeyBind key;
    private Team team;
    private boolean heal,folded,ranges=true,labels=true;
    private long next;
    private Building hover;
    private String legend="",summary="",detail="";

    boolean active(){return team!=null;}
    void close(){
        team=null;next=0;hover=null;visible.clear();map.clear();preview.clear();numbers.clear();
        legend=summary=detail="";
    }
    void input(){
        if(player==null||!state.isGame()||Core.scene.hasDialog()||Core.scene.hasKeyboard()||ui.chatfrag.shown()
            ||ui.consolefrag!=null&&ui.consolefrag.shown())return;
        if(key!=null&&Core.input.keyTap(key)){
            if(active())close();else team=player.team();
        }
    }
    private boolean shown(){return active()&&state.isGame()&&player!=null&&team==player.team()&&ui.hudfrag.shown();}
    private String title(){
        return FieldUI.hudTitle(Lang.t("范围效果","Coverage"),heal?Lang.t("治疗","Repair"):Lang.t("超速","Overdrive"),key);
    }
    void install(arc.input.KeyBind binding){
        key=binding;
        Events.on(WorldLoadBeginEvent.class,e->close());Events.on(ResetEvent.class,e->close());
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
                body.table(t->{
                    t.button(Lang.t("超速","Overdrive"),Styles.flatTogglet,()->mode(false)).checked(b->!heal).growX().height(36);
                    t.button(Lang.t("建筑治疗","Repair buildings"),Styles.flatTogglet,()->mode(true)).checked(b->heal).growX().height(36);
                }).row();
                body.table(t->{
                    t.check(Lang.t("范围线","Ranges"),ranges,v->ranges=v).growX();
                    t.check(Lang.t("倍率数字","Multipliers"),labels,v->labels=v).growX().disabled(b->heal);
                }).row();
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
                },false,()->!heal).row();
                body.label(()->legend).wrap().width(318).left().row();
                body.image().color(Color.gray).height(1).row();
                body.label(()->detail).width(318).wrap().minHeight(88).left();
            },false,()->!folded).growX();
        }).minWidth(338).padLeft(8);
    }
    private void mode(boolean healing){heal=healing;next=0;}
    private static String tint(Color c,String text){return "[#"+c+"]"+text+"[]";}
    private static String mult(float f){return "×"+Strings.autoFixed(f,3);}
    static String[][] speedLegend(CoverageMap map){
        String basic=Brief.text(Lang.t("小超 ","Basic "),Lang.t("超速投影 ","Overdrive Projector "));
        String phase=Brief.text(Lang.t("布超 ","Phase "),Lang.t("超速投影（相织布） ","Projector with phase fabric "));
        String dome=Brief.text(Lang.t("大超 ","Dome "),Lang.t("超速穹顶 ","Overdrive Dome "));
        return new String[][]{{Lang.t("未加速","Unboosted"),basic+mult(map.normal)},
            {phase+mult(map.phase),dome+mult(map.dome)}};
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
        if(!heal)tiers=speedLegend(map);
        legend=legend(map,heal);
    }
    static String legend(CoverageMap map,boolean heal){
        String text;
        if(heal){
            text=tint(colors[0],Brief.text(Lang.t("受损无场","No repair"),Lang.t("受损无有效场","Damaged, no coverage")))+
                "   "+tint(colors[2],Lang.t("受损可治疗","Repairable"))+"\n"+
                tint(colors[1],Lang.t("满血有场","Full, covered"))+"   "+tint(idle,Lang.t("满血无场","Full, uncovered"))+
                Brief.text(Lang.t("\n白框：近 1 秒受治疗","\nWhite outline: repaired in last second"),
                    Lang.t("\n白框：近 1 秒有治疗记录","\nWhite outline: received repairs in the last second"));
        }else{
            text=Brief.text(Lang.t("白字实测 · 白框余效或其他加速\n呼吸色块：预计提升（满供无选配）",
                    "White text: actual boost\nWhite outline: lingering or other boost\nPulsing: projected gain at full supply without optional items"),
                Lang.t("白字：实测 · 白框：余效或其他加速\n呼吸色块、彩字：预计提升（满供无选配）",
                    "White text: measured boost\nWhite outline: lingering boost or another source\nPulsing tiles and colored text: projected gain at full supply without optional items"));
            if(map.high!=0)text+=Lang.t("\n其他倍率  ","\nOther boosts  ")+(map.low==map.high?tint(colors[6],mult(map.low)):
                tint(colors[4],mult(map.low))+" → "+tint(colors[8],mult(map.high)));
        }
        return text+Lang.t("\n菱形：","\nDiamonds: ")+tint(colors[2],Lang.t("运行","On"))+"  "+tint(stopped,Lang.t("停机","Off"))+
            "  "+tint(colors[0],Lang.t("断电","No power"))+"  "+tint(colors[3],Lang.t("金点缺布","Gold dot: no phase fabric"));
    }
    static String hint(){
        return Brief.text(Lang.t("[lightgray]指向建筑……[]","[lightgray]Hover over a building…[]"),
            Lang.t("[lightgray]指向己方建筑看状态，指向投影器看供给和范围[]","[lightgray]Hover over a friendly building for status or a projector for supply and range.[]"));
    }
    private String inspect(Building b){
        if(b==null)return hint();
        String text=Strings.stripColors(b.block.localizedName).replace("[","[[");
        Source source=map.sources.get(b),hit=map.best.get(b);
        if(heal){
            text+="  "+Math.round(b.healthf()*100)+"%"+(b.isHealSuppressed()?Lang.t(" · 受抑制"," · Suppressed"):!b.damaged()?Lang.t(" · 满血"," · Full health"):map.healing(b)?Lang.t(" · 可治疗"," · Repairable"):Lang.t(" · 无有效场"," · No coverage"));
            if(b.wasRecentlyHealed(60))text+=Lang.t(" · 近期治疗"," · Recently repaired");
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
        if(s==null)return text+Brief.text(Lang.t("\n无覆盖","\nNo coverage"),Lang.t("\n无对应投影覆盖","\nNo matching projector in range"));
        if(source==null)text+="\n"+Strings.stripColors(s.owner().block.localizedName).replace("[","[[");
        text+="\n"+s.status()+Lang.t(" · 效能 "," · Efficiency ")+Math.round(s.owner().efficiency*100)+"%";
        text+="\n"+(s.square()?Lang.t("边长 ","Side length "):Lang.t("半径 ","Radius "))+Strings.autoFixed(s.radius()*(s.square()?2:1)/tilesize,2)+Lang.t(" 格"," tiles");
        if(!heal&&s.running())text+=Brief.text(Lang.t(" · 脉冲 "," · Pulse "),Lang.t(" · 当前脉冲 "," · Current pulse "))+mult(s.boost());
        return text;
    }
    private void draw(){
        long now=System.nanoTime()/1_000_000L;
        boolean due=now>=next;
        var tree=team.data().buildingTree;if(tree==null)return;
        Core.camera.bounds(view);visible.clear();tree.intersect(view,visible);
        if(due){refresh();next=now+250;}else map.local(team,heal,view);
        if(heal)preview.clear();else preview.collect(team,view);
        hover=Core.scene.hasMouse()?null:world.buildWorld(Core.input.mouseWorldX(),Core.input.mouseWorldY());
        if(hover!=null&&hover.team!=team)hover=null;
        detail=inspect(hover);
        float z=Draw.z(),stroke=Lines.getStroke();saved.set(Draw.getColor());mix.set(Draw.getMixColor());
        try{
            Draw.mixcol();Draw.z(Layer.overlayUI+.12f);
            Draw.color(Color.black,.45f);Fill.rect(view.x+view.width/2,view.y+view.height/2,view.width,view.height);
            Lines.stroke(.55f);
            float alpha=previewAlpha(now);
            for(int i=0;i<visible.size;i++){
                Building b=visible.get(i);if(b.team!=team||!CoverageMap.eligible(b,heal))continue;
                float half=b.block.size*tilesize/2f-.45f;
                if(heal){
                    Color c=b.damaged()?(map.healing(b)?colors[2]:colors[0]):map.best.containsKey(b)?colors[1]:idle;
                    Draw.color(c,c==idle?.16f:c==colors[0]?.79f:.61f);
                }else{
                    speedFill(map,preview,b,alpha,fill);
                    Draw.color(fill);
                }
                Fill.square(b.x,b.y,half);
                if(heal?b.wasRecentlyHealed(60):map.residual(b)){
                    Draw.color(Color.white);Lines.square(b.x,b.y,half);
                }
            }
            if(!heal&&ranges&&preview.plans.size>0){
                Lines.stroke(1.15f);
                for(var plan:preview.plans){
                    var p=plan.value;
                    Draw.color(speedColor(map,p.speedBoost));
                    float x=arc.math.geom.Point2.x(plan.key)*tilesize+p.offset;
                    float y=arc.math.geom.Point2.y(plan.key)*tilesize+p.offset;
                    Lines.dashCircle(x,y,p.range);
                }
            }
            Source focus=map.sources.get(hover);if(focus==null)focus=map.best.get(hover);
            for(var s:map.sources.values())drawSource(s,s==focus);
            if(hover!=null){Draw.color(Color.white);Lines.stroke(1);Lines.square(hover.x,hover.y,hover.block.size*tilesize/2f);}
            if(!heal&&labels)drawNumbers();
        }finally{Lines.stroke(stroke);Draw.color(saved);Draw.mixcol(mix,mix.a);Draw.z(z);}
    }
    private void drawSource(Source s,boolean focus){
        Building b=s.owner();float r=s.radius(),half=b.block.size*tilesize/2f;
        float size=Math.max(half,r);if(!view.overlaps(b.x-size,b.y-size,size*2,size*2))return;
        Color c=s.running()?colors[2]:s.unpowered()?colors[0]:stopped;
        if(ranges||focus){
            Draw.color(focus?Color.white:c,focus?1f:.46f);Lines.stroke(focus?1.1f:.55f);
            if(s.square())Lines.square(b.x,b.y,r);else Lines.circle(b.x,b.y,r);
        }
        Draw.color(Color.black,.85f);Fill.square(b.x,b.y,half*.67f,45);
        Draw.color(c);Fill.square(b.x,b.y,half*.49f,45);
        if(s.noFabric()){Draw.color(colors[3]);Fill.circle(b.x+half*.7f,b.y+half*.7f,2.1f);}
    }
    private String number(float scale){
        int key=Math.round(scale*1000);String text=numbers.get(key);
        if(text==null){text=mult(key/1000f);numbers.put(key,text);}
        return text;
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
                if(b.team!=team||!CoverageMap.eligible(b,false)||w*px<32)continue;
                boolean gain=preview.plans.size>0&&preview.improves(b);
                if(!gain&&b.timeScale()==1)continue;
                float speed=gain?preview.predicted(b):0;
                String text=number(b.timeScale()),future=gain?number(speed):"";
                float cap=Math.min(3.8f,(w-1)/Math.max(text.length(),future.length()));
                if(gain)cap=Math.min(cap,(w-2)/3);
                if(cap*px<6)continue;
                font.getData().setScale(cap*font.getScaleY()/font.getCapHeight());
                font.draw(text,b.x,b.y+(gain?1.3f:.5f)*cap,Align.center);count++;
                if(gain){
                    font.setColor(speedColor(map,speed));font.draw(future,b.x,b.y-.3f*cap,Align.center);font.setColor(Color.white);
                }
            }
        }finally{font.getData().setScale(sx,sy);font.setColor(ink);font.setUseIntegerPositions(integer);}
    }
}
