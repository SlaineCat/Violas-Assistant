package viola;

import arc.Core;
import arc.graphics.g2d.*;
import arc.mock.*;
import arc.util.I18NBundle;
import java.util.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.Team;
import static mindustry.Vars.*;
import static viola.DangerMap.*;

/** Headless placement and panel integration. No player, files, atlas or GL required. */
public final class WarningChecks {
    private static Font font;
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static Font mockFont(){
        var data=new Font.FontData();data.markupEnabled=true;data.lineHeight=10;data.capHeight=8;data.spaceXadvance=4;
        var f=new Font(data,new TextureRegion(),false);
        var g=new Font.Glyph();g.width=g.xadvance=3;g.height=8;g.id='M';
        data.setGlyph('M',g);data.missingGlyph=g;
        return f;
    }
    private static int count(Overlay overlay,int flags){
        int n=0;
        for(var e:overlay.entries)if(e.layout.warningFlags()==flags){
            check(e.box.width>0&&e.box.height>0,"warning must have visible dimensions");
            n++;
        }
        return n;
    }
    private static void dense(boolean line){
        var threats=new Threats();var overlay=new Overlay();
        var map=new DangerMap(List.of(new Zone(Team.crux,0,0,8100,false,true,true,0),
            new Zone(Team.crux,0,0,8100,true,false,false,0)),false);
        for(int i=0;i<1000;i++){
            int x=line?i:i%40*2,y=line?0:i/40*2;
            int risk=map.risk(Team.sharded,x,y,Blocks.copperWall);
            check(risk==(GUN|DROP),"native footprint overlap");
            threats.recordAlert(x,y,Blocks.copperWall,risk);
        }
        overlay.layout(List.of(),null,threats.alerts,true,font);
        int labels=count(overlay,GUN|DROP);
        check(labels>1&&labels<=100&&labels==overlay.entries.size(),"bounded local labels");
        int sites=0;
        for(var e:overlay.entries){
            sites+=e.shape.footprints.size();
            check(e.shape.links.size==0,"no all-pairs bridges between warning islands");
            check(e.shape.bounds.width<=21*tilesize&&e.shape.bounds.height<=21*tilesize,"local footprint");
        }
        check(sites==1000,"all threatened sites outlined");
        if(line)check(overlay.entries.stream().anyMatch(e->e.box.x+e.box.width>=989*tilesize),"far end has a local warning");
        var first=overlay.entries.get(0).shape;
        overlay.layout(List.of(),null,threats.alerts,true,font);
        check(overlay.entries.get(0).shape==first,"stable frame reuses geometry");
        overlay.layout(List.of(),null,Map.of(),true,font);
        check(overlay.entries.isEmpty(),"removed plans leave no warnings");
        System.out.println("1000 "+(line?"line":"scattered")+" plans -> "+labels+" combined warnings, "+sites+" footprints");
    }
    private static void risks(){
        var t=new Threats();var o=new Overlay();
        t.recordAlert(6,6,Blocks.copperWall,GUN);
        t.recordAlert(16,6,Blocks.copperWall,DROP);
        t.recordAlert(17,6,Blocks.copperWall,DROP);
        o.layout(List.of(),null,t.alerts,false,font);
        check(count(o,GUN|DROP)==1&&count(o,DROP)==1,"merge at ten across bins, stop at eleven");
        t.reset();
        t.recordAlert(0,0,Blocks.copperWallLarge,DROP);
        t.recordAlert(0,0,Blocks.copperWall,GUN);
        o.layout(List.of(),null,t.alerts,true,font);
        check(t.alerts.size()==1&&count(o,GUN|DROP)==1&&o.entries.get(0).shape.bounds.width==2*tilesize,
            "overlapping sources keep both flags and the larger footprint");
        t.alerts.get(0).seen--;
        t.recordAlert(0,0,Blocks.copperWall,GUN);
        o.layout(List.of(),null,t.alerts,true,font);
        check(count(o,GUN)==1&&o.entries.get(0).shape.bounds.width==tilesize,"previous frame cannot leak");
    }
    private static Flow.Cluster production(int x){
        var c=new Flow.Cluster();var p=new Flow.Panel();
        p.lines.add(new Flow.Line(Items.lead,false,2,2,1,false));c.panels.add(p);
        c.powerIn=30;c.sites.add(new Flow.Site(x,8,0,Blocks.mechanicalDrill,null));
        return c;
    }
    private static void panels(){
        var o=new Overlay();var t=new Threats();
        var a=production(4);var b=production(12);var clusters=List.of(a,b);
        o.layout(clusters,a,Map.of(),true,font);
        var first=o.entries.get(0);var original=new arc.math.geom.Rect().set(first.box);
        t.recordAlert(4,11,Blocks.copperWall,GUN);
        o.layout(clusters,a,t.alerts,true,font);
        check(first.box.equals(original),"independent warning cannot displace ordinary data");
        t.recordAlert(4,8,Blocks.mechanicalDrill,DROP);
        t.recordAlert(12,8,Blocks.mechanicalDrill,GUN);
        o.layout(clusters,a,t.alerts,true,font);
        check(o.focus==first.layout&&count(o,GUN|DROP)==1&&first.layout.warningFlags()==(GUN|DROP),"one selected header");
        check(o.entries.size()==3&&o.entries.get(2).box.width==0,"unattached footprint without duplicate label");
        check(o.entries.get(1).production&&o.entries.get(1).layout.warningFlags()==0,"second table preserved");
        check(first.layout.columns.size()==1&&first.layout.footer.count==1&&first.box.height>original.height,"header above data");
        a.hidden=b.hidden=true;
        o.layout(clusters,a,t.alerts,true,font);
        check(o.focus==null&&o.entries.size()==1&&count(o,GUN|DROP)==1,"F9 keeps independent warning");
        a.hidden=false;
        t.reset();t.recordAlert(4,8,Blocks.mechanicalDrill,GUN);
        o.layout(clusters,a,t.alerts,true,font);
        first=o.entries.get(0);
        float edgeY=(8+10)*tilesize-original.height/2;
        o.begin(first,first.box.x,first.box.y);o.move(4*tilesize-first.box.width/2,edgeY,0);o.finish();
        for(int i=0;i<4;i++){
            o.layout(clusters,a,t.alerts,true,font);
            check(first.layout.warningFlags()==0&&count(o,GUN)==1&&o.entries.size()==2,"manual panel keeps a stable size");
        }
        o.begin(first,first.box.x,first.box.y);o.move(1800,1800,0);o.finish();
        o.layout(clusters,a,t.alerts,true,font);
        check(first.manual&&first.box.x==1800&&first.box.y==1800&&o.focus==first.layout,"manual panel retained");
        check(first.layout.warningFlags()==0&&count(o,GUN)==1&&o.entries.get(1).box.x<200,"remote panel cannot swallow local alert");
        a.sites.add(new Flow.Site(500,8,0,Blocks.mechanicalDrill,null));
        t.recordAlert(500,8,Blocks.mechanicalDrill,DROP);
        o.layout(clusters,a,t.alerts,true,font);
        check(count(o,GUN)==1&&count(o,DROP)==1&&o.focus==first.layout,"distant members retain separate labels");
        o.layout(clusters,a,Map.of(),true,font);
        check(o.entries.size()==1&&first.box.height==original.height&&first.layout.columns.size()==1,"no stale warning row");
    }
    private static void fixedPanels(){
        var t=new Threats();var o=new Overlay();
        var a=production(100);var b=production(110);var clusters=List.of(a,b);
        o.layout(clusters,a,Map.of(),true,font);
        var left=o.entries.get(0);var right=o.entries.get(1);
        float x=91*tilesize-left.box.width,y=8*tilesize;
        o.begin(left,left.box.x,left.box.y);o.move(x,y,0);o.finish();
        o.begin(right,right.box.x,right.box.y);o.move(left.box.x,left.box.y+left.box.height,0);o.finish();
        t.recordAlert(100,8,Blocks.mechanicalDrill,GUN);
        t.recordAlert(110,8,Blocks.mechanicalDrill,DROP);
        for(var selected:List.of(a,b,a)){
            o.layout(clusters,selected,t.alerts,true,font);
            check(!left.box.overlaps(right.box)&&left.layout.warningFlags()==0&&right.layout.warningFlags()==0,
                "switching selection cannot grow a fixed panel into its neighbor");
            check(count(o,GUN|DROP)==1&&o.entries.stream().anyMatch(e->!e.production&&e.box.x+e.box.width>95*tilesize),
                "nearby combined warning stays with the plans");
        }
    }
    private static void moving(){
        for(int x:new int[]{14,15}){
            var tie=new Threats();var groups=new WarningGroups();
            tie.recordAlert(x,24,Blocks.copperWall,GUN);
            tie.recordAlert(x+6,14,Blocks.copperWall,GUN);
            tie.recordAlert(x+3,19,Blocks.copperWall,DROP);
            groups.collect(tie.alerts.values());
            check(groups.groups.size()==2&&groups.groups.get(0).flags==(GUN|DROP),"equal distance follows first plan across bins");
        }
        var t=new Threats();var o=new Overlay();
        List<OverlayShape> shapes=null;
        for(int step=0;step<8;step++){
            for(int i=0;i<1000;i++)t.recordAlert(step+i%40,i/40,Blocks.copperWall,GUN);
            int start=step;
            t.alerts.values().removeIf(a->a.site.x<start);
            o.layout(List.of(),null,t.alerts,true,font);
            var current=o.entries.stream().map(e->e.shape).toList();
            if(shapes!=null)check(current.equals(shapes),"moving plans reuse the same geometry");
            shapes=current;
            for(var e:o.entries){
                check(e.shape.matches(e.cluster.sites,true),"shifted shape tracks current sites");
                var fresh=new OverlayShape(e.cluster.sites,true,false);
                check(e.shape.bounds.equals(fresh.bounds)&&e.shape.footprints.equals(fresh.footprints),"translated bounds");
            }
            check(o.entries.stream().mapToInt(e->e.shape.footprints.size()).sum()==1000,"all moving footprints");
        }
        System.out.println("1000 moving plans -> "+shapes.size()+" warning shapes reused for seven moves");
    }
    private static void grabHeader(){
        Core.settings.put("va-panel-tiles",false);
        var t=new Threats();var o=new Overlay();var c=production(4);
        t.recordAlert(4,8,Blocks.mechanicalDrill,GUN);
        o.layout(List.of(c),null,t.alerts,true,font);
        var e=o.entries.get(0);float height=e.box.height;
        o.begin(e,e.box.x+e.box.width/2,e.box.y+height-.5f);
        o.move(200,200,0);
        o.layout(List.of(c),null,t.alerts,true,font);
        check(e.box.height<height&&e.box.contains(200,200),"header drag stays inside the smaller panel");
        o.move(205,215,0);
        check(e.box.contains(205,215),"drag keeps the adjusted grab point");
        o.finish();
        Core.settings.put("va-panel-tiles",true);
    }
    private static void manyPanels(){
        var t=new Threats();var o=new Overlay();var clusters=new ArrayList<Flow.Cluster>();
        for(int i=0;i<1000;i++){
            int x=2*i;
            clusters.add(production(x));
            t.recordAlert(x,8,Blocks.mechanicalDrill,i%2==0?GUN:DROP);
        }
        o.layout(clusters,null,t.alerts,true,font);
        check(o.entries.size()==1000&&o.entries.stream().allMatch(e->e.production&&e.layout.columns.size()==1),
            "grouping alerts must not merge the tables");
        int labels=count(o,GUN|DROP);
        check(labels==167&&count(o,GUN)==0&&count(o,DROP)==0,"one header per local group, both causes");
        System.out.println("1000 production panels -> "+labels+" combined headers, "+o.entries.size()+" data tables");
    }
    public static void main(String[] args){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();font=mockFont();
        dense(false);dense(true);risks();moving();manyPanels();fixedPanels();grabHeader();
        for(var locale:List.of(Locale.CHINESE,Locale.ENGLISH)){
            Core.bundle=new I18NBundle(){@Override public Locale getLocale(){return locale;}};
            for(boolean brief:new boolean[]{true,false}){
                Core.settings.put(Brief.key,brief);
                String text=PanelLayout.warningText(GUN|DROP);
                check(text.contains(Lang.en()?"turret":"炮塔")&&text.contains(Lang.en()?"spawn":"出生点"),"both warning causes");
                panels();
            }
        }
        System.out.println("PASS: local build warnings, overlapping risks, remote sites, production and hidden panels");
    }
}
