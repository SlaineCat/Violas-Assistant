package viola;

import arc.Core;
import arc.mock.*;
import arc.struct.Seq;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.logic.*;
import mindustry.world.Block;
import mindustry.world.blocks.campaign.LaunchPad.LaunchPadBuild;
import mindustry.world.blocks.logic.LogicBlock.*;
import static mindustry.Vars.*;

/** Native processor configs on synthetic tiles only. */
public final class LaunchProcessorChecks {
    private static Building add(Block block,int x){
        var b=block.newBuilding().create(block,Team.sharded);
        b.tile=world.tile(x,10);b.tile.build=b;b.tile.updateBlockReference(block);
        b.x=b.tile.worldx();b.y=b.tile.worldy();b.enabled=true;b.efficiency=1;
        if(b.power!=null)b.power.status=1;
        return b;
    }
    private static Seq<LaunchPadBuild> pads(LogicBuild p){
        var result=new Seq<LaunchPadBuild>();LaunchProcessor.eachPad(p,result::add);return result;
    }
    public static void main(String[] args){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();Core.files=new MockFiles();
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();
        logicVars=new GlobalVars();logicVars.init();world.resize(80,40).fill();player=Player.create();player.team(Team.sharded);
        net=new mindustry.net.Net(null);state.rules.sector=Planets.serpulo.sectors.first();state.set(GameState.State.playing);
        var p=(LogicBuild)add(Blocks.microProcessor,10);
        var pad=add(Blocks.launchPad,15);
        var link=new LogicLink(15,10,"pad1",true);p.links.add(link);
        String original="# 旧程序🙂\r\ncontrol enabled pad1 0 0 0 0\n";
        p.updateCode(original);assert !LaunchProcessor.active(p)&&pads(p).isEmpty()&&original.equals(p.code);
        var stale=LaunchProcessor.preview(p);assert stale!=null;
        link.name="pad2";assert !stale.apply()&&original.equals(p.code);link.name="pad1";
        assert LaunchProcessor.preview(p).apply()&&LaunchProcessor.active(p)&&p.links.first()==link;
        String marker=p.code;assert marker.startsWith("stop\n")&&LAssembler.write(LAssembler.read(marker,false)).equals(marker);
        assert CourierProcessors.preview(p,false)==null&&CourierProcessors.preview(p,true)==null;
        // Reloading a courier manifest cannot opt a launch processor into delivery, even with a second link.
        var dome=add(Blocks.overdriveDome,7);p.links.add(new LogicLink(7,10,"dome1",true));
        var clients=new Seq<Building>();CourierProcessors.collect(p,clients);
        assert clients.isEmpty()&&p.code.equals(marker)&&pads(p).size==1;
        assert CourierProcessors.preview(p,false)==null&&CourierProcessors.preview(p,true)==null;
        p.links.pop();
        var copy=(LogicBuild)add(Blocks.microProcessor,40);var shifted=add(Blocks.launchPad,45);
        copy.readCompressed(p.config(),true);assert copy.code.equals(marker)&&copy.links.first().x==45;
        assert LaunchProcessor.preview(copy).apply()&&copy.code.equals(original)&&copy.links.first().x==shifted.tileX();
        pad.enabled=false;assert pads(p).size==1&&pads(p).first()==pad;
        link.valid=false;assert pads(p).isEmpty();link.valid=true;
        link.lastBuild=shifted;assert pads(p).isEmpty();link.lastBuild=pad;
        pad.team=Team.crux;assert pads(p).isEmpty();pad.team=Team.sharded;
        pad.x+=2000;assert pads(p).isEmpty();pad.x-=2000;
        p.enabled=false;assert pads(p).isEmpty();p.enabled=true;
        p.efficiency=0;assert !LaunchProcessor.active(p);p.efficiency=1;
        state.rules.sector=Planets.erekir.sectors.first();assert !LaunchProcessor.active(p)&&LaunchProcessor.preview(p)==null;
        state.rules.sector=Planets.serpulo.sectors.first();
        p.code=marker+"print 1\n";assert !LaunchProcessor.marked(p)&&LaunchProcessor.preview(p)==null;
        assert CourierProcessors.preview(p,false)==null&&CourierProcessors.preview(p,true)==null;
        p.code=marker;assert LaunchProcessor.preview(p).apply()&&original.equals(p.code);
        p.updateCode(CourierLogic.mark(original));assert LaunchProcessor.preview(p)==null;
        p.updateCode("");assert LaunchProcessor.preview(p).apply()&&LaunchProcessor.marked(p);
        assert LaunchProcessor.preview(p).apply()&&p.code.isEmpty();
        assert LaunchProcessor.preview((LogicBuild)add(Blocks.worldProcessor,30))==null;
        System.out.println("PASS: launch processor opt-in, native schematic, restore, exclusive markers and live links");
    }
}
