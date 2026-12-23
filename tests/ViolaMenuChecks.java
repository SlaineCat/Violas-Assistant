package viola;

import arc.struct.Seq;
import mindustry.ui.fragments.MenuFragment.MenuButton;

final class ViolaMenuChecks {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static MenuButton button(String key){return new MenuButton(key,null,()->{});}
    private static MenuButton play(MenuButton... children){return new MenuButton("@play",null,()->{},children);}

    public static void main(String[] args){
        int[] calls=new int[3];
        var menu=new ViolaMenu(()->calls[0]++,()->calls[1]++);
        var custom=new MenuButton("@customgame",null,()->calls[2]++);
        var load=button("@loadgame");var join=button("@joingame");var claj=button("CLaJ");
        var third=button("区块挑战");var x=button("X");
        var other=new MenuButton("@other",null,()->{},custom,load);
        var root=play(join,claj,custom,third,null,load,x);
        var desktop=Seq.with(null,other,root);
        var items=root.submenu;
        menu.attach(null);menu.attach(desktop);menu.attach(desktop);
        var challenge=items.get(3);var snapshots=items.get(7);
        check(items.equals(Seq.with(join,claj,custom,challenge,third,null,load,snapshots,x)),"preserve siblings and order");
        check(desktop.equals(Seq.with(null,other,root))&&other.submenu.equals(Seq.with(custom,load)),"only play submenu");
        check("[#58e8ff]区块挑战[]".equals(challenge.text)&&"[#58e8ff]载入快照[]".equals(snapshots.text),"standalone labels");
        check(challenge.submenu==null&&snapshots.submenu==null,"leaf buttons");
        challenge.runnable.run();
        check(calls[0]==1&&calls[1]==0&&calls[2]==0,"challenge only");
        snapshots.runnable.run();custom.runnable.run();
        check(calls[0]==1&&calls[1]==1&&calls[2]==1,"independent callbacks");

        var rebuilt=play(load,custom);
        menu.attach(Seq.with(rebuilt));
        check(rebuilt.submenu.equals(Seq.with(load,snapshots,custom,challenge)),"reordered rebuild");
        rebuilt.submenu.remove(load,true);rebuilt.submenu.insert(2,third);
        menu.attach(Seq.with(rebuilt));
        check(rebuilt.submenu.equals(Seq.with(custom,challenge,third)),"missing load and displaced entry");
        var partial=play(load);
        menu.attach(Seq.with(button("@play"),partial));
        check(partial.submenu.equals(Seq.with(load,snapshots)),"missing custom");
        new ViolaMenu(()->{},()->{}).attach(desktop);
        check(items.size==9&&items.get(4)==third&&!items.contains(challenge,true)&&!items.contains(snapshots,true),"reinstall");
        arc.Core.bundle=arc.util.I18NBundle.createBundle(new arc.files.Fi("bundles/bundle"),java.util.Locale.ENGLISH,"UTF-8");
        var english=play(custom,load);new ViolaMenu(()->{},()->{}).attach(Seq.with(english));
        check(english.submenu.get(1).text.equals("[#58e8ff]Sector Challenge[]")&&english.submenu.get(3).text.equals("[#58e8ff]Load Snapshot[]"),"English entries");
        var now=java.time.LocalDateTime.of(2026,1,1,12,0);
        check(SnapshotIndex.time(now.minusMinutes(4),now,true).equals("4m ago"),"relative time");
        check(Viola.alignment(0).equals("Left"),"English alignment");
        System.out.println("ViolaMenuChecks OK");
    }
}
