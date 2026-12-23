package viola;

import arc.Core;
import arc.Settings;
import arc.files.Fi;
import arc.input.KeyBind;
import arc.input.KeyCode;
import arc.util.I18NBundle;
import java.util.Locale;
import mindustry.ui.dialogs.SettingsMenuDialog.SettingsTable;

/** Standalone: no game, settings file or player profile. */
public final class HudLanguageChecks {
    private static final class Pref extends SettingsTable.Setting {
        Pref(String name){super(name);}
        @Override public void add(SettingsTable table){}
    }
    public static void main(String[] args){
        if(!HudLanguageChecks.class.desiredAssertionStatus())throw new AssertionError("Run with -ea");
        Core.settings=new Settings();
        Core.bundle=null;
        assert Coverage.hint().equals("[lightgray]指向建筑……[]");
        Core.bundle=I18NBundle.createEmptyBundle();
        assert FieldUI.hudTitle("","",null).endsWith("未绑定[]");
        Fi base=new Fi("bundles/bundle");
        Core.bundle=I18NBundle.createBundle(base,Locale.ROOT,"UTF-8");
        assert !Lang.en();
        var zh=Core.bundle.getProperties();
        assert zh.get("setting.va-brief.name").equals("Viola 使用更简洁的UI");
        Core.bundle=I18NBundle.createBundle(base,Locale.ENGLISH,"UTF-8");
        assert Core.bundle.getLocale().equals(Locale.ENGLISH);
        var en=Core.bundle.getProperties();
        assert zh.size==en.size;
        for(var key:zh.keys()){
            String text=en.get(key);
            assert text!=null&&text.isBlank()==zh.get(key).isBlank():key;
            assert text.codePoints().noneMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN):key;
        }
        var relative=new Pref("va-sl-relative");
        String full=relative.title;
        Brief.apply(relative);
        assert !relative.title.equals(full)&&relative.description==null;
        var bullets=new Pref("va-fade-bullets");
        Brief.apply(bullets);
        assert bullets.description.contains("damage");
        assert Brief.notice("first","").contains("cluster");
        assert Brief.notice("joined","message").isEmpty();
        var bind=new KeyBind("test-field",KeyCode.backslash,"viola"){};
        bind.value=new KeyBind.Axis(KeyCode.f4);
        assert FieldUI.hudTitle("Flow","Power",bind).endsWith(KeyCode.f4+"[]");
        bind.value=new KeyBind.Axis(KeyCode.unset);
        assert FieldUI.hudTitle("Flow","Power",bind).endsWith("Unbound[]");
        var field=new FieldState();field.clearNetwork();
        assert field.networkLabel.equals("All grids");
        field.points.add(new FieldState.Point(0,0,1,5,2,"Drill"));
        assert field.local(0,0).contains("+5  -2 /s");
        assert PanelLayout.warningText(DangerMap.GUN|DangerMap.DROP).contains("spawn");
        var map=new CoverageMap();map.normal=1.5f;map.phase=2.25f;map.dome=2.5f;map.pending=3;
        var shortLegend=Coverage.speedLegend(map);
        assert shortLegend[1][0].endsWith("×2.25");
        assert Coverage.summary(map,false).contains("Pending 3")&&!Coverage.summary(map,true).contains("Pending");
        map.low=1.2f;map.high=1.4f;
        assert Coverage.legend(map,false).contains("×1.2")&&Coverage.legend(map,false).contains("×1.4");
        assert Coverage.legend(map,true).contains("last second")&&!Coverage.legend(map,true).contains("×1.4");
        String hint=Coverage.hint();assert hint.contains("Hover");
        Core.settings.put(Brief.key,false);Brief.apply(relative);
        assert relative.title.equals(full)&&relative.description!=null;
        assert Coverage.hint().contains("projector")&&!hint.equals(Coverage.hint());
        assert !Coverage.speedLegend(map)[1][0].equals(shortLegend[1][0]);
        assert Coverage.legend(map,false).contains("colored text")&&Coverage.legend(map,true).contains("Damaged");
        assert Brief.notice("joined","message").equals("message");
        System.out.println("HUD language checks passed: "+en.size+" bundle keys");
    }
}
