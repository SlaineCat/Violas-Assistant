package viola;

import arc.Core;
import arc.graphics.Color;
import arc.input.*;
import arc.util.Strings;
import mindustry.ctype.*;
import mindustry.gen.Building;
import mindustry.world.blocks.power.PowerGraph;
import java.util.*;
import static mindustry.Vars.*;
import static viola.Flow.*;

/** Coordinates are in tiles, not pixels. Operates on sites, never group centroids. */
final class FieldState {
    record Point(float x,float y,int size,float produced,float consumed,String name){}
    final List<Point> points=new ArrayList<>();
    boolean active,fill=true,contours=true,plans,showPanels,hover=true,dirty=true;
    int mode,metric,radius=8,shade=60,opacity=75;
    final Color positive=Color.valueOf("24e3bd"),negative=Color.valueOf("ff623b");
    UnlockableContent resource;
    float produced,consumed,peak;
    String nearby="",networkLabel="";
    private Building anchor;
    private KeyBind open,network;
    private long next,hoverNext;
    private final FieldMap map=new FieldMap();
    private final FieldUI panel=new FieldUI();
    void setup(){
        open=KeyBind.add("va-field",KeyCode.backslash,"viola");
        network=KeyBind.add("va-grid",KeyCode.semicolon,"viola");
        var p=Core.settings;
        mode=Math.max(0,Math.min(3,p.getInt("vf-mode",0)));metric=Math.max(0,Math.min(2,p.getInt("vf-metric",0)));
        radius=Math.max(0,Math.min(32,p.getInt("vf-radius",8)));shade=p.getInt("vf-shade",60);opacity=p.getInt("vf-opacity",75);
        fill=p.getBool("vf-fill",true);contours=p.getBool("vf-lines",true);plans=p.getBool("vf-plans",false);
        showPanels=p.getBool("vf-panels",false);hover=p.getBool("vf-hover",true);
        positive.rgba8888(p.getInt("vf-plus",positive.rgba8888()));negative.rgba8888(p.getInt("vf-minus",negative.rgba8888()));
        String saved=p.getString("vf-resource","");
        if(!saved.isEmpty())resource=content.getByName(p.getBool("vf-liquid",false)?ContentType.liquid:ContentType.item,saved);
        panel.setup(this);
    }
    void changed(){
        dirty=true;var p=Core.settings;
        p.put("vf-mode",mode);p.put("vf-metric",metric);p.put("vf-radius",radius);p.put("vf-shade",shade);p.put("vf-opacity",opacity);
        p.put("vf-fill",fill);p.put("vf-lines",contours);p.put("vf-plans",plans);p.put("vf-hover",hover);p.put("vf-panels",showPanels);
        p.put("vf-plus",positive.rgba8888());p.put("vf-minus",negative.rgba8888());
        p.put("vf-resource",resource==null?"":resource.name);p.put("vf-liquid",resource instanceof mindustry.type.Liquid);
        if(resource!=null)clearNetwork();
    }
    void reset(){active=false;points.clear();clearNetwork();nearby="";next=hoverNext=0;}
    void dispose(){map.dispose();}
    void toggle(){active=!active;dirty=true;nearby="";}
    boolean filtered(){return anchor!=null;}
    void clearNetwork(){anchor=null;networkLabel=Lang.t("全电网","All grids");dirty=true;}
    KeyBind openKey(){return open;}
    String networkKey(){return network.isUnset()?Lang.t("未绑定","Unbound"):String.valueOf(network.value.key);}
    void input(){
        if(!open.isUnset()&&Core.input.keyTap(open))toggle();
        if(active&&resource==null&&!network.isUnset()&&Core.input.keyTap(network)){
            var b=world.buildWorld(Core.input.mouseWorldX(),Core.input.mouseWorldY());
            if(b==null||b.team!=player.team()||b.power==null||b.power.graph==null||anchor==b)clearNetwork();
            else {anchor=b;dirty=true;}
        }
    }
    private static float amount(int metric,float expected,float actual){
        float value=switch(metric){case 1->expected;case 2->Math.max(0,expected-actual);default->actual;};
        return Float.isFinite(value)?Math.max(0,value):0;
    }
    void gather(List<Site> sites,PowerGraph grid){
        points.clear();produced=consumed=0;
        for(Site s:sites){
            if(s.live==null&&(!plans||metric==0))continue;
            if(grid!=null&&(s.live==null||s.live.power==null||s.live.power.graph!=grid))continue;
            float a=0,b=0;
            if(resource==null){a=amount(metric,s.powerOut,s.actualPowerOut);b=amount(metric,s.powerIn,s.actualPowerIn);}
            else for(Line l:s.lines)if(l.resource==resource){
                float v=amount(metric,l.supplied?l.accelerated:l.normal,l.actual);
                if(l.input)b+=v;else a+=v;
            }
            if(a+b<=0)continue;
            produced+=a;consumed+=b;
            float off=(s.block.size%2==0?.5f:0);
            points.add(new Point(s.x+off,s.y+off,s.block.size,a,b,s.block.localizedName==null?s.block.name:s.block.localizedName));
        }
    }
    void draw(Projection projection,History history){
        long now=System.nanoTime()/1000000;
        if(anchor!=null&&(!anchor.isValid()||anchor.team!=player.team()||anchor.power==null||anchor.power.graph==null))clearNetwork();
        if(dirty||now>=next){
            PowerGraph grid=anchor==null?null:anchor.power.graph;
            networkLabel=grid==null?Lang.t("全电网","All grids"):Lang.t("电网 #","Grid #")+grid.getID();
            var sites=projection.fieldSites(now,plans&&metric!=0&&grid==null);
            history.apply(sites,History.window());gather(sites,grid);
            map.rebuild(this,points,world.width(),world.height());
            next=now+400;dirty=false;hoverNext=0;
        }
        if(hover&&now>=hoverNext){
            hoverNext=now+100;
            nearby=Core.scene.hasMouse()?"":local(Core.input.mouseWorldX()/tilesize,Core.input.mouseWorldY()/tilesize);
        }
        map.draw(this);
    }
    static String fmt(float v){return Strings.autoFixed(v,Math.abs(v)<.1f?3:2);}
    String local(float x,float y){
        int r=Math.max(1,radius);float a=0,b=0;
        Map<String,Float> top=new HashMap<>();
        for(var p:points){
            float dx=Math.max(0,Math.abs(x-p.x)-p.size*.5f),dy=Math.max(0,Math.abs(y-p.y)-p.size*.5f);
            if(dx*dx+dy*dy>r*r)continue;
            a+=p.produced;b+=p.consumed;
            if(p.consumed>0)top.merge(p.name,p.consumed,Float::sum);
        }
        StringBuilder text=new StringBuilder(Lang.t("[accent]附近 ","[accent]Within ")+r+Lang.t(" 格[]  +",r==1?" tile[]  +":" tiles[]  +")+fmt(a)+"  -"+fmt(b)+" /s");
        top.entrySet().stream().sorted(Map.Entry.<String,Float>comparingByValue().reversed()).limit(3)
           .forEach(e->text.append("\n").append(MapName.format(e.getKey(),1)).append("   -").append(fmt(e.getValue())).append("/s"));
        return text.toString();
    }
}
