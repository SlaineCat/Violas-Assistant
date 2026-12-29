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
    private static void requiredHints(boolean english){
        var mixer=new Pref(MixerFix.key);
        String fullTitle=mixer.title;
        String expected=english?"Vanilla requires capturing Facility 32 M. Eleveslaine believes this goes against the map's intended design.\nWith this option on, landing at Facility 32 M counts. Other research requirements still apply.":
            "原版要求占领工业区 32M。失序认为这不符合地图的设计意图。\n开启后改为「着陆区块：工业区 32M」，其他研究条件不变。";
        for(boolean compact:new boolean[]{true,false,true}){
            Core.settings.put(Brief.key,compact);Brief.apply(mixer);
            var delivery=new Pref(Courier.enabled);Brief.apply(delivery);
            var hp=new Pref(ErekirHealth.key);Brief.apply(hp);
            assert hp.title.contains(english?"Erekir":"E 星")&&hp.description.contains(english?"both sides":"敌我");
            assert hp.description.contains(english?"saved games":"读档");
            assert new Pref("va-courier-title").title.equals(english?"“Courier Service”":"“外卖平台”");
            assert new Pref("va-courier-resume").title.equals(english?"Resume deliveries":"恢复配送");
            assert delivery.title.contains(english?"mild cheat":"轻度作弊");
            assert delivery.description.contains(english?"inactive":"仍停用");
            assert new Pref("va-battle-title").title.equals(english?"Combat":"战斗");
            assert new Pref(BattleSettings.hover).title.contains(english?"turret ammo":"炮塔弹药条");
            assert new Pref("va-multiplayer").title.equals(english?"Multiplayer":"联机");
            assert Multiplayer.option(0).equals(english?"Off":"关闭");
            assert Multiplayer.option(1).equals(english?"Host commands only":"仅房主指挥");
            assert Multiplayer.option(2).equals(english?"Everyone on my team":"我方全体玩家");
            assert Multiplayer.note().contains(english?"host":"房主");
            mindustry.Vars.net=new mindustry.net.Net(null);
            assert Multiplayer.note().contains(english?"core stock":"核心库存");
            mindustry.Vars.net=null;
            var avoid=new Pref(BattleSettings.wall);Brief.apply(avoid);
            assert avoid.description.contains(english?"inside":"圈内")&&avoid.description.contains(english?"only route":"必经");
            var passage=new Pref(BattleSettings.traffic);Brief.apply(passage);
            assert passage.description.contains(english?"firepower":"火力")&&passage.description.contains(english?"damage":"承伤");
            assert passage.description.contains(english?"Faster units":"快车优先");
            assert new Pref(Threats.key).description.contains(english?"fog":"迷雾");
            var threats=new Pref(Threats.key);Brief.apply(threats);
            assert threats.description.contains(english?"build warnings":"建造预警");
            assert Core.bundle.get("keybind.va-fog.name").contains(english?"host only":"仅房主");
            assert CoverageTabs.Page.TURRETS.label().equals(english?"Turrets":"炮塔");
            assert TurretPanel.Filter.FOLLOW.label().equals(english?"Squad":"随队");
            assert TurretPanel.Filter.GROUND.label().equals(english?"Ground":"对地");
            assert TurretPanel.Filter.AIR.label().equals(english?"Air":"对空");
            assert TurretPanel.Filter.ALL.label().equals(english?"All":"全部");
            assert BattleSettings.styleName(true,2).equals(english?"Segments":"分段环");
            assert BattleSettings.styleName(false,1).equals(english?"Crest":"战纹");
            assert Core.bundle.get("keybind.va-battle-forecast.name").contains(english?"enemy core":"敌方核心");
            assert CoverageTabs.Page.RADAR.label().equals(english?"Radar":"雷达");
            assert Coverage.radarLegend().contains(english?(compact?"Maximum":"Dashed"):(compact?"最大探测":"虚线"));
            assert expected.equals(mixer.description):"Missing player-required mixer tooltip: "+mixer.description;
            assert compact!=fullTitle.equals(mixer.title):"Only the mixer title should change";
            assert QuickEntry.hint().equals(english?"Quick Save/Load: save before a major decision so you can roll back.":"快速 Save/Load，在重大决策前可以回档。");
        }
        Core.settings.remove(Brief.key);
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
        assert !Lang.en();requiredHints(false);
        var zh=Core.bundle.getProperties();
        assert zh.get("setting.va-brief.name").equals("Viola 使用更简洁的UI");
        Core.bundle=I18NBundle.createBundle(base,Locale.ENGLISH,"UTF-8");
        assert Core.bundle.getLocale().equals(Locale.ENGLISH);requiredHints(true);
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
        var shortLegend=Coverage.speedLegend(map,true);
        assert shortLegend[1][0].endsWith("×2.25");
        assert Coverage.summary(map,false).contains("Pending 3")&&!Coverage.summary(map,true).contains("Pending");
        map.low=1.2f;map.high=1.4f;
        assert Coverage.legend(map,false,true).contains("×1.2")&&Coverage.legend(map,false,true).contains("×1.4");
        assert Coverage.legend(map,true,true).contains("last second")&&!Coverage.legend(map,true,true).contains("×1.4");
        String hint=Coverage.hint();assert hint.contains("Hover");
        Core.settings.put(Brief.key,false);Brief.apply(relative);
        assert relative.title.equals(full)&&relative.description!=null;
        assert Coverage.hint().contains("projector")&&!hint.equals(Coverage.hint());
        assert !Coverage.speedLegend(map,true)[1][0].equals(shortLegend[1][0]);
        assert Coverage.legend(map,false,true).contains("colored text")&&Coverage.legend(map,true,true).contains("Damaged");
        assert Brief.notice("joined","message").equals("message");
        System.out.println("HUD language checks passed: "+en.size+" bundle keys");
    }
}
