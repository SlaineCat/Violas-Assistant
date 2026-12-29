package viola;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.*;
import arc.scene.Element;
import mindustry.graphics.Pal;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.SettingsMenuDialog.SettingsTable;
import static mindustry.Vars.*;
import static viola.Lang.t;

/** Local preferences apply only when this desktop is hosting. No client negotiation. */
final class Multiplayer {
    static final String scope="va-host-movement",delivery="va-host-delivery";
    static final int off=0,host=1,team=2;

    // X can report a simulated server on a connected client. Client always wins.
    static boolean authority(){
        return net!=null&&authority(net.active(),net.server(),net.client());
    }
    static boolean authority(boolean online,boolean server,boolean client){return !client&&(!online||server);}
    private static int selected(){
        int value=Core.settings.getInt(scope,host);
        return value>=off&&value<=team?value:host;
    }
    static int movement(){return !authority()?off:net.active()?selected():host;}
    static boolean dispatch(){return authority()&&(!net.active()||Core.settings.getBool(delivery,true));}
    static void defaults(){
        Core.settings.put(scope,host);
        Core.settings.put(delivery,true);
    }

    static String option(int mode){
        return switch(mode){
            case off->t("关闭","Off");
            case team->t("我方全体玩家","Everyone on my team");
            default->t("仅房主指挥","Host commands only");
        };
    }
    static String note(){
        if(!authority())return Brief.text(t("由房主决定。下方为本机开房设置。","The host decides. These are your hosting preferences."),
            t("当前房间由房主决定。下方仅显示你开房时的设置，本机显示功能仍可用。",
              "The host controls this room. These settings apply when you host. Local overlays still work."));
        return Brief.text(t("沿用战斗和外卖开关。配送消耗核心库存，停运后货留在单位上，原程序仍停用。",
              "Uses combat and courier settings. Deliveries use core stock. Stopping leaves cargo on units and original programs inactive."),
            t("开房时沿用战斗中的通行与避让开关。外卖还需启用统筹运输，会消耗本队核心库存。关闭配送后货物留在单位上，原程序仍停用。",
              "Hosted games use your combat settings. Enable courier dispatch to use team core stock. Stopping leaves cargo on units and original programs inactive."));
    }
    static void add(SettingsTable table){
        table.pref(new SettingsTable.Setting("va-multiplayer"){
            @Override public void add(SettingsTable rows){
                rows.add(title).color(Pal.accent).left().padTop(18).padBottom(6).row();
                rows.label(Multiplayer::note).color(Color.lightGray).wrap().width(500).left().row();
                rows.add(t("移动辅助","Movement assistance")).left().padTop(10).row();
                for(int i=off;i<=team;i++)radio(rows,i);
                rows.add(t("外卖平台","Courier Service")).left().padTop(10).row();
                rows.check(t("允许联机配送","Allow multiplayer deliveries"),Core.settings.getBool(delivery,true),
                    on->{if(authority())Core.settings.put(delivery,on);}).disabled(b->!authority()).left().padLeft(16).row();
                rows.check(t("仅房主管理","Host management only"),true,on->{}).disabled(true).left().padLeft(16).row();
                rows.add(Brief.text(t("停运时也仅房主可放置、修改本队外卖处理器。",
                    "Only the host can place or edit team courier processors, even when off."),
                    t("仅房主可在本队放置已接入的处理器、修改程序和连线。停运后仍保留此限制。普通处理器不受影响。",
                    "Only the host can place marked processors or edit their programs and links for this team, even when deliveries are off. Ordinary processors are unaffected.")))
                    .color(Color.lightGray).wrap().width(480).left().padLeft(16).row();
                rows.add(t("快速 SL","Quick Save/Load")).left().padTop(10).row();
                rows.add(t("仅房主可操作","Only the host can save or reload")).color(Color.lightGray).left().padLeft(16).row();
            }
        });
    }
    private static void radio(SettingsTable rows,int mode){
        rows.button(button->{
            button.left();
            button.add(new Element(){
                @Override public void draw(){
                    boolean checked=selected()==mode;
                    float r=width*.4f,cx=x+width/2,cy=y+height/2,stroke=Lines.getStroke();
                    Draw.color(button.isDisabled()?Color.gray:checked?Pal.accent:Color.lightGray,parentAlpha);
                    Lines.stroke(r*.2f);
                    Lines.circle(cx,cy,r);
                    if(checked)Fill.circle(cx,cy,r*.55f);
                    Draw.reset();
                    Lines.stroke(stroke);
                }
            }).size(22).padRight(9);
            button.add(option(mode)).update(label->label.setColor(button.isDisabled()?Color.gray:Color.white));
        },Styles.cleart,()->{if(authority())Core.settings.put(scope,mode);})
            .disabled(b->!authority()).left().padLeft(12).height(42).minWidth(280).row();
    }
}
