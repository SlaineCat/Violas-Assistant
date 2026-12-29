package viola;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.*;
import arc.math.geom.Rect;
import arc.util.Align;
import arc.util.Strings;
import mindustry.gen.Icon;
import mindustry.graphics.Pal;
import java.util.*;

/** Each factory owns a measured grid. Only the electricity footer spans factories. */
final class PanelLayout {
    private static final Color heatColor=Color.valueOf("ffa36b"),powerColor=Color.valueOf("ffad36");
    static final int SIGN=0,NAME=1,EXPECTED=2,UNIT=3,ACTUAL=4,VALUE=5,SUFFIX=6,WORK=7,PERCENT=8,N=9;
    private static final float step=1.65f;
    private static final float[] gaps={0,.28f,.62f,.04f,.64f,.32f,.04f,.68f,.32f};
    final List<Column> columns=new ArrayList<>();
    final Column footer=new Column();
    private float footerHeight,peakHeight,peakWidth;
    float padX,padY;
    private boolean tileSize;
    final Rect box=new Rect();
    final Color accent=new Color();
    private Flow.Cluster previous;
    private boolean actual,selected,joined;
    private int names,numbers,units;
    private float unit,alpha,scale;
    private Font previousFont;
    private boolean invalidate;
    private String structure="";
    static String rate(float value){return Strings.autoFixed(value,value!=0&&Math.abs(value)<.1f?3:2);}
    private static String efficiency(float ratio){return Math.round(Math.max(0,Math.min(1,ratio))*100f)+"%";}
    private String tint(Color color,String text){return "[#"+new Color(color).a(alpha)+"]"+text+"[]";}
    static final class Cell {
        final GlyphLayout glyph=new GlyphLayout();String text;
        void set(Font font,String value,float alpha,boolean invalidate){
            if(!invalidate&&value.equals(text))return;
            text=value;glyph.setText(font,text,new Color(Color.white).a(alpha),0,Align.left,false);
        }
    }
    static final class Row {
        final Cell[] cells=new Cell[N];final Cell heading=new Cell();
        TextureRegion icon;float y;boolean power,title;
        void put(Font f,int i,String text,float alpha,boolean invalidate){
            if(text.isEmpty()){if(cells[i]!=null)cells[i].text=null;return;}
            if(cells[i]==null)cells[i]=new Cell();cells[i].set(f,text,alpha,invalidate);
        }
    }
    static final class Column {
        final List<Row> rows=new ArrayList<>();
        final float[] widths=new float[N],offsets=new float[N];
        int count;float width,cursor,divider;
        void reset(float u,boolean forget){
            count=0;cursor=.325f*u;divider=0;
            if(forget){width=0;Arrays.fill(widths,0);}
        }
        Row next(float u,TextureRegion icon,boolean title,boolean power){
            if(count==rows.size())rows.add(new Row());Row r=rows.get(count++);
            r.icon=icon;r.power=power;r.title=title;r.y=cursor+step*.5f*u;cursor+=step*u;return r;
        }
        void measure(float u){
            for(int k=0;k<count;k++){
                Row r=rows.get(k);
                if(r.title){width=Math.max(width,r.heading.glyph.width+3*u);continue;}
                for(int i=0;i<N;i++){
                    Cell cell=r.cells[i];if(cell!=null&&cell.text!=null)widths[i]=Math.max(widths[i],cell.glyph.width+((i==UNIT||i==SUFFIX)?.45f*u:0));
                }
            }
        }
        void finish(float u){
            float x=2.18f*u;
            for(int i=0;i<N;i++){
                if(widths[i]>0)x+=gaps[i]*u;
                offsets[i]=x;x+=widths[i];
            }
            width=Math.max(width,x+.78f*u);
        }
    }
    private void title(Column c,Font font,String text,TextureRegion icon){
        c.next(unit,icon,true,false).heading.set(font,tint(Pal.accent,text),alpha,invalidate);
    }
    private void row(Column c,Font font,TextureRegion icon,Color color,String name,boolean input,
                     String expected,String actualValue,String work,boolean perSecond,boolean power){
        Row r=c.next(unit,icon,false,power);
        String suffix=perSecond?"/s":"";
        boolean measured=!actualValue.isEmpty();
        r.put(font,SIGN,expected.isEmpty()?"":tint(color,input?"-":"+"),alpha,invalidate);
        r.put(font,NAME,tint(color,MapName.format(name,alpha)),alpha,invalidate);
        r.put(font,EXPECTED,expected+(joined?suffix:""),alpha,invalidate);
        r.put(font,UNIT,joined?"":suffix,alpha,invalidate);
        r.put(font,ACTUAL,measured?Lang.t("实际","Actual"):"",alpha,invalidate);
        r.put(font,VALUE,actualValue+(measured&&joined?suffix:""),alpha,invalidate);
        r.put(font,SUFFIX,measured&&!joined?suffix:"",alpha,invalidate);
        r.put(font,WORK,work.isEmpty()?"":Lang.t("运行率","Utilization"),alpha,invalidate);
        r.put(font,PERCENT,work,alpha,invalidate);
    }
    private void powerRow(Font font,boolean input,float expected,float measured,boolean live){
        row(footer,font,Icon.power==null?null:Icon.power.getRegion(),powerColor,Lang.t("电力","Power"),input,rate(expected),live?rate(measured):"","",true,true);
    }
    private final Cell warning=new Cell();
    private int risk;
    int warningFlags(){return risk;}
    static String warningText(int flags){
        return switch(flags){
            case DangerMap.GUN->Lang.t("进入敌方炮塔射程","In enemy turret range");
            case DangerMap.DROP->Lang.t("进入敌方出生点范围","In enemy spawn zone");
            default->Lang.t("进入敌方炮塔射程及出生点范围","In enemy turret range and spawn zone");
        };
    }
    void update(Flow.Cluster cluster,boolean selected,Font font,float unit,float alpha,boolean actual){
        update(cluster,selected,font,unit,alpha,actual,0);
    }
    void update(Flow.Cluster cluster,boolean selected,Font font,float unit,float alpha,boolean actual,int flags){
        boolean group=Core.settings.getBool("va-join-unit",false);
        names=Core.settings.getInt("va-align-name",0);numbers=Core.settings.getInt("va-align-value",2);units=Core.settings.getInt("va-align-unit",0);
        boolean resize=previousFont!=font||scale!=font.getScaleX()||this.unit!=unit||actual!=this.actual||joined!=group;
        resize|=risk!=flags;risk=flags;
        invalidate=resize||this.alpha!=alpha;
        boolean tiles=!cluster.panels.isEmpty()&&(PanelGrid.enabled()||Core.settings.getBool("va-panel-tiles",true));
        if(!invalidate&&previous==cluster&&this.selected==selected&&tiles==tileSize)return;
        tileSize=tiles;
        previous=cluster;previousFont=font;scale=font.getScaleX();joined=group;
        this.actual=actual;this.selected=selected;this.unit=unit;this.alpha=alpha;
        StringBuilder key=new StringBuilder();
        for(var p:cluster.panels)key.append(p.block==null?"*":p.block.name).append(';');
        if(!structure.contentEquals(key)){structure=key.toString();resize=true;}
        if(resize)peakWidth=peakHeight=0;
        int count=0;float height=0,width=0;
        Flow.Line primary=null;boolean multi=cluster.panels.size()>1;
        for(Flow.Panel p:cluster.panels){
            if(p.block==null&&p.lines.isEmpty()&&p.heat==0)continue;
            if(count==columns.size())columns.add(new Column());
            Column c=columns.get(count++);c.reset(unit,resize);
            boolean factory=p.block!=null,live=actual&&p.built;
            if(multi)title(c,font,factory?MapName.format(MapName.raw(Groups.displayType(p.block)),alpha):Lang.t("采集","Extraction"),factory?p.block.uiIcon:null);
            if(p.terrainSites>0){
                String terrain=p.terrainSites>1?Lang.t("地形效能合计","Total terrain efficiency"):Lang.t("地形效能","Terrain efficiency");
                title(c,font,terrain+" "+rate(p.terrain*100)+"%",!multi&&factory?p.block.uiIcon:null);
            }
            boolean first=true;
            for(int section=0;section<2;section++){
                if(section==1){
                    boolean inputs=!p.lines.isEmpty()&&p.lines.get(p.lines.size()-1).input;
                    if(!first&&(inputs||p.heat!=0)){c.divider=c.cursor+.2f*unit;c.cursor+=.4f*unit;}
                    if(p.heat!=0){
                        row(c,font,null,heatColor,Lang.t("热量","Heat"),p.heat>0,rate(Math.abs(p.heat)),live?rate(Math.abs(p.actualHeat)):"",
                            live&&factory&&first?efficiency(p.efficiency):"",false,false);first=false;
                    }
                }
                for(Flow.Line line:p.lines){
                    if(line.input!=(section==1))continue;
                    if(primary==null||primary.input&&!line.input)primary=line;
                    Color color=new Color(Overlay.color(line.resource)).lerp(Color.white,.24f);
                    float light=.213f*color.r+.715f*color.g+.072f*color.b;
                    if(light<.60f)color.lerp(Color.white,(.60f-light)/(1-light));
                    String expected=Overlay.rateNumber(line,p.planned,alpha);
                    row(c,font,line.resource.uiIcon,color,MapName.raw(line.resource),line.input,expected,
                        live?rate(line.actual):"",live&&(factory?first:!line.input)?efficiency(factory?p.efficiency:line.efficiency()):"",true,false);
                    first=false;
                }
            }
            if(first&&factory){
                row(c,font,p.block.uiIcon,Pal.accent,multi?Lang.t("运行状态","Status"):MapName.raw(Groups.displayType(p.block)),false,"","",live?efficiency(p.efficiency):"",false,false);
            }
            c.measure(unit);height=Math.max(height,c.cursor+.325f*unit);
        }
        while(columns.size()>count)columns.remove(columns.size()-1);
        accent.set(primary==null?Pal.accent:MapName.first(primary.resource,Overlay.color(primary.resource))).lerp(Color.white,selected?.52f:.14f);
        footer.reset(unit,resize);
        if(cluster.powerOut!=0||cluster.actualPowerOut!=0)powerRow(font,false,cluster.powerOut,cluster.actualPowerOut,actual&&cluster.built);
        if(cluster.powerIn!=0||cluster.actualPowerIn!=0)powerRow(font,true,cluster.powerIn,cluster.actualPowerIn,actual&&cluster.built);
        footerHeight=footer.count>0?2.3f*unit:0;
        if(footer.count>0){
            footer.measure(unit);
            if(count>0)for(int i=0;i<WORK;i++){
                float[] first=columns.get(0).widths;
                first[i]=footer.widths[i]=Math.max(first[i],footer.widths[i]);
            }
            footer.finish(unit);
        }
        for(Column c:columns){c.finish(unit);width+=c.width;}
        if(footer.count>0)width=Math.max(width,footer.count*footer.width);
        if(risk!=0){
            warning.set(font,tint(powerColor,mindustry.gen.Iconc.warning+" "+warningText(risk)),alpha,invalidate);
            width=Math.max(width,warning.glyph.width+unit*1.7f);height+=unit*2.15f;
        }
        // A nearby production header can carry the text for these independent outlines.
        if(count==0&&(risk!=0||footer.count==0))accent.set(powerColor);
        // Measure unrounded content, then pad once around the entire grid (including the footer).
        peakWidth=Math.max(peakWidth,width);
        peakHeight=Math.max(peakHeight,height+footerHeight);
        box.setSize(tiles?PanelGrid.size(peakWidth):peakWidth,tiles?PanelGrid.size(peakHeight):peakHeight);
        padX=(box.width-width)*.5f;padY=(box.height-height-footerHeight)*.5f;
    }
    static float offset(int alignment,float free){return alignment==2?free:alignment==1?free*.5f:0;}
    // For a single table, put rounding slack in the gutters, not between the outer
    // columns and the frame. Aligned frames then share icon/name and right edges.
    float inset(int column){
        if(!tileSize||columns.size()!=1||footer.count>1)return padX;
        if(column<=NAME)return 0;
        if(column>=WORK||columns.get(0).widths[WORK]==0)return 2*padX;
        return padX;
    }
    private void drawRow(Font font,Column c,Row r,float x,float cy){
        if(r.icon!=null){
            float size=unit*1.35f/Math.max(1,Math.max(r.icon.width,r.icon.height));
            Draw.color(r.power?powerColor:Color.white,alpha);
            Draw.rect(r.icon,x+(r.title?0:inset(SIGN)-padX)+unit*1.2f,cy,size*r.icon.width,size*r.icon.height);
        }
        Draw.color(Color.white,alpha);
        if(r.title){glyph(font,r.heading.glyph,x+unit*2.18f,cy+r.heading.glyph.height*.5f);return;}
        for(int i=0;i<N;i++){
            Cell cell=r.cells[i];if(cell==null||cell.text==null)continue;
            int align=switch(i){case NAME->names;case SIGN->1;case UNIT,SUFFIX->units;case EXPECTED,VALUE,PERCENT->numbers;default->0;};
            float room=c.widths[i]-cell.glyph.width;
            glyph(font,cell.glyph,x-padX+inset(i)+c.offsets[i]+offset(align,room),cy+cell.glyph.height*.5f);
        }
    }
    private final Color tintColor=new Color();
    private float fade=1;
    private void glyph(Font font,GlyphLayout glyph,float x,float y){
        if(fade==1){font.draw(glyph,x,y);return;}
        var cache=font.getCache();cache.setText(glyph,x,y);
        cache.tint(tintColor.set(Color.white).a(fade));cache.draw();
    }
    float fontScale(){return scale;}
    void draw(Font font){draw(font,1);}
    void draw(Font font,float amount){
        if(box.width<=0)return;
        amount=previous.panelAlpha(amount);
        if(amount>0){
            float saved=alpha;fade=amount;alpha*=amount;
            try{drawContent(font);}finally{alpha=saved;fade=1;}
        }
        if(amount<1&&risk!=0){
            float h=unit*2.15f;
            float top=box.y+box.height-padY;
            Draw.color(Overlay.panel,alpha*.86f);Fill.crect(box.x,top-h,box.width,h);
            Draw.color();font.draw(warning.glyph,box.x+(box.width-warning.glyph.width)/2,top-h/2+warning.glyph.height/2);
        }
    }
    private void drawContent(Font font){
        Draw.color(Overlay.panel,alpha*.86f);Fill.rect(box);Draw.color(accent,alpha);
        if(selected){Lines.stroke(.45f);Lines.rect(box);}else Fill.crect(box.x,box.y,.42f,box.height);
        float start=box.x+padX,x=start,top=box.y+box.height-padY,bottom=box.y+padY;
        if(risk!=0){
            if(fade==1){Draw.color();font.draw(warning.glyph,box.x+(box.width-warning.glyph.width)/2,top-1.075f*unit+warning.glyph.height/2);}
            top-=unit*2.15f;
        }
        for(Column c:columns){
            Draw.color(accent,alpha*.58f);
            if(x>start)Fill.crect(x,bottom+footerHeight+.3f*unit,.1f*unit,top-bottom-footerHeight-.6f*unit);
            if(c.divider>0)Fill.crect(x+.55f*unit,top-c.divider,c.width-1.1f*unit,.08f*unit);
            for(int i=0;i<c.count;i++){Row r=c.rows.get(i);drawRow(font,c,r,x,top-r.y);}
            x+=c.width;
        }
        if(footer.count>0){
            float y=bottom+footerHeight;Draw.color(accent,alpha*.58f);
            Fill.crect(start+.55f*unit,y,box.width-2*padX-1.1f*unit,.08f*unit);
            for(int i=0;i<footer.count;i++)drawRow(font,footer,footer.rows.get(i),start+i*footer.width,y-1.15f*unit);
        }
    }
}
