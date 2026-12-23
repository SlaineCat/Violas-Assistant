package viola;

import arc.Core;
import mindustry.ui.dialogs.SettingsMenuDialog.SettingsTable.Setting;

/** Read at display time so an open HUD follows setting changes. */
final class Brief {
    static final String key="va-brief";
    private Brief(){}
    static boolean on(){return Core.settings==null||Core.settings.getBool(key,true);}
    static String text(String shortText,String fullText){return on()?shortText:fullText;}

    static String notice(String message,String fullText){
        if(!on())return fullText;
        return switch(message){
            case "selected","cleared","shown","joined","removed"->"";
            case "on"->Lang.t("生产统计：开","Stats on");
            case "off"->Lang.t("生产统计：关","Stats off");
            case "first"->Lang.t("先选目标集群","Select a cluster first");
            case "auto"->Lang.t("自动分组","Auto-grouping");
            case "hidden"->Lang.t("指向原建筑，同键恢复","Hover and press the same key to show it again");
            case "paste-unified"->Lang.t("本次：合并工厂","Paste: group factories");
            case "paste-auto"->Lang.t("本次：自动分组","Paste: auto-group");
            default->fullText;
        };
    }

    // SettingsTable caches both strings. Restore the original bundle values on opt-out.
    static void apply(Setting setting){
        String prefix="setting."+setting.name;
        String title=Core.bundle.getOrNull(prefix+".brief");
        if(title!=null)setting.title=text(title,Core.bundle.get(prefix+".name"));
        String hint=Core.bundle.getOrNull(prefix+".brief-description");
        if(hint!=null)setting.description=text(hint.isEmpty()?null:hint,Core.bundle.getOrNull(prefix+".description"));
    }
}
