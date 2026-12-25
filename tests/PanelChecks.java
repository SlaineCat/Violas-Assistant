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
    private static void positions(Font font){
        var hud=new arc.util.viewport.Viewport(){};
        var ui=new arc.graphics.Camera();ui.resize(800,450);ui.position.set(400,225);ui.update();
        hud.setCamera(ui);hud.setScreenBounds(0,0,1200,675);
        var camera=new arc.graphics.Camera();camera.resize(400,225);camera.position.set(700,900);camera.update();
        var point=hud.unproject(new arc.math.geom.Vec2(900,135));
        PanelDrag.toWorld(point,hud,camera,1200,675);
        eq(point.x,800,"scaled HUD x");eq(point.y,832.5f,"scaled HUD y");
        var space=new LabelSpace();var bounds0=new arc.math.geom.Rect(0,0,500,500);
        var crowded=new java.util.ArrayList<arc.math.geom.Rect>();
        for(int i=0;i<20;i++){
            var rect=new arc.math.geom.Rect(0,0,60,12);space.center(bounds0,rect);
            for(var previous:crowded)check(!rect.overlaps(previous),"large labels share a center");
            crowded.add(rect);
        }
        var overlay=new Overlay();
        var large=sample(89);var local=sample(4);
        large.sites.add(new Site(5,5,0,Blocks.mechanicalDrill,null));
        large.sites.add(new Site(305,305,0,Blocks.mechanicalDrill,null));
        local.sites.add(new Site(65,70,0,Blocks.mechanicalDrill,null));
        var groups=java.util.List.of(large,local);
        overlay.layout(groups,null,java.util.Map.of(),true,font);
        var a=overlay.entries.get(0);var b=overlay.entries.get(1);
        var bounds=a.shape.bounds;
        eq(a.box.x+a.box.width/2,bounds.x+bounds.width/2,"sector center x");
        eq(a.box.y+a.box.height/2,bounds.y+bounds.height/2,"sector center y");
        float home=b.shape.bounds.y+b.shape.bounds.height+9;
        eq(b.box.y,home,"empty space inside distant drill group");
        float x=b.box.x-a.box.width,y=b.box.y;
        overlay.begin(a,a.box.x+2,a.box.y+1);
        overlay.move(x+2-3,y+1,5);eq(a.box.x,x,"snap across gap");
        overlay.move(x+2+3,y+1,5);eq(a.box.x,x,"snap inside edge");
        overlay.move(x+2+9,y+1,5);eq(a.box.x,x+9,"break through snap");
        overlay.finish();overlay.layout(groups,null,java.util.Map.of(),true,font);
        check(a.box.overlaps(b.box),"manual overlap survives refresh");
        check(!b.manual&&b.fixed(),"contact is temporary");
        overlay.begin(a,a.box.x,a.box.y);
        float top=b.box.y+b.box.height;
        overlay.move(b.box.x,top+2,5);eq(a.box.y,top,"vertical snap");
        overlay.move(b.box.x,b.box.y,1000);eq(a.box.y,b.box.y,"push through at extreme zoom");
        overlay.finish();large.hidden=true;overlay.layout(groups,null,java.util.Map.of(),true,font);
        check(!b.fixed(),"no hidden contact");large.hidden=false;
        overlay.reset();overlay.layout(groups,null,java.util.Map.of(),true,font);
        a=overlay.entries.get(0);b=overlay.entries.get(1);
        a.manual=true;a.box.setPosition(b.box.x,home);
        overlay.arrange();check(b.box.y!=home,"visible obstruction");
        large.hidden=true;overlay.layout(groups,null,java.util.Map.of(),true,font);
        check(overlay.entries.size()==1,"hidden excluded from hit and snap");eq(b.box.y,home,"F9 releases old displacement");
        overlay.begin(b,b.box.x,b.box.y);overlay.move(a.box.x,home+a.box.height+2,5);
        eq(b.box.y,home+a.box.height+2,"no hidden snap");
        overlay.reset();check(overlay.entries.isEmpty()&&!overlay.dragging(),"map reset");
    }
    private static void alignment(Font font){
        eq(PanelGrid.snapPixels(),17.5f,"2.5x snap distance");
        var moving=new arc.math.geom.Rect(0,0,80,24);var target=new arc.math.geom.Rect(100,100,100,32);
        var snap=new PanelGrid.Snap();
        snap.start(moving,103,73,5);snap.consider(target);snap.apply(moving);
        eq(moving.x,100,"align left across short gap");eq(moving.y,76,"attach below");
        snap.start(moving,117,134,5);snap.consider(target);snap.apply(moving);
        eq(moving.x,120,"align right");eq(moving.y,132,"attach above");
        snap.start(moving,202,106,7);snap.consider(target);snap.apply(moving);
        eq(moving.x,200,"attach beside");eq(moving.y,108,"align top");
        snap.start(moving,102,8,200);snap.consider(target);snap.apply(moving);
        eq(moving.x,102,"no remote alignment");eq(moving.y,8,"no remote pull");
        snap.start(moving,103,73,0);snap.consider(target);snap.apply(moving);
        eq(moving.x,103,"snap disabled");
        var p=new PanelLayout();var c=sample(9876.5f);p.update(c,false,font,3,1,true);
        float w=p.box.width,h=p.box.height;
        check(w%8==0&&h%8==0&&p.padX>=0&&p.padX<4&&p.padY>=0&&p.padY<4,"whole tile minimum");
        Core.settings.put("va-panel-tiles",false);p.update(c,false,font,3,1,true);
        float rawW=p.box.width,rawH=p.box.height;
        Core.settings.put("va-panel-grid",1);p.update(c,false,font,3,1,true);
        eq(w,p.box.width,"grid enforces tile width");eq(h,p.box.height,"grid enforces tile height");
        eq(w-2*p.padX,rawW,"center horizontal");eq(h-2*p.padY,rawH,"center vertical");
        var second=new PanelLayout();second.update(sample(1),false,font,3,1,true);
        var one=p.columns.get(0);var two=second.columns.get(0);
        eq(p.inset(NAME)+one.offsets[NAME],second.inset(NAME)+two.offsets[NAME],"left aligned names");
        eq(w-p.inset(PERCENT)-one.offsets[PERCENT]-one.widths[PERCENT],
            second.box.width-second.inset(PERCENT)-two.offsets[PERCENT]-two.widths[PERCENT],"right aligned utilization");
        var overlay=new Overlay();c.sites.add(new Site(10,11,0,Blocks.mechanicalDrill,null));
        overlay.layout(java.util.List.of(c),null,java.util.Map.of(),true,font);
        var e=overlay.entries.get(0);eq(e.box.x,PanelGrid.edge(e.box.x),"auto grid x");eq(e.box.y,PanelGrid.edge(e.box.y),"auto grid y");
        overlay.begin(e,e.box.x,e.box.y);overlay.move(-10,41,5);overlay.finish();
        eq(e.box.x,-12,"negative grid x");eq(e.box.y,44,"grid y");
        var area=PanelGrid.bounds(e.box,3,new arc.math.geom.Rect());
        eq(area.x,e.box.x-24,"grid left margin");eq(area.y,e.box.y-24,"grid bottom margin");
        eq(area.width,e.box.width+48,"grid spans full width");eq(area.height,e.box.height+48,"grid spans full height");
        eq(PanelGrid.reach(0,40),40,"outward normal");eq(PanelGrid.reach(24,40),32,"rounded 3-4-5 corner");
        eq(PanelGrid.reach(40,40),0,"no square corner");eq(PanelGrid.reach(48,40),0,"outside radius");
        eq(PanelGrid.weight(0,64),1,"grid center");eq(PanelGrid.weight(64,64),0,"grid rim");
        check(PanelGrid.weight(60,64)>0&&PanelGrid.weight(60,64)<1,"grid edge fade");
        eq(Overlay.leaderAlpha(8,0),1,"near line");eq(Overlay.leaderAlpha(48,64),0,"far diagonal line");
        check(Overlay.leaderAlpha(64,0)>0&&Overlay.leaderAlpha(64,0)<1,"leader tapers");
        var space=new LabelSpace();space.grid=true;
        for(int i=0;i<15;i++){
            var b=new arc.math.geom.Rect(0,0,88,32);space.place(e.shape.bounds,b,false);
            eq(b.x,PanelGrid.edge(b.x),"collision grid x");eq(b.y,PanelGrid.edge(b.y),"collision grid y");
        }
        Viola.defaults();
    }
    private static void fixedAfterJoin(Font font){
        var groups=new Groups();var memory=new PanelMemory(groups);var overlay=new Overlay(null,memory);
        var a=new Site(6,6,0,Blocks.graphitePress,building(Blocks.graphitePress));a.factory=true;
        var b=new Site(206,206,0,Blocks.multiPress,building(Blocks.multiPress));b.factory=true;
        var sites=java.util.List.of(a,b);memory.apply(sites,1);
        var split=groups.group(sites,3);overlay.layout(split,null,java.util.Map.of(),true,font);
        var e=overlay.entries.get(0);overlay.begin(e,e.box.x,e.box.y);overlay.move(17.5f,77.25f,0);overlay.finish();
        groups.join(split.get(0),b);var merged=groups.group(java.util.List.of(b,a),3);
        overlay.layout(merged,null,java.util.Map.of(),true,font);e=overlay.entries.get(0);
        check(e.large()&&e.manual,"F3 beats cross-map centering");
        eq(e.box.x,17.5f,"F3 changed first member");eq(e.box.y,77.25f,"F3 vertical position");
        groups.toggle(merged.get(0));overlay.layout(merged,null,java.util.Map.of(),true,font);
        groups.toggle(merged.get(0));Core.settings.put("va-panel-grid",1);
        overlay.layout(merged,null,java.util.Map.of(),false,font);e=overlay.entries.get(0);
        eq(e.box.x,17.5f,"F9 and grid switch preserve exact X");eq(e.box.y,77.25f,"F9 and grid switch preserve exact Y");
        Viola.defaults();
    }
    private static void drawCopy(Overlay overlay,Font font){
        var batch=Core.batch;var atlas=Core.atlas;
        class Capture extends Batch {
            boolean fail;int glyphs;
            @Override protected void draw(arc.graphics.Texture t,float[] v,int off,int n){
                if(fail)throw new IllegalStateException("fixture");
                glyphs+=n;
            }
            @Override protected void draw(TextureRegion r,float x,float y,float ox,float oy,float w,float h,float rotation){}
            @Override protected void flush(){}
        }
        var capture=new Capture();float sy=font.getScaleY();boolean integer=font.usesIntegerPositions();
        try{
            Core.batch=capture;Core.atlas=new TextureAtlas(){{white=new AtlasRegion();}};
            var element=new SelectionHud(overlay);
            check(element.touchable==arc.scene.event.Touchable.disabled,"HUD is click-through");
            Draw.trans(new arc.math.Mat().translate(6,7));var before=Draw.trans().val.clone();
            font.getData().setScale(1.5f);font.setUseIntegerPositions(true);
            element.render(overlay.focus,font,1920,1080,1,0);
            check(capture.glyphs>0,"HUD draws actual measured glyphs");
            capture.fail=true;
            try{element.render(overlay.focus,font,1920,1080,1,0);throw new AssertionError("expected draw failure");}
            catch(IllegalStateException expected){check("fixture".equals(expected.getMessage()),"synthetic draw failure");}
            check(java.util.Arrays.equals(before,Draw.trans().val)&&font.usesIntegerPositions(),"restore scene after drawing");
            eq(font.getScaleY(),1.5f,"restore outline font scale");
        }finally{font.getData().setScale(sy);font.setUseIntegerPositions(integer);Core.batch=batch;Core.atlas=atlas;}
    }
    private static void follow(Font font){
        var overlay=new Overlay();var c=sample(74);c.sites.add(new Site(7,8,0,Blocks.mechanicalDrill,null));
        var groups=java.util.List.of(c);var alerts=java.util.Map.<Integer,Threats.Alert>of();
        overlay.layout(groups,c,alerts,true,font);
        var e=overlay.entries.get(0);var box=e.box;var original=new arc.math.geom.Rect().set(box);
        check(overlay.entries.size()==1&&overlay.focus==e.layout,"one world entry; HUD shares selected layout");
        var hud=new arc.math.geom.Rect();var mat=new arc.math.Mat();
        float scale=SelectionHud.place(box,2560,1440,1.5f,10,hud);
        eq(hud.x+hud.width/2,1280,"centered on screen");
        check(hud.y+hud.height<=1440-10-36*1.5f&&hud.y>0,"clear native pause strip and safe inset");
        SelectionHud.transform(mat,box,hud,scale);
        var from=new arc.math.geom.Vec2(box.x,box.y).mul(mat);
        eq(from.x,hud.x,"map origin to HUD x");eq(from.y,hud.y,"map origin to HUD y");
        float x=hud.x,y=hud.y;
        box.setPosition(-10000,30000);SelectionHud.place(box,2560,1440,1.5f,10,hud);
        eq(hud.x,x,"offscreen cluster keeps HUD x");eq(hud.y,y,"offscreen cluster keeps HUD y");
        drawCopy(overlay,font);
        check(box.x==-10000&&box.y==30000,"HUD draw never repositions world box");
        box.set(original);overlay.layout(groups,null,alerts,true,font);
        check(overlay.focus==null&&box.equals(original),"clear selection leaves world position");
        c.hidden=true;overlay.layout(groups,c,alerts,true,font);check(overlay.focus==null,"F9 no mirror");
        c.hidden=false;overlay.layout(groups,c,alerts,true,font);overlay.reset();check(overlay.focus==null,"reset removes stale selection");
        SelectionHud.place(new arc.math.geom.Rect(20,20,1800,600),800,480,2,0,hud);
        check(hud.x>=0&&hud.y>=0&&hud.width<=800&&hud.y+hud.height<=480-72,"wide multi-column layout fits");
    }
    static void run(){
        Viola.defaults();var f=font();var layout=new PanelLayout();positions(f);alignment(f);fixedAfterJoin(f);follow(f);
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
