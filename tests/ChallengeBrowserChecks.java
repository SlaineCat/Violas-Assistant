package viola;

import arc.Core;
import arc.mock.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import mindustry.content.*;
import mindustry.core.*;
import static mindustry.Vars.*;

/** No profile, game rendering, generator or GL context. */
public final class ChallengeBrowserChecks {
    private static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    static void run(){
        var filter=new ChallengeBrowser.Filter();
        var s=SectorPresets.groundZero.sector;
        var n=Planets.serpulo.sectors.get(0);
        var e=SectorPresets.onset.sector;
        check(filter.accepts(s)&&!filter.accepts(e),"Serpulo tab");
        check(!filter.showNumbers()&&ChallengeBrowser.numbered(n)&&!ChallengeBrowser.numbered(s),"collapsed number group");
        boolean unlock=s.preset.requireUnlock;
        try{
            s.preset.requireUnlock=false;
            check(ChallengeBrowser.numbered(s)&&filter.accepts(s),"non-unlock presets grouped with numbers");
        }finally{s.preset.requireUnlock=unlock;}
        filter.search="0";
        check(filter.showNumbers()&&filter.accepts(n),"search reaches hidden numbers");
        filter.search=String.valueOf(s.id);
        check(filter.accepts(s)&&!filter.accepts(n),"named sector ID");
        filter.search="groundZERO";
        check(filter.accepts(s),"internal name case insensitive");
        filter.search="";filter.attack=true;
        check(filter.accepts(n)&&!filter.accepts(s),"attack filter");
        filter.attack=false;filter.resources.addAll(List.of("lead","copper"));
        check(filter.accepts(s),"defense and all required resources");
        filter.resources.add("thorium");check(!filter.accepts(s),"missing resource");
        filter.resources.clear();filter.threat="not a tier";check(!filter.accepts(s),"threat mismatch");
        filter.threat=arc.util.Strings.stripColors(s.displayThreat());check(filter.accepts(s),"matching tier");
        filter.reset();filter.planet=Planets.erekir;
        check(filter.accepts(e)&&!filter.accepts(s)&&!filter.showNumbers(),"Erekir tab");
        for(var sector:Planets.erekir.sectors)if(ChallengeBrowser.numbered(sector))check(!filter.accepts(sector),"no numbered Erekir maps");
        check(!ChallengeBrowser.inView(10,-20,20,20,200,200)&&ChallengeBrowser.inView(10,-19,20,20,200,200),"viewport clipping");
        check(!ChallengeBrowser.inView(200,20,20,20,200,200),"horizontal clipping");
        var named=new ChallengeSort(false);var numbers=new ChallengeSort(true);
        for(var planet:List.of(Planets.serpulo,Planets.erekir)){
            var list=new ArrayList<mindustry.type.Sector>();
            for(var sector:planet.sectors)if(!ChallengeBrowser.numbered(sector))list.add(sector);
            named.sort(planet,list);
            check(list.get(0)==(planet==Planets.serpulo?s:e),"tech start");
            for(int i=1;i<list.size();i++)check(list.get(i-1).preset.techNode.depth<=list.get(i).preset.techNode.depth,"BFS by depth");
            var reverse=new ArrayList<>(list);Collections.reverse(reverse);
            named.descending=true;named.sort(planet,list);check(list.equals(reverse),"reverse BFS");
            named.byId=true;named.sort(planet,list);check(list.get(0).id>list.get(1).id,"reverse ID");
            named.byId=named.descending=false;
        }
        var digits=new ArrayList<mindustry.type.Sector>();
        for(var sector:Planets.serpulo.sectors)if(ChallengeBrowser.numbered(sector))digits.add(sector);
        check(numbers.descending&&!numbers.byId,"default high threat");
        var egg=Planets.serpulo.sectors.get(27);
        check(ChallengeSort.secret(egg)&&ChallengeBrowser.threat(egg).equals(egg.displayThreat()),"keep card easter egg only");
        for(boolean id:new boolean[]{false,true})for(boolean desc:new boolean[]{false,true}){
            numbers.byId=id;numbers.descending=desc;numbers.sort(Planets.serpulo,digits);
            check(digits.get(digits.size()-1)==egg,"#27 pinned last");
            for(int i=1;i<digits.size()-1;i++){
                var a=digits.get(i-1);var b=digits.get(i);
                if(!id&&arc.util.Strings.stripColors(ChallengeBrowser.threat(a)).equals(arc.util.Strings.stripColors(ChallengeBrowser.threat(b)))){
                    check(a.id<b.id,"same visible tier must not restart at #"+b.id+" after #"+a.id);
                }else{
                    float diff=id?a.id-b.id:ChallengeSort.initialThreat(a)-ChallengeSort.initialThreat(b);
                    check(desc?diff>0:diff<0,"numbers order");
                }
            }
        }
        var oldBundle=Core.bundle;
        try{
            for(var locale:List.of(Locale.CHINESE,Locale.ENGLISH)){
                Core.bundle=new arc.util.I18NBundle(){@Override public Locale getLocale(){return locale;}};
                check(Lang.en()==locale.equals(Locale.ENGLISH),"browser locale "+locale);
                controls(new ChallengeSort(false),new ChallengeSort(true),digits);
            }
        }finally{Core.bundle=oldBundle;}
        check(ChallengeSort.resources(Set.of("water","oil","copper","lead","coal")).equals(
            List.of(Items.copper,Items.lead,Items.coal,Liquids.water,Liquids.oil)),"item then liquid ID");
        var jobs=new ArrayList<CompletableFuture<ChallengePreview>>();
        var previews=new ChallengeBrowser.Previews(sector->{var job=new CompletableFuture<ChallengePreview>();jobs.add(job);return job;});
        previews.request(s);previews.request(n);previews.request(e);
        check(jobs.size()==1,"scroll does not enqueue previews");
        var sample=new ChallengePreview(1,1,new int[]{123});
        jobs.get(0).complete(sample);
        previews.poll((sector,image)->check(sector==s&&image==sample,"completion tracks sector, not recycled widget"));
        previews.request(s);check(jobs.size()==1,"no duplicate preview");
        previews.request(e);check(jobs.size()==2,"old offscreen request discarded");
        previews.close();jobs.get(1).complete(sample);
        previews.poll((sector,pixels)->{throw new AssertionError("texture uploaded after close");});
        previews.request(n);check(jobs.size()==2,"no requests after close");
        System.out.println("PASS: sector filters, BFS, visible threat tiers/IDs, sticky controls, #27, resource IDs, serial previews and late close");
    }
    private static void controls(ChallengeSort named,ChallengeSort numbers,List<mindustry.type.Sector> digits){
        var font=new arc.graphics.g2d.Font(new arc.graphics.g2d.Font.FontData(),new arc.graphics.g2d.TextureRegion(),false);
        var style=new arc.scene.ui.TextButton.TextButtonStyle(null,null,null,font);
        var scene=Core.scene;var gl=Core.gl;Core.gl=new MockGL20();Core.scene=new arc.scene.Scene();
        Core.scene.addStyle(arc.scene.ui.Button.ButtonStyle.class,style);
        Core.scene.addStyle(arc.scene.ui.Label.LabelStyle.class,new arc.scene.ui.Label.LabelStyle(font,arc.graphics.Color.white));
        var oldFlat=mindustry.ui.Styles.flatTogglet;var oldGray=mindustry.ui.Styles.grayt;
        mindustry.ui.Styles.flatTogglet=mindustry.ui.Styles.grayt=style;
        try{
            check(ChallengeBrowser.groupTitle(false).equals(Lang.en()?"Campaign":"战役主线"),"campaign title");
            var filters=new arc.scene.ui.layout.Table();
            filters.defaults().pad(4).height(44).width(Lang.en()?178:148);
            for(String heading:List.of("攻防","威胁","资源")){
                ChallengeBrowser.filterHeading(filters,heading);
                for(int col=0;col<3;col++)filters.add("test");
                filters.row();
            }
            filters.setSize(filters.getPrefWidth(),filters.getPrefHeight());filters.validate();
            for(int i=0;i<3;i++){
                var label=(arc.scene.ui.Label)filters.getChildren().get(i*4);
                check(label.getLabelAlign()==arc.util.Align.center&&label.getLineAlign()==arc.util.Align.center&&
                    Math.abs(label.x+label.getWidth()/2-filters.getWidth()/2)<1,"center filter heading "+i);
            }
            int[] clicks={0,0};
            var top=new ChallengeBrowser.SortBar(named,()->clicks[0]++);
            Runnable reorder=()->{clicks[1]++;numbers.sort(Planets.serpulo,digits);};
            var row=new ChallengeBrowser.SortBar(numbers,reorder);
            var pin=new ChallengeBrowser.SortBar(numbers,reorder);
            var fixed=new arc.scene.ui.layout.Table();ChallengeBrowser.fixedRow(fixed,top);
            var grid=new arc.scene.ui.layout.Table();grid.add(row).colspan(3).expandX().right().padRight(8);
            for(int width:new int[]{600,937}){
                grid.setSize(width,42);grid.validate();
                fixed.setSize(row.x+row.getWidth(),42);fixed.validate();
                for(int i=0;i<3;i++){
                    var a=top.getChildren().get(i);var b=row.getChildren().get(i);
                    check(top.x+a.x==row.x+b.x&&a.getWidth()==b.getWidth()&&a.getWidth()>0,"aligned sort column "+i);
                }
            }
            top.direction.fireClick();fixed.visible=false;top.id.fireClick();
            row.id.fireClick();row.primary.fireClick();pin.sync();
            check(named.descending&&!named.byId&&!numbers.byId&&pin.primary.isChecked(),"independent primary choices");
            pin.id.fireClick();row.sync();row.direction.fireClick();pin.sync();
            check(numbers.byId&&!numbers.descending&&row.id.isChecked()&&pin.id.isChecked(),"inline and pinned state");
            for(int i=0;i<=20;i++)check(digits.get(i).id==i,"unbroken ID order #"+i);
            check(digits.stream().noneMatch(s->s.id==23)&&digits.get(digits.size()-1).id==27,"exclude named #23; pin #27");
            check(clicks[0]==1&&clicks[1]==4,"no refresh from programmatic synchronization");
            check(!ChallengeBrowser.pinned(false,200,320,80,40)&&!ChallengeBrowser.pinned(true,199,320,80,40)
                &&ChallengeBrowser.pinned(true,200,320,80,40)&&!ChallengeBrowser.pinned(true,200,420,80,40),
                "collapse, scroll back, exact contact and resize");
        }finally{Core.gl=gl;Core.scene=scene;mindustry.ui.Styles.flatTogglet=oldFlat;mindustry.ui.Styles.grayt=oldGray;}
    }
    public static void main(String[] args){init();run();}
    static void init(){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();
        Core.files=new MockFiles();Core.graphics=new MockGraphics();tree=new FileTree();
        customMapDirectory=Core.files.classpath("maps");mapPreviewDirectory=customMapDirectory;
        mods=new mindustry.mod.Mods();maps=new mindustry.maps.Maps();
        Core.assets=new arc.assets.AssetManager(Core.files::internal,false);
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();
    }
}
