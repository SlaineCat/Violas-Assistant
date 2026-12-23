package viola;
import arc.Core;
import arc.graphics.g2d.*;
import mindustry.content.*;
import static viola.Flow.*;
import static viola.PanelLayout.*;
import static viola.FactoryChecks.*;

/** Shape markup with the real Arc layout engine and a synthetic atlas-free font. */
final class PanelChecks {
    static Font font(){
        var data=new Font.FontData();data.markupEnabled=true;data.lineHeight=10;data.capHeight=8;data.spaceXadvance=4;
        var font=new Font(data,new TextureRegion(),false);
        for(char c=32;c<127;c++){
            var g=new Font.Glyph();g.width=g.xadvance=c=='1'?3:6;g.height=8;g.id=c;data.setGlyph(c,g);
        }
        data.missingGlyph=data.getGlyph('M');return font;
    }
    static Cluster sample(float value){
        var cluster=new Cluster();var p=new Panel();cluster.panels.add(p);p.built=cluster.built=true;
        p.lines.add(new Line(Items.lead,false,1,1,value,false));p.lines.add(new Line(Liquids.water,true,450,450,1,false));
        cluster.powerIn=60;cluster.actualPowerIn=50;return cluster;
    }
    static void run(){
        Viola.defaults();var f=font();var layout=new PanelLayout();
        var empty=new Cluster();layout.update(empty,false,f,8,1,true,3);
        check(layout.box.width>0&&layout.box.height>0&&layout.columns.isEmpty(),"non-factory warning");
        layout.update(empty,false,f,8,1,true,0);check(layout.box.width==0&&layout.box.height==0,"clear warning");
        var production=sample(50);layout.update(production,false,f,8,1,true);
        float normal=layout.box.height;layout.update(production,false,f,8,1,true,1);
        check(layout.box.height>normal&&layout.footer.count==1,"warning above production");
        layout.update(production,false,f,8,1,true,0);eq(layout.box.height,normal,"restore header");
        layout=new PanelLayout(); // previous fixture has already allocated reusable live cells
        var power=new Cluster();layout.update(power,false,f,8,1,true);check(layout.footer.count==0,"no power");
        power.powerIn=60;power.powerOut=100;layout.update(power,true,f,8,1,true);
        check(layout.footer.count==2&&layout.footer.rows.get(0).cells[ACTUAL]==null,"planned shared power");
        power.built=true;layout.update(power,false,f,8,1,true);
        check(layout.footer.rows.get(1).cells[ACTUAL]!=null,"live power");
        String old=Items.lead.localizedName;
        try{
            Items.lead.localizedName="[#84a94bff]酸液[]";
            layout.update(sample(1234.56f),false,f,8,1,true);
            var c=layout.columns.get(0);var row=c.rows.get(0);
            float width=layout.box.width,actualX=c.offsets[ACTUAL];
            var plain=new GlyphLayout(f,"酸液");eq(row.cells[NAME].glyph.width,plain.width,"no literal color codes");
            check(row.cells[NAME].text.contains("[#84a94bff]酸液[]"),"map RGBA preserved");
            check(MapName.format("[#89e8b699]酸性气体[]",.5f).startsWith("[#89e8b64c]"),"map alpha multiplied");
            check(MapName.format("[#ff4411]A",1).endsWith("A[]"),"close tag");
            check(MapName.format("[literal]",1).equals("[[literal]"),"unknown markup literal");
            for(int j=0;j<WORK;j++)eq(c.offsets[j],layout.footer.offsets[j],"shared footer column");
            check(c.offsets[WORK]>=c.offsets[SUFFIX]+c.widths[SUFFIX],"work after suffix");
            layout.update(sample(1),false,f,8,1,true);
            eq(width,layout.box.width,"never shrink on numeric changes");eq(actualX,c.offsets[ACTUAL],"actual stable");
            eq(offset(0,12),0,"left");eq(offset(1,12),6,"center");eq(offset(2,12),12,"right");
            Core.settings.put("va-join-unit",true);layout.update(sample(1),false,f,8,1,true);
            check(row.cells[VALUE].text.endsWith("/s")&&row.cells[SUFFIX].text==null,"joined unit");
            check(layout.box.width<width,"reset on layout change");
        }finally{Items.lead.localizedName=old;Viola.defaults();}
        System.out.println("PASS: RGBA, independent aligned cells, peak widths, unit grouping, electricity footer");
    }
}
