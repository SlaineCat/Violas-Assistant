package viola;

import arc.Core;
import arc.struct.Seq;
import java.util.*;
import mindustry.content.Blocks;
import mindustry.entities.units.BuildPlan;
import mindustry.input.DesktopInput;
import mindustry.world.*;
import static mindustry.Vars.*;
import static viola.Flow.*;

/** Runs on the 36x36 stone/lead test world, without a renderer or game loop. */
final class PasteChecks {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError("paste: "+message);}
    private static BuildPlan press(int x,int y){return new BuildPlan(x,y,0,Blocks.graphitePress);}
    private static Cluster at(List<Cluster> clusters,int x,int y){
        for(var c:clusters)for(var s:c.sites)if(s.x==x&&s.y==y)return c;
        throw new AssertionError("paste: no site at "+x+","+y);
    }
    public static void main(String[] args){
        headless=true;Core.app=new arc.mock.MockApplication();Core.settings=new arc.mock.MockSettings();
        mindustry.gen.Groups.init();content=new mindustry.core.ContentLoader();state=new mindustry.core.GameState();world=new mindustry.core.World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();world.tiles=new Tiles(36,36);
        for(int x=0;x<36;x++)for(int y=0;y<36;y++)world.tiles.set(x,y,new Tile(x,y,Blocks.stone,Blocks.oreLead,Blocks.air));
        player=mindustry.gen.Player.create();player.team(mindustry.game.Team.sharded);state.rules.infiniteResources=true;
        run();
    }
    private static void panelFade(Projection model,Groups groups,DesktopInput in){
        var one=press(5,5);var two=press(7,5);
        var tile=world.tile(5,5);var old=tile.build;var index=player.team().data().buildings;
        var block=mindustry.world.blocks.ConstructBlock.get(one.block.size);
        var work=block.new ConstructBuild();work.tile=tile;work.team=player.team();work.current=one.block;
        var built=one.block.newBuilding().create(one.block,player.team());built.tile=tile;
        var input=Core.input;var scene=Core.scene;var graphics=Core.graphics;var gl=Core.gl;
        try{
            Core.graphics=new arc.mock.MockGraphics();Core.gl=new arc.mock.MockGL20();
            Core.input=new arc.mock.MockInput(){
                @Override public float mouseWorldX(){return one.x*tilesize+one.block.offset;}
                @Override public float mouseWorldY(){return one.y*tilesize+one.block.offset;}
            };
            Core.scene=new arc.scene.Scene();in.block=one.block;
            check(at(groups.group(model.collect(10,List.of(),in),3),5,5).panelAlpha(0)==1,"held block stays visible");
            in.block=null;in.linePlans.add(one);
            check(at(groups.group(model.collect(11,List.of(),in),3),5,5).panelAlpha(0)==1,"line stays visible");
            in.linePlans.clear();tile.build=work;index.add(work);model.invalidate();
            var half=at(groups.group(model.collect(12,List.of(one),null),3),5,5);
            check(half.panelAlpha(.3f)==.3f&&half.panels.get(0).planned,"queue on construction is still physical");
            check(at(groups.group(model.collect(13,List.of(one,two),null),3),5,5).panelAlpha(0)==1,"construction + queue");
            index.remove(work);tile.build=built;index.add(built);model.invalidate();
            var mixed=at(groups.group(model.collect(14,List.of(two),null),3),5,5);
            check(mixed.built&&mixed.panelAlpha(.3f)==1,"built + queue");
            check(at(groups.group(model.collect(15,List.of(),null),3),5,5).panelAlpha(0)==0,"built after cancellation fades");
        }finally{
            Core.input=input;Core.scene=scene;Core.graphics=graphics;Core.gl=gl;in.block=null;in.linePlans.clear();
            index.remove(work);index.remove(built);tile.build=old;model.invalidate();
        }
    }
    static void run(){
        var groups=new Groups();var paste=groups.paste;
        var model=new Projection(groups);model.register(new Factories());model.register(new Rates());
        var in=new DesktopInput(){
            @Override public boolean validPlace(int x,int y,Block block,int rotation,BuildPlan ignore){
                return Build.validPlace(block,player.team(),x,y,rotation);
            }
        };
        panelFade(model,groups,in);
        Seq<BuildPlan> held=in.selectPlans;
        var queue=new ArrayList<BuildPlan>();
        var one=press(5,5);var two=new BuildPlan(21,5,0,Blocks.multiPress);
        var drill=new BuildPlan(13,5,0,Blocks.pneumaticDrill);
        boolean saved=Core.settings.getBool("va-paste-group",false);
        try{
            Core.settings.put("va-paste-group",false);
            check(!paste.before(held,queue,true,false),"normal F3 not consumed");
            held.add(one,two,drill);held.add(press(35,35));
            paste.before(held,queue,false,false);
            check(!paste.unified()&&groups.group(model.collect(1,queue,in),3).size()==3,"default automatic and invalid preview excluded");
            check(paste.before(held,queue,true,false)&&paste.unified(),"F3 toggles once");
            var preview=groups.group(model.collect(2,queue,in),3);
            check(at(preview,5,5).panelAlpha(0)==1,"schematic preview stays visible");
            check(preview.size()==2&&at(preview,5,5).panels.size()==2&&groups.pins.isEmpty(),"preview factories only, no persistent pin");
            check(!Core.settings.getBool("va-paste-group"),"temporary override only");
            var old=one.copy();queue.add(old);
            paste.before(held,queue,false,true);
            one.y=two.y=drill.y=12;two.rotation=1;
            queue.add(one.copy());queue.add(two.copy());queue.add(drill.copy());queue.add(press(30,12));
            check(paste.after(held,queue)&&!paste.unified(),"moving before click, reset after placement");
            var first=groups.group(model.collect(3,queue,in),3);
            check(first.size()==4&&at(first,5,12)==at(first,21,12)&&at(first,5,12).sites.size()==2,"new matching queue copies only");
            Core.settings.put("va-paste-group",true);
            one.y=two.y=16;paste.before(held,queue,false,true);
            queue.add(one.copy());queue.add(two.copy());paste.after(held,queue);
            var both=groups.group(model.collect(4,queue,in),3);
            check(at(both,5,16)==at(both,21,16)&&at(both,5,16)!=at(both,5,12),"adjacent pastes independent");
            groups.restore(at(both,5,16));paste.after(held,queue);
            var restored=groups.group(model.collect(5,queue,null),3);
            check(at(restored,5,16)!=at(restored,21,16)&&at(restored,5,12)==at(restored,21,12),"F7 restores one paste only");
            queue.set(1,queue.get(1).copy());paste.after(held,queue);
            var canceled=groups.group(model.collect(6,queue,null),3);
            check(at(canceled,5,12)!=at(canceled,21,12),"same-position replacement not adopted");
            paste.before(held,queue,true,false);check(!paste.unified(),"override default on");
            held.clear();paste.after(held,queue);held.add(one.copy(),two.copy());
            paste.before(held,queue,false,false);check(paste.unified(),"cancel resets override");
            groups.clear();queue.clear();held.clear();held.add(one,two);
            var manual=new Site(one.x,one.y,0,one.block,null);groups.detach(manual);
            int id=groups.pins.get(manual.key());paste.before(held,queue,false,true);
            queue.add(one.copy());queue.add(two.copy());paste.after(held,queue);
            check(groups.group(model.collect(7,queue,null),3).size()==2&&groups.pins.get(manual.key())==id,"manual anchor wins");
            groups.clear();check(groups.group(model.collect(8,queue,null),3).size()==2,"world reset");
            queue.clear();paste.before(held,queue,false,true);
            two.rotation=(two.rotation+1)%4;
            queue.add(one.copy());queue.add(two.copy());paste.after(held,queue);
            var planned=groups.group(model.collect(9,queue,null),3);
            check(planned.size()==1,"same-frame rotation keeps matching pasted factories");
            var tile=world.tile(one.x,one.y);var savedBuild=tile.build;
            try{
                var block=mindustry.world.blocks.ConstructBlock.get(one.block.size);
                var work=block.new ConstructBuild();work.tile=tile;work.team=player.team();work.current=one.block;
                tile.build=work;queue.remove(0);paste.after(held,queue);
                check(groups.group(planned.get(0).sites,3).size()==1,"construction retains temporary group");
                var built=one.block.newBuilding().create(one.block,player.team());built.tile=tile;
                tile.build=built;paste.after(held,queue);
                check(groups.pins.containsKey(tile.pos())&&groups.group(planned.get(0).sites,3).size()==1,"completed factory inherits same group");
                groups.restore(planned.get(0));
                check(groups.pins.isEmpty()&&groups.group(planned.get(0).sites,3).size()==2,"F7 releases completed and queued members");
            }finally{tile.build=savedBuild;}
        }finally{Core.settings.put("va-paste-group",saved);}
        System.out.println("PASS: schematic preview, per-paste queues, cancellation, manual pins, F7");
    }
}
