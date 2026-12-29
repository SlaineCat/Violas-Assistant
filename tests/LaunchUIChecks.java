package viola;

import arc.Core;
import arc.files.Fi;
import arc.mock.MockApplication;
import arc.mock.MockGraphics;
import arc.mock.MockSettings;
import arc.scene.Element;
import arc.scene.ui.layout.Table;
import arc.util.I18NBundle;
import java.util.Locale;

public final class LaunchUIChecks {
    public static void main(String[] args){
        if(!LaunchUIChecks.class.desiredAssertionStatus())throw new AssertionError("Run with -ea");
        Core.app=new MockApplication();Core.settings=new MockSettings();Core.graphics=new MockGraphics();
        mindustry.Vars.headless=true;
        for(boolean production:new boolean[]{false,true})for(boolean following:new boolean[]{false,true}){
            var stats=new Table();
            var time=new Element();stats.add(time).size(200,30).row();
            var items=new Table();
            if(production)stats.add(items).size(170,35).row();
            var heading=new Element();
            var next=following?stats.add(heading):null;
            if(following)next.row();
            var controls=LaunchUI.insert(stats,next);
            if(following)((Table)heading.parent).getCell(heading).size(150,30);
            controls.add(new Element()).size(200,42);
            stats.pack();
            assert time.parent==stats;
            assert controls.getHeight()>0;
            assert stats.getCells().size==(production?3:2);
            if(production)assert items.parent==stats&&items.y>=(following?controls.parent.y:controls.y)+controls.getHeight();
            if(following){
                assert heading.parent==controls.parent&&next.get()==controls.parent;
                assert controls.y>heading.y;
            }else assert controls.parent==stats;
        }
        for(boolean en:new boolean[]{false,true}){
            Core.bundle=I18NBundle.createBundle(new Fi("bundles/bundle"),en?Locale.ENGLISH:Locale.ROOT,"UTF-8");
            assert LaunchUI.title().equals(en?"Launch Pad Planner":"发射台统筹规划");
            assert LaunchUI.headings().length==5&&LaunchUI.headings()[2].equals(en?"Stock Δ":"库存变化");
            assert LaunchUI.number(100,false).equals("6000")&&LaunchUI.number(60,true).equals("+3600")&&LaunchUI.number(40,false).equals("2400");
            assert LaunchUI.number(-1,true).equals("-60")&&LaunchUI.number(Float.NaN,true).equals("—");
            assert LaunchUI.status(false,true,false,false).equals(en?"Will redirect":"将改向");
            assert LaunchUI.status(false,true,true,true).contains(en?"Locked":"锁定");
            for(String note:new String[]{LaunchUI.status(true,true,false,false),LaunchUI.status(false,false,false,false),
                LaunchUI.status(false,true,true,false),LaunchUI.status(false,true,false,true)})assert note.contains(en?"skipped":"跳过");
            String last="";
            for(boolean brief:new boolean[]{true,false,true}){
                Core.settings.put(Brief.key,brief);
                String hint=LaunchUI.gateHint(),confirm=LaunchUI.confirmation("175");
                assert !hint.equals(last)&&hint.contains(en?"below":"低于");last=hint;
                assert hint.contains(en?"reserve":"达到")&&!hint.contains("超过");
                assert hint.contains(en?"Unverified":"未验证")==!brief;
                assert hint.contains(en?"first batch":"首批")&&hint.contains(en?"oil":"用油");
                assert confirm.contains("175")&&confirm.contains(en?"overwrites":"覆盖")&&confirm.contains(en?"skipped":"跳过");
            }
        }
        System.out.println("LaunchUIChecks OK");
    }
}
