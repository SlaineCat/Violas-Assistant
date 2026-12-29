package viola;

import arc.Core;
import arc.graphics.Color;
import arc.math.Mathf;
import arc.scene.event.Touchable;
import arc.scene.ui.layout.*;
import arc.struct.ObjectMap;
import arc.util.Scaling;
import arc.util.Strings;
import java.util.*;
import mindustry.content.Blocks;
import mindustry.ctype.UnlockableContent;
import mindustry.ui.Styles;
import mindustry.world.Block;
import mindustry.world.blocks.defense.turrets.*;
import static viola.Lang.t;

/** Map-local type selection. Only the turret-specific fill preferences survive a map change. */
final class TurretPanel {
    enum Filter {
        FOLLOW,GROUND,AIR,ALL;
        String label(){return switch(this){
            case FOLLOW -> t("随队","Squad");case GROUND -> t("对地","Ground");
            case AIR -> t("对空","Air");case ALL -> t("全部","All");
        };}
    }
    static final String fillKey="va-turret-fill",alphaKey="va-turret-opacity";
    static final int initial=18;
    private static final Color gold=Color.valueOf("ffd37f"),aqua=Color.valueOf("80ddfa"),red=Color.valueOf("ff8579");
    private static final Color amber=Color.valueOf("ffb665"),sky=Color.valueOf("69caff"),mint=Color.valueOf("71ffac");
    private final List<TurretKind> types=new ArrayList<>();
    private final Map<TurretKind,Color> colors=new HashMap<>();
    private final Set<TurretKind> exceptions=new HashSet<>();
    private boolean selectedByDefault=true,hasSquad,dirty=true;
    private Table list;
    Filter mode=Filter.FOLLOW;
    int revision;

    void reset(){
        types.clear();colors.clear();mode=Filter.FOLLOW;hasSquad=false;dirty=true;all(true);
    }
    private static Color base(Block b){
        if(b==Blocks.foreshadow)return gold;
        if(b==Blocks.spectre)return aqua;
        if(b==Blocks.meltdown)return red;
        // These three Erekir turrets otherwise all land in yellow-green.
        if(b==Blocks.smite)return amber;
        if(b==Blocks.titan)return sky;
        if(b==Blocks.breach)return mint;
        // Arc's fromHsv leaves alpha unchanged. A new Color starts transparent.
        return new Color().fromHsv((b.id*137.508f)%360f,.52f,1f).a(1f);
    }
    private static boolean empty(TurretKind k){
        return k.ammo()==null&&(k.block() instanceof ItemTurret||k.block() instanceof LiquidTurret
            ||k.block() instanceof ContinuousLiquidTurret||k.block() instanceof PayloadAmmoTurret);
    }
    static Color tint(TurretKind kind){
        if(empty(kind))return Color.lightGray;
        Block b=kind.block();
        Color color=base(b);
        if(kind.ammo()==null)return color;
        // Rank in the block's full ammo definition keeps colors stable when a variant disappears.
        ObjectMap<? extends UnlockableContent,?> options;
        if(b instanceof ItemTurret t)options=t.ammoTypes;
        else if(b instanceof LiquidTurret t)options=t.ammoTypes;
        else if(b instanceof ContinuousLiquidTurret t)options=t.ammoTypes;
        else if(b instanceof PayloadAmmoTurret t)options=t.ammoTypes;
        else return color;
        int rank=0;
        for(var other:new ObjectMap.Keys<>(options))if(other.id<kind.ammo().id)rank++;
        return rank==0?color:new Color().fromHsv((color.hue()+rank*101f)%360,.52f,1f).a(1f);
    }
    boolean enabled(TurretKind b){return selectedByDefault!=exceptions.contains(b);}
    void enable(TurretKind b,boolean on){
        if(enabled(b)==on)return;
        if(on==selectedByDefault)exceptions.remove(b);else exceptions.add(b);
        revision++;
    }
    void all(boolean on){selectedByDefault=on;exceptions.clear();revision++;}
    void only(TurretKind b){all(false);enable(b,true);}
    List<TurretKind> types(){return types;}
    Color color(TurretKind type){return colors.get(type);}
    private Color distinct(TurretKind type){
        Color preferred=tint(type),best=preferred;
        if(empty(type))return preferred;
        float distance=-1;
        // Keep the preferred color unless it would be hard to distinguish on this map.
        for(int i=0;i<24;i++){
            Color candidate=i==0?preferred:new Color().fromHsv((preferred.hue()+i*137.508f)%360f,
                i%2==0?.42f:.68f,1f).a(1f);
            float nearest=Float.MAX_VALUE;
            for(var used:colors.values()){
                float r=used.r-candidate.r,g=used.g-candidate.g,b=used.b-candidate.b;
                nearest=Math.min(nearest,r*r+g*g+b*b);
            }
            if(nearest>distance){distance=nearest;best=candidate;}
            if(distance>=.05f)break;
        }
        return best;
    }
    void catalog(Collection<TurretKind> current,boolean squad){
        hasSquad=squad;
        if(types.size()==current.size()&&current.containsAll(types))return;
        types.clear();types.addAll(current);
        // Use the database's fixed content order, independent of this team's build bans.
        types.sort(Comparator.comparingInt((TurretKind k)->k.block().id).reversed()
            .thenComparingInt(k->k.ammo()==null?Integer.MAX_VALUE:k.ammo().id));
        colors.keySet().retainAll(current);
        for(var type:types)colors.computeIfAbsent(type,this::distinct);
        dirty=true;
    }
    private int alpha(){return Mathf.clamp(Core.settings.getInt(alphaKey,initial),0,100);}
    float opacity(){return Core.settings.getBool(fillKey,true)?alpha()/100f:0;}
    void add(Table body){
        body.defaults().growX().padTop(4);
        body.table(row->{
            for(var filter:Filter.values())row.button(filter.label(),Styles.flatTogglet,()->{mode=filter;revision++;})
                .height(36).growX().checked(b->mode==filter);
        }).row();
        body.collapser(row->row.add(Brief.text(t("未选部队，显示全部。","No squad: showing all."),
            t("未选部队，显示全部目标类型。","No squad selected. Showing all target types.")))
            .width(316).wrap().color(Color.lightGray).left(),false,()->mode==Filter.FOLLOW&&!hasSquad).row();
        body.table(row->{
            row.add(t("炮塔类型","Turret types")).left().growX();
            row.button(t("全选","All"),Styles.flatBordert,()->all(true)).height(34).padRight(3);
            row.button(t("清空","Clear"),Styles.flatBordert,()->all(false)).height(34);
        }).row();
        list=new Table();list.top().left();dirty=true;
        var pane=body.pane(list).scrollX(false).width(318).maxHeight(224);
        pane.get().setFadeScrollBars(false);pane.get().setOverscroll(false,false);
        pane.update(p->{
            if(dirty)rebuild();
            float height=Mathf.clamp(Core.scene.getHeight()/Scl.scl()-256,58,224);
            if(Math.abs(pane.maxHeight()-height*Scl.scl())>.5f){pane.maxHeight(height);body.invalidateHierarchy();}
        }).row();
        body.table(row->{
            var check=row.check(t("填充范围","Fill areas"),Core.settings.getBool(fillKey,true),v->Core.settings.put(fillKey,v)).left().get();
            check.setProgrammaticChangeEvents(false);check.update(()->check.setChecked(Core.settings.getBool(fillKey,true)));
            row.slider(0,100,1,alpha(),v->Core.settings.put(alphaKey,(int)v)).growX().padLeft(6)
                .update(s->{if(!s.isDragging()&&s.getValue()!=alpha())s.setValue(alpha());});
            row.label(()->alpha()+"%").width(58).right();
        }).row();
    }
    private static String title(TurretKind type){
        String text=type.block().localizedName;
        if(empty(type))text+=t("（无弹）"," (Empty)");
        else if(type.ammo()!=null)text+=Lang.en()?" ("+type.ammo().localizedName+")":"（"+type.ammo().localizedName+"）";
        return Strings.stripColors(text).replace("[","[[");
    }
    private static void icon(Table row,UnlockableContent content,int size){
        row.image(content.uiIcon==null?Core.atlas.white():content.uiIcon).size(size).scaling(Scaling.fit).padRight(4);
    }
    private void rebuild(){
        dirty=false;list.clearChildren();
        if(types.isEmpty())list.add(t("没有敌方炮塔","No enemy turrets")).color(Color.lightGray).pad(8).row();
        for(var type:types){
            Color color=color(type);
            list.table(row->{
                var check=row.check("",enabled(type),v->enable(type,v)).width(34).height(36).get();
                check.setProgrammaticChangeEvents(false);check.update(()->check.setChecked(enabled(type)));
                // Give names a wrapping cell. The icons and text toggle the same checkbox.
                row.table(info->{
                    info.image(Core.atlas.white()).color(color).size(4,24).padRight(5);
                    icon(info,type.block(),26);
                    if(type.ammo()!=null)icon(info,type.ammo(),20);
                    info.add(title(type)).color(color).fontScale(.88f).left().growX().minWidth(92).wrap();
                    info.touchable=Touchable.enabled;
                    info.clicked(check::fireClick);
                }).growX().minHeight(36).padRight(4);
                row.button(t("只看","Only"),Styles.flatBordert,()->only(type)).height(32).minWidth(64);
            }).growX().row();
        }
        list.invalidateHierarchy();
    }
}
