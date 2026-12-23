package viola;

import arc.Core;
import arc.graphics.Color;
import arc.scene.event.Touchable;
import arc.scene.style.TextureRegionDrawable;
import arc.scene.ui.layout.Table;
import java.util.*;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import mindustry.ctype.UnlockableContent;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.BaseDialog;
import static mindustry.Vars.*;
import static viola.FieldState.fmt;

final class FieldUI {
    private FieldState s;
    private boolean folded;
    private String name(){return s.resource==null?Lang.t("电力","Power"):MapName.format(MapName.raw(s.resource),1);}
    private String colored(Color c,String text){return "[#"+c+"]"+text+"[]";}
    static String hudTitle(String title,String mode,arc.input.KeyBind key){
        return "[accent]"+title+"[] · "+mode+"  [lightgray]"+(key==null||key.isUnset()?Lang.t("未绑定","Unbound"):key.value.key)+"[]";
    }
    void setup(FieldState s){
        this.s=s;
        Table root=new Table();root.setFillParent(true);root.left();root.touchable=Touchable.childrenOnly;
        root.visible(()->s.active&&state.isGame()&&ui.hudfrag.shown());ui.hudGroup.addChild(root);
        root.table(Styles.black8,t->{
            t.margin(8);
            t.table(header->{
                header.label(()->hudTitle(Lang.t("资源流场","Flow"),name(),s.openKey())).width(238).wrap().left();
                header.button("±",()->folded=!folded).size(36);
                header.button("×",s::toggle).size(36).padLeft(4);
            }).growX().row();
            t.collapser(body->{
                body.defaults().growX().padTop(4);
                String choose=Lang.t("选择资源 / 搜索","Choose or search resources");
                body.button(choose,this::choose).update(b->b.setText(Brief.text(Lang.t("选择资源","Choose resource"),choose))).height(34).row();
                choices(body,new String[]{Lang.t("双层","Both"),Lang.t("产出","Out"),Lang.t("消耗","In"),Lang.t("净值","Net")},()->s.mode,i->s.mode=i);
                choices(body,new String[]{Lang.t("实际","Actual"),Lang.t("预计","Expected"),Lang.t("缺口","Gap")},()->s.metric,i->s.metric=i);
                body.table(r->{
                    r.button(Lang.t("产出色","Output color"),()->pick(s.positive)).growX().height(32).update(b->b.getLabel().setColor(s.positive));
                    r.button(Lang.t("消耗色","Input color"),()->pick(s.negative)).growX().height(32).update(b->b.getLabel().setColor(s.negative));
                }).row();
                slider(body,Lang.t("半径","Radius"),32,()->s.radius,v->s.radius=v);
                slider(body,Lang.t("暗化","Dim"),100,()->s.shade,v->s.shade=v);
                slider(body,Lang.t("填充","Fill"),100,()->s.opacity,v->s.opacity=v);
                body.table(r->{
                    r.defaults().growX().left().height(32);
                    r.check(Lang.t("热力填充","Heatmap"),s.fill,v->{s.fill=v;s.changed();});
                    r.check(Lang.t("等高线","Contours"),s.contours,v->{s.contours=v;s.changed();}).row();
                    r.check(Lang.t("计入规划","Include plans"),s.plans,v->{s.plans=v;s.changed();}).disabled(b->s.metric==0||s.filtered());
                    r.check(Lang.t("集群框","Clusters"),s.showPanels,v->{s.showPanels=v;s.changed();}).row();
                    r.check(Lang.t("附近统计","Local stats"),s.hover,v->{s.hover=v;s.changed();});
                    r.button(Lang.t("全电网","All grids"),s::clearNetwork).disabled(b->!s.filtered());
                }).row();
                body.collapser(t2->t2.left().label(()->s.resource==null?"[accent]"+s.networkLabel+"[]"+
                    Brief.text(Lang.t("  筛选 ","  Filter: "),Lang.t("  指向电力建筑按 ","  Hover over a power building and press "))+s.networkKey():
                    Lang.t("己方产耗 · ","Team rates · ")+name()).width(314).wrap().left(),
                    false,()->s.resource==null||!Brief.on()).left().row();
                body.label(()->colored(s.positive,"+ "+fmt(s.produced))+"   "+colored(s.negative,"- "+fmt(s.consumed))+" /s").wrap().left().row();
                body.label(()->(s.metric==2?Lang.t("产耗缺口差 ","Net gap "):Lang.t("净值 ","Net "))+fmt(s.produced-s.consumed)+"/s").wrap().left().row();
                body.label(()->Lang.t("[lightgray]峰值 ","[lightgray]Peak ")+fmt(s.peak)+Lang.t("/s/格","/s/tile")+
                    (s.contours||!Brief.on()?"  ·  4/16/36/64%":"")+"[]").wrap().left().row();
                body.collapser(t2->t2.left().label(()->s.hover?s.nearby:"").width(314).wrap().minHeight(90).left(),false,()->s.hover||!Brief.on()).left().row();
            },false,()->!folded).growX();
        }).width(330).padLeft(8);
    }
    private void pick(Color c){ui.picker.show(c.cpy(),false,col->{c.set(col);s.changed();});}
    private void slider(Table body,String title,int max,IntSupplier get,IntConsumer set){
        body.table(r->{
            r.label(()->{
                int value=get.getAsInt();
                return title+"  "+value+(max==100?"%":Lang.t(" 格",value==1?" tile":" tiles"));
            }).width(Lang.en()?148:116).left();
            r.slider(0,max,1,get.getAsInt(),v->{set.accept((int)v);s.changed();}).growX();
        }).row();
    }
    private void choices(Table body,String[] words,IntSupplier get,IntConsumer set){
        body.table(r->{for(int i=0;i<words.length;i++){
            int j=i;r.button(words[i],Styles.flatTogglet,()->{set.accept(j);s.changed();}).growX().height(34).checked(b->get.getAsInt()==j);
        }}).row();
    }
    private void choose(){
        BaseDialog d=new BaseDialog(Brief.text(Lang.t("选择资源","Choose resource"),Lang.t("资源流场 · 选择资源","Resource flow · Choose resource")));Table list=new Table();
        d.cont.field("",q->populate(d,list,q)).width(420).height(44).row();
        d.cont.pane(list).width(460).maxHeight(420).row();d.addCloseButton();populate(d,list,"");d.show();
    }
    private void populate(BaseDialog d,Table list,String query){
        list.clearChildren();list.top().left();String q=query.toLowerCase(Locale.ROOT).trim();
        list.button(Lang.t("[accent]电力[]","[accent]Power[]"),()->{s.resource=null;s.changed();d.hide();}).colspan(2).growX().height(42).row();
        List<UnlockableContent> resources=new ArrayList<>();
        for(var i:content.items())resources.add(i);for(var l:content.liquids())resources.add(l);
        int index=0;
        for(var item:resources){
            if(!(item.name+" "+item.localizedName).toLowerCase(Locale.ROOT).contains(q))continue;
            list.button(MapName.format(MapName.raw(item),1),new TextureRegionDrawable(item.uiIcon),24,()->{s.resource=item;s.changed();d.hide();}).width(208).height(42).ellipsis(true);
            if(++index%2==0)list.row();
        }
    }
}
