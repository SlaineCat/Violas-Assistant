package viola;

import arc.Core;
import arc.mock.MockGraphics;
import arc.scene.Element;
import arc.scene.ui.layout.Scl;
import arc.scene.ui.layout.Table;

final class QuickEntryChecks{
    public static void main(String[] args){
        mindustry.Vars.headless=true;
        Core.app=new arc.mock.MockApplication();Core.settings=new arc.mock.MockSettings();
        mindustry.gen.Groups.init();
        mindustry.Vars.content=new mindustry.core.ContentLoader();
        mindustry.Vars.state=new mindustry.core.GameState();mindustry.Vars.world=new mindustry.core.World();
        mindustry.graphics.CacheLayer.init();
        mindustry.Vars.content.createBaseContent();mindustry.Vars.content.init();
        mindustry.Vars.world.tiles=new mindustry.world.Tiles(36,36);
        run();
    }
    static void run(){
        check(QuickEntry.allowed(true,false,false,false),"single player");
        check(QuickEntry.allowed(true,false,true,true),"server");
        check(!QuickEntry.allowed(true,false,true,false),"client");
        check(!QuickEntry.allowed(true,true,false,false)&&!QuickEntry.allowed(true,true,true,true),"editor");
        check(!QuickEntry.allowed(false,false,false,false),"menu");

        var graphics=Core.graphics;
        try{
            if(graphics==null)Core.graphics=new MockGraphics();
            var menu=new Table();
            for(boolean x:new boolean[]{false,true})for(boolean saveRow:new boolean[]{false,true}){
                menu.clear();
                menu.defaults().size(220,55).pad(5);
                menu.add(new Element());menu.add(new Element()).row();
                if(saveRow){menu.add(new Element());menu.add(new Element()).row();}
                var host=new Element();var quick=new Element();var quit=new Element();var join=new Element();
                var slot=menu.add(host).colspan(2).width(450);slot.row();
                if(x)menu.add(join);
                menu.add(quit).colspan(2).width(230);
                int count=menu.getCells().size;
                check(QuickEntry.splitHost(menu,e->false)==null&&slot.get()==host,"unknown layout untouched");
                var pair=QuickEntry.splitHost(menu,e->e==host);
                pair.add(quick);
                check(QuickEntry.splitHost(menu,e->e==host)==null,"no duplicate");
                check(menu.getCells().size==count&&menu.getCell(pair)==slot&&quit.parent==menu&&(!x||join.parent==menu),"preserve native cells");
                menu.pack();pair.validate();
                check(host.getWidth()==quick.getWidth()&&Math.abs(host.getWidth()-Scl.scl(450))<1,"host width");
                check(host.x==quick.x&&host.y>=quick.y+quick.getHeight()&&quick.getHeight()>0,"quick below host");
                check(pair.y>=quit.y+quit.getHeight()&&(!x||join.y==quit.y),"footer below pair");
            }
        }finally{Core.graphics=graphics;}
    }
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
