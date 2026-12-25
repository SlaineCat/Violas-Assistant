package viola;

import arc.Core;
import arc.mock.*;
import arc.struct.*;
import java.io.*;
import java.util.Arrays;
import java.util.zip.DeflaterOutputStream;
import mindustry.content.Blocks;
import mindustry.core.*;
import mindustry.entities.units.BuildPlan;
import mindustry.game.*;
import mindustry.game.Schematic.Stile;
import mindustry.gen.Player;
import mindustry.logic.GlobalVars;
import mindustry.net.Net;
import mindustry.world.Block;
import mindustry.world.blocks.logic.LogicBlock;
import mindustry.world.blocks.logic.LogicBlock.LogicLink;
import static mindustry.Vars.*;
import static viola.CourierBlueprints.*;

/** Synthetic configs only; no library, world buildings, processor execution or network connection. */
public final class CourierBlueprintChecks {
    private static final String route="""
        ubind @flare
        ulocate building core false @copper cx cy found core
        ucontrol itemTake core @phase-fabric 10 0 0
        ucontrol itemDrop dome1 10 0 0 0
        """;
    private static LogicLink dome(){return new LogicLink(5,0,"dome1",true);}
    private static byte[] config(String code,LogicLink... links){return LogicBlock.compress(code,Seq.with(links));}
    private static Schematic schematic(Object config){
        return new Schematic(Seq.with(new Stile(Blocks.microProcessor,1,2,config,(byte)0),
            new Stile(Blocks.overdriveDome,6,2,null,(byte)0)),new StringMap(),9,5);
    }
    private static void invalid()throws IOException{
        byte[] valid=config(route,dome());
        for(Object bad:new Object[]{null,"text",new byte[0],new byte[16001],Arrays.copyOf(valid,valid.length-1),
            Arrays.copyOf(valid,valid.length+1),config("x".repeat(102401)),config(route,new LogicLink(5,0,"x".repeat(65),true))}){
            assert read(bad)==null;
            assert inspect(schematic(bad)).equals(new Status(false,false));
        }
        for(int[] header:new int[][]{{2,0,0},{1,-1,0},{1,0,-1},{1,0,6001},{1,0,1},{1,Integer.MAX_VALUE,0}}){
            var out=new ByteArrayOutputStream();
            try(var d=new DataOutputStream(new DeflaterOutputStream(out))){
                d.writeByte(header[0]);d.writeInt(header[1]);d.writeInt(header[2]);
            }
            assert read(out.toByteArray())==null;
        }
    }
    private static void details(){
        var good=schematic(config(route,dome()));
        assert inspect(good).equals(new Status(false,true));
        var marked=schematic(config(CourierLogic.mark(route),dome()));
        assert inspect(marked).equals(new Status(true,false));
        good.tiles.add(new Stile(Blocks.microProcessor,1,4,marked.tiles.first().config,(byte)0));
        assert inspect(good).equals(new Status(true,true));
        var privileged=schematic(config(route,dome()));privileged.tiles.first().block=Blocks.worldProcessor;
        assert inspect(privileged).equals(new Status(false,false));
        var unsupported=schematic(config(route,dome()));unsupported.tiles.peek().block=Blocks.vault;
        assert !inspect(unsupported).replaceable();
        var far=schematic(config(route,new LogicLink(70,0,"dome1",true)));far.tiles.peek().x=71;
        assert !inspect(far).replaceable();
        for(var bad:new byte[][]{config(route),config(route+"print 1\n",dome()),config(route,new LogicLink(0,1,"dome1",true)),
            config(route,dome(),dome()),config(route,dome(),new LogicLink(1,0,"sorter3",true)),
            config(route,dome(),new LogicLink(5,1,"sorter1",true)),config(route,new LogicLink(1,0,"sorter1",true)),
            config(route.replace("dome1","other1"),new LogicLink(5,0,"other1",true))}){
            assert inspect(schematic(bad)).equals(new Status(false,false));
        }
        var unused=schematic(config(route,dome(),new LogicLink(1,0,"sorter1",true),new LogicLink(2,0,"sorter2",true)));
        assert inspect(unused).replaceable();
        unused.tiles.add(new Stile(Blocks.sorter,2,2,null,(byte)0));assert !inspect(unused).replaceable();
        // A rotated link points into the right half of this 2x2 block, not at its anchor.
        Block speed=Blocks.overdriveProjector;
        var even=schematic(config(route.replace("dome1","projector1"),new LogicLink(6,0,"projector1",true)));
        even.tiles.peek().block=speed;assert inspect(even).replaceable();
    }
    private static void paste(){
        byte[] raw=config(route,dome()),original=raw.clone();
        var source=schematic(raw);
        var held=source.tiles.map(s->new BuildPlan(s.x,s.y,0,s.block,s.config));
        var processor=held.first();var target=held.peek();
        var queue=new Queue<BuildPlan>();var watcher=new CourierBlueprints.Paste();
        Core.settings.put(Courier.enabled,true);
        watcher.update(held,queue);watcher.update(new Seq<>(),queue); // cancelled
        assert processor.config==raw&&Arrays.equals(raw,original);
        var old=processor.copy();queue.addLast(old);
        watcher.update(held,queue);
        processor.pointConfig(p->p.set(-p.y,p.x));target.x=processor.x;target.y=processor.y+5;
        var copy=processor.copy();queue.addLast(copy);queue.addLast(target.copy());
        watcher.update(new Seq<>(),queue); // selection cleared immediately after paste
        assert old.config==raw&&source.tiles.first().config==raw&&Arrays.equals(raw,original);
        assert read(processor.config).code().equals(route);
        var result=read(copy.config);
        assert CourierLogic.restore(result.code()).equals(route);
        var link=result.links().first();assert link.x==0&&link.y==5&&link.name.equals("dome1");
        assert result.links().size==1;
        // Identical source with a missing/rejected target, or a different queue, must not be changed.
        queue.clear();watcher.update(held,queue);copy=processor.copy();queue.addLast(copy);
        watcher.update(held,queue);assert copy.config==processor.config;
        queue=new Queue<>();copy=processor.copy();queue.addLast(copy);queue.addLast(target.copy());
        watcher.update(held,queue);assert copy.config==processor.config;
        for(int mode=0;mode<3;mode++){
            queue.clear();watcher.update(held,queue);
            copy=processor.copy();queue.addLast(copy);queue.addLast(target.copy());
            if(mode==0)Core.settings.put(Courier.enabled,false);
            if(mode==1)state.rules.logicUnitControl=false;
            if(mode==2)net=new Net(null){@Override public boolean active(){return true;}};
            watcher.update(held,queue);assert copy.config==processor.config;
            Core.settings.put(Courier.enabled,true);state.rules.logicUnitControl=true;net=new Net(null);
            watcher.update(held,queue);assert copy.config==processor.config;
        }
    }
    public static void main(String[] args)throws IOException{
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();Core.files=new MockFiles();
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();
        logicVars=new GlobalVars();logicVars.init();player=Player.create();player.team(Team.sharded);
        net=new Net(null);state.set(GameState.State.paused);state.rules.logicUnitControl=true;
        invalid();details();paste();
        System.out.println("Courier blueprint checks passed.");
    }
}
