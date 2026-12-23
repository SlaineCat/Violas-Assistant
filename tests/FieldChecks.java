package viola;

import arc.math.geom.Rect;
import java.util.*;
import mindustry.content.*;
import mindustry.world.blocks.power.PowerGraph;
import static viola.FactoryChecks.*;
import static viola.Flow.*;

final class FieldChecks {
    static float sum(float[] data){double v=0;for(float a:data)v+=a;return (float)v;}
    private static void title(){
        var bind=new arc.input.KeyBind("test-field",arc.input.KeyCode.backslash,"viola"){};
        String prefix="[accent]资源流场[] · 电力  [lightgray]";
        check(FieldUI.hudTitle("资源流场","电力",bind).equals(prefix+arc.input.KeyCode.backslash+"[]"),"field title default");
        bind.value=new arc.input.KeyBind.Axis(arc.input.KeyCode.f4);
        check(FieldUI.hudTitle("资源流场","电力",bind).equals(prefix+arc.input.KeyCode.f4+"[]"),"live rebind");
        bind.value=new arc.input.KeyBind.Axis(arc.input.KeyCode.unset);
        check(FieldUI.hudTitle("资源流场","电力",bind).equals(prefix+"未绑定[]"),"unset field key");
    }
    static void run(){
        title();
        FieldState s=new FieldState();FieldMap map=new FieldMap();
        List<FieldState.Point> spots=List.of(new FieldState.Point(0,0,1,5,0,"A"),new FieldState.Point(10.5f,10.5f,4,8,4,"B"));
        for(int r:new int[]{0,1,5,8,16,32}){
            s.radius=r;s.mode=0;map.rebuild(s,spots,36,36);eq(sum(map.plus),13,"conserve production at edge");eq(sum(map.minus),4,"conserve demand");
            check(map.green.size>0&&map.red.size>0,"independent contours "+r);
            for(int i=0;i<map.green.size;i++)check(Float.isFinite(map.green.get(i)),"finite segments");
        }
        s.radius=0;s.mode=3;map.rebuild(s,spots,36,36);eq(sum(map.plus),9,"local net");eq(sum(map.minus),0,"net sign");
        s.mode=1;map.rebuild(s,spots,36,36);eq(sum(map.minus),0,"produce only");
        s.mode=2;map.rebuild(s,spots,36,36);eq(sum(map.plus),0,"consume only");
        map.rebuild(s,List.of(),36,36);eq(s.peak,0,"cleared field");
        var a=building(Blocks.multiPress);var b=building(Blocks.multiPress);
        a.power.graph=new PowerGraph(false);b.power.graph=new PowerGraph(false);
        Site x=new Site(10,10,0,a.block,a),y=new Site(20,20,0,b.block,b),z=new Site(26,26,0,a.block,null);
        for(var t:List.of(x,y,z)){t.powerIn=100;t.actualPowerIn=t.live==null?0:70;t.lines.add(new Line(Items.graphite,false,4,4,t.live==null?0:3,false));}
        s.plans=true;s.gather(List.of(x,y,z),a.power.graph);eq(s.consumed,70,"network filtering");
        s.metric=1;s.gather(List.of(x,y,z),null);eq(s.consumed,300,"planned demand");
        s.metric=2;s.gather(List.of(x,y,z),null);eq(s.consumed,160,"shortfall");
        s.resource=Items.graphite;s.metric=0;s.gather(List.of(x,y,z),null);eq(s.produced,6,"physical output");
        check(s.local(10,10).contains("+3"),"unblurred area");
        Site turret=new Site(10,10,0,Blocks.meltdown,null);Projection.extraPower(turret);check(turret.powerIn>0,"non-factory demand");
        check(!Projection.electrical(Blocks.battery),"exclude battery storage");
        Checks.ground(Blocks.magmarock,Blocks.air);
        var heat=plan(Blocks.thermalGenerator);var silicon=plan(Blocks.siliconCrucible);
        check(heat.terrain>0&&silicon.terrain>1,"thermal and crucible terrain");
        var active=new Site(14,10,0,silicon.block,building(silicon.block));active.factory=true;active.terrain=1.5f;active.work=1.8f;
        var group=new Groups().group(List.of(active,silicon),3).get(0).panels.get(0);
        eq(group.terrain,1.5f+silicon.terrain,"terrain sum");eq(group.efficiency,1,"bounded work");
        Checks.ground(Blocks.sand,Blocks.air);Site oil=new Site(10,10,0,Blocks.oilExtractor,null);new Rates().sample(oil,oil.lines);check(oil.terrain>=0,"oil terrain");
        LabelSpace space=new LabelSpace();List<Rect> buildings=new ArrayList<>(),labels=new ArrayList<>();
        for(int i=0;i<120;i++){
            Rect bounds=new Rect(32*(i%15),32*(i/15),24,24);buildings.add(bounds);space.reserve(bounds);
        }
        for(Rect bounds:buildings){
            Rect label=new Rect(0,0,84,15);space.place(bounds,label,false);
            for(Rect other:labels)check(!label.overlaps(other),"no label overlap");
            for(Rect other:buildings)check(!label.overlaps(other),"no building overlap");labels.add(label);
        }
        space.clear();for(Rect rect:buildings)space.reserve(rect);
        for(int i=0;i<labels.size();i++){
            Rect l=labels.get(i);float ax=l.x,ay=l.y;space.place(buildings.get(i),l,true);eq(ax,l.x,"stable x");eq(ay,l.y,"stable y");
        }
        System.out.println("PASS: fields, edge conservation, contours, power networks, terrain, uptime, 120 labels");
    }
}
