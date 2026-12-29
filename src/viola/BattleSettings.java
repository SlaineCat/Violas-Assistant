package viola;

import arc.Core;
import arc.math.Mathf;
import mindustry.ui.dialogs.SettingsMenuDialog.SettingsTable;
import static viola.Lang.t;

final class BattleSettings {
    static final String squad="va-battle-squad",hover="va-battle-hover",cores="va-battle-cores",
        rings="va-battle-rings",hint="va-battle-hint",traffic="va-battle-traffic",wall="va-battle-wall";
    private static final String[] switches={squad,hover,hint,traffic,wall};

    static boolean on(String key){return Core.settings.getBool(key,true);}
    static int style(String key){return Mathf.clamp(Core.settings.getInt(key,1),0,2);}
    static String styleName(boolean marker,int n){
        if(n==0)return t("关闭","Off");
        if(marker)return n==1?t("脉冲环","Pulse"):t("分段环","Segments");
        return n==1?t("战纹","Crest"):t("紧凑","Compact");
    }
    static void add(SettingsTable t){
        t.checkPref(squad,true);t.checkPref(hover,true);
        t.sliderPref(cores,1,0,2,1,n->styleName(false,n));
        t.sliderPref(rings,1,0,2,1,n->styleName(true,n));
        t.checkPref(hint,true);t.checkPref(traffic,true);t.checkPref(wall,true);
    }
    static void defaults(){
        for(String key:switches)Core.settings.put(key,true);
        Core.settings.put(cores,1);Core.settings.put(rings,1);
    }
}
