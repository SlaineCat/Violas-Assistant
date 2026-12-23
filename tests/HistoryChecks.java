package viola;

import arc.Core;
import java.io.*;
import java.util.*;
import mindustry.content.*;
import static viola.Flow.*;
import static viola.FactoryChecks.*;

final class HistoryChecks {
    static void run(){
        History h=new History();
        check(History.window()==50,"10s default");
        check(!h.due(11)&&!h.due(0)&&h.due(1),"sample timing");
        var owner=building(Blocks.multiPress);
        var working=new Site(10,10,0,owner.block,owner);working.factory=true;
        var sites=List.of(working);
        for(int i=0;i<310;i++){
            working.lines.clear();working.work=i<305?0:1;working.actualPowerIn=60*working.work;
            working.lines.add(new Line(Items.graphite,false,2,2,2*working.work,false));h.record(sites,1,50);
        }
        h.apply(sites,50);eq(working.work,.1f,"10s average");eq(working.lines.get(0).actual,.2f,"output mean");
        h.apply(sites,5);eq(working.work,1,"1s average");eq(working.actualPowerIn,60,"power mean");
        h.apply(sites,300);eq(working.work,1f/60,"60s average");h.apply(sites,50);
        try{
            var bytes=new ByteArrayOutputStream();h.write(new DataOutputStream(bytes));
            var restored=new History();check(!restored.writeNet(),"no network");
            restored.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())),bytes.size());
            restored.restore(sites,1,50);working.work=1;restored.apply(sites,50);eq(working.work,.1f,"resume");
            working.work=0;restored.record(sites,1,50);restored.apply(sites,50);eq(working.work,.098f,"replace saved average");
            Core.settings.put("va-history",false);restored.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())),bytes.size());
            check(!restored.waiting(),"optional history");Core.settings.put("va-history",true);
            mindustry.Vars.state.set(mindustry.core.GameState.State.playing);
            mindustry.io.SaveVersion.addCustomChunk("va-test",h);
            var codec=mindustry.io.SaveIO.getSaveWriter();
            var game=new ByteArrayOutputStream();codec.writeCustomChunks(new DataOutputStream(game),false);
            h.discard();codec.readCustomChunks(new DataInputStream(new ByteArrayInputStream(game.toByteArray())));
            check(h.waiting(),"game serializer chunk");h.restore(sites,1,50);h.apply(sites,50);
            eq(working.work,.1f,"game serializer restored mean");
            var network=new ByteArrayOutputStream();codec.writeCustomChunks(new DataOutputStream(network),true);
            check(network.size()<game.size(),"network excludes history");
            mindustry.Vars.state.set(mindustry.core.GameState.State.menu);
        }catch(IOException e){throw new AssertionError(e);}
        var g=new Groups();
        var solar=sample(new Site(2,2,0,Blocks.solarPanel,null));
        var big=sample(new Site(5,2,0,Blocks.largeSolarPanel,null));
        check(g.group(List.of(solar),3).get(0).panels.get(0).block==Blocks.solarPanel,"small solar icon");
        for(var pair:List.of(List.of(solar,big),List.of(big,solar))){
            var solarGroups=g.group(pair,3);
            check(solarGroups.size()==1&&solarGroups.get(0).panels.size()==1,"one solar column");
            var column=solarGroups.get(0).panels.get(0);
            check(column.block==Blocks.largeSolarPanel&&Groups.displayType(column.block)==Blocks.solarPanel,"large icon, shared name");
            eq(solarGroups.get(0).powerOut,solar.powerOut+big.powerOut,"solar power preserved");
        }
        g.detach(big);check(g.group(List.of(solar,big),3).size()==2,"manual solar split");g.clear();
        var small=sample(new Site(6,10,0,Blocks.graphitePress,null));
        var large=sample(new Site(14,10,0,Blocks.multiPress,null));
        working.work=1;working.powerIn=large.powerIn;
        var cs=g.group(List.of(working,large,small),3);check(cs.size()==2,"press types split");
        var combined=cs.get(0);check(combined.built&&combined.panels.get(0).planned,"mixed phase");
        eq(combined.panels.get(0).efficiency,1,"only completed factories");
        g.join(combined,small);combined=g.group(List.of(working,small,large),3).get(0);
        check(combined.panels.size()==2,"two factory columns");eq(combined.powerIn,2*large.powerIn,"cluster power");
        var drill=new Site(20,20,0,Blocks.pneumaticDrill,building(Blocks.pneumaticDrill));
        var plan=new Site(23,20,0,Blocks.pneumaticDrill,null);
        drill.lines.add(new Line(Items.lead,false,2,4,2,false));plan.lines.add(new Line(Items.lead,false,2,4,0,false));
        var ore=g.group(List.of(drill,plan),3).get(0).totals.get(0);
        eq(ore.normal,4,"include planned expected");eq(ore.efficiency(),1,"exclude planned efficiency");
        Factories.utilities(drill);check(drill.lines.size()==1,"empty booster");
        drill.live.liquids.add(Liquids.water,1);Factories.utilities(drill);row(drill,Liquids.water,true);
        var bounds=new arc.math.geom.Rect(10,20,24,16);var label=new arc.math.geom.Rect(0,0,100,15);
        Overlay.anchor(bounds,label);eq(label.x,-28,"allow clipping");eq(label.y,45,"top anchor");
        label.width=60;Overlay.anchor(bounds,label);eq(label.x+label.width/2,22,"center stable");
        PanelChecks.run();
        System.out.println("PASS: fixed world anchor and shared power footer");
        if(arc.util.OS.isWindows){
            mindustry.Vars.headless=false;
            var bind=mindustry.input.Binding.screenshot;bind.resetToDefault();
            check(Capture.directory.equals(java.nio.file.Path.of("D:/Pictures/Screenshots/mindustry")),"dedicated Mindustry screenshot folder");
            var capture=new Capture();capture.setup();check(bind.isUnset(),"F12 ownership");
            var key=arc.input.KeyBind.all.find(k->k.name.equals("va-capture"));
            key.value=new arc.input.KeyBind.Axis(arc.input.KeyCode.f9);capture.enabled(true);
            check(bind.isUnset(),"native stays blank after rebind");
            capture.enabled(false);check(bind.value.key==arc.input.KeyCode.f12,"restore F12");
            mindustry.Vars.headless=true;
        }
        System.out.println("PASS: windows, game save codec, resume, type panels, completed efficiency, booster, screenshot keys");
    }
}
