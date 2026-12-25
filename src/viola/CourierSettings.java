package viola;

import arc.Core;
import mindustry.ui.dialogs.SettingsMenuDialog.SettingsTable;
import static viola.Lang.t;

final class CourierSettings {
    private static final String[] destinations={"dome","speed","mender","mend","force"};
    static void add(SettingsTable table,Courier courier){
        table.checkPref(Courier.enabled,false);
        table.pref(new SettingsTable.Setting("va-courier-resume"){
            @Override public void add(SettingsTable t){
                t.button(title,()->courier.recovery.show(courier)).growX().height(46)
                    .disabled(b->!Courier.local()||!Core.settings.getBool(Courier.enabled,false)).row();
            }
        });
        table.pref(new SettingsTable.Setting("va-courier-migrate"){
            @Override public void add(SettingsTable t){
                t.label(courier::status).left().wrap().width(500).padTop(4).padBottom(5).row();
                t.button(title,CourierProcessors::migrate).growX().height(46).disabled(b->!Courier.local()).row();
            }
        });
        table.checkPref("va-courier-flare",true);
        table.checkPref("va-courier-zenith",false);
        for(String type:new String[]{"poly","mega"})table.sliderPref("va-courier-"+type,2,0,6,1,
            n->n==0?t("不用","Off"):String.valueOf(n));
        table.sliderPref("va-courier-reserve",6,4,24,1,Integer::toString);
        table.sliderPref("va-courier-stock",0,0,2000,10,Integer::toString);
        for(String dst:destinations)table.checkPref("va-courier-"+dst,true);
    }
    static void defaults(){
        Core.settings.put(Courier.enabled,false);
        Core.settings.put("va-courier-flare",true);Core.settings.put("va-courier-zenith",false);
        Core.settings.put("va-courier-poly",2);Core.settings.put("va-courier-mega",2);
        Core.settings.put("va-courier-reserve",6);Core.settings.put("va-courier-stock",0);
        for(String dst:destinations)Core.settings.put("va-courier-"+dst,true);
    }
}
