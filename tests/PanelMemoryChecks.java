package viola;

import java.io.*;
import java.util.*;
import mindustry.content.Blocks;
import mindustry.core.GameState.State;
import mindustry.io.*;
import mindustry.world.Block;
import static viola.Flow.*;
import static viola.FactoryChecks.*;

final class PanelMemoryChecks {
    public static void main(String[] args)throws Exception{
        mindustry.Vars.headless=true;arc.Core.app=new arc.mock.MockApplication();arc.Core.settings=new arc.mock.MockSettings();
        mindustry.gen.Groups.init();mindustry.Vars.content=new mindustry.core.ContentLoader();
        mindustry.Vars.state=new mindustry.core.GameState();mindustry.Vars.world=new mindustry.core.World();
        mindustry.graphics.CacheLayer.init();mindustry.Vars.content.createBaseContent();mindustry.Vars.content.init();
        mindustry.Vars.world.tiles=new mindustry.world.Tiles(36,36);run();
        System.out.println("PASS: stable panel ownership, regrouping, physical replacement and v1 save codec");
    }
    private static Site built(int x,Block block){
        Site s=new Site(x,5,0,block,building(block));s.factory=true;return s;
    }
    private static byte[] save(PanelMemory m)throws IOException{
        var bytes=new ByteArrayOutputStream();m.write(new DataOutputStream(bytes));return bytes.toByteArray();
    }
    private static void load(PanelMemory m,byte[] bytes)throws IOException{
        m.discard();var in=new DataInputStream(new ByteArrayInputStream(bytes));m.read(in,bytes.length);
        check(in.available()==0,"consume panel chunk");m.reset();m.reset();
    }
    // Hand-encoded 0.7.2/.3: interleaved rows, arbitrary labels, absent first member.
    private static void legacy()throws Exception{
        var a=built(5,Blocks.graphitePress);var b=built(10,a.block);var c=built(15,a.block);
        var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes);
        out.writeInt(1);out.writeInt(1);
        out.writeInt(a.key());out.writeUTF(a.block.name);out.writeInt(87);out.writeInt(-4);out.writeFloat(4);out.writeFloat(5);
        out.writeInt(c.key());out.writeUTF(c.block.name);out.writeInt(0);out.writeInt(-3);out.writeFloat(8);out.writeFloat(9);
        out.writeInt(b.key());out.writeUTF(b.block.name);out.writeInt(87);out.writeInt(4);
        var crc=new java.util.zip.CRC32();crc.update(bytes.toByteArray());out.writeInt((int)crc.getValue());
        var g=new Groups();var m=new PanelMemory(g);load(m,bytes.toByteArray());m.apply(List.of(c,b),1);
        var split=g.group(List.of(c,b),3);
        check(split.size()==2&&m.position(split.get(0)).x==8&&m.position(split.get(1)).x==4&&g.pins.size()==1,
            "legacy box references and pins survive partial demolition");
    }
    private static void regroup()throws Exception{
        var g=new Groups();var m=new PanelMemory(g);
        var a=built(5,Blocks.graphitePress);var b=built(10,a.block);var c=built(15,a.block);
        var all=List.of(a,b,c);m.apply(all,1);
        var split=g.group(all,0);m.remember(split.get(0),11,12);m.remember(split.get(2),31,32);
        var merged=g.group(all,3);check(merged.size()==1&&m.position(merged.get(0)).x==31,"automatic merge priority");
        load(m,save(m));m.apply(all,1);var reverse=List.of(c,b,a);
        check(m.position(g.group(reverse,3).get(0)).x==31,"priority survives reordered load");
        split=g.group(all,0);
        check(m.position(split.get(0)).x==11&&m.position(split.get(1))==null&&m.position(split.get(2)).x==31,
            "automatic split restores both points without copying to new member");
        g.join(split.get(0),c);var target=g.group(reverse,0).get(0);
        check(m.position(target).x==11,"F2 target beats newer source");
        g.join(target,b);check(m.position(g.group(reverse,0).get(0)).x==11,"repeat F3");
        g.detach(a);split=g.group(all,0);
        check(m.position(split.get(0))==null&&m.position(split.get(1)).x==11,"F4 leaves point with remainder");
        load(m,save(m));m.apply(all,1);split=g.group(all,0);
        check(m.position(split.get(0))==null&&m.position(split.get(1)).x==11,"one split owner after load");
        m.remember(split.get(0),41,42);split=g.group(all,0);
        check(m.position(split.get(0)).x==41&&m.position(split.get(1)).x==11,"moving detached panel preserves remainder");
        g.restore(split.get(1));split=g.group(reverse,0);
        check(m.position(split.get(0)).x==11&&m.position(split.get(1))==null,"F7 split has one owner");
        load(m,save(m));m.apply(List.of(b),1);
        check(m.position(g.group(List.of(b),0).get(0)).x==11,"last joined survivor retains target");
    }
    private static void physical()throws Exception{
        var world=mindustry.Vars.world;var previous=world.tiles;
        try{
            world.tiles=new mindustry.world.Tiles(36,36);Checks.ground(Blocks.stone,Blocks.air);
            var g=new Groups();var m=new PanelMemory(g);
            var a=built(6,Blocks.graphitePress);var b=built(10,a.block);
            var both=List.of(a,b);
            for(var s:both){s.live.tile=world.tile(s.key());s.live.tile.build=s.live;}
            m.apply(both,1);m.remember(g.group(both,3).get(0),17,18);
            var ghost=new Site(a.x,a.y,0,Blocks.multiPress,null);ghost.ghost=true;
            m.apply(List.of(ghost,b),1);var preview=g.group(List.of(ghost,b),3);
            check(m.position(preview.get(0))==null&&m.position(preview.get(1)).x==17,"masked owner lends but never copies point");
            m.apply(List.of(),1);load(m,save(m));m.apply(List.of(ghost),1);m.apply(both,1);
            check(m.position(g.group(both,3).get(0)).x==17,"world survives masked save/load");
            m.beforeChange(a.live.tile);a.live.tile.build=null;
            load(m,save(m));m.apply(List.of(b),1);
            check(m.position(g.group(List.of(b),3).get(0)).x==17,"physical demolition leaves survivor");
            load(m,save(m));b.live.dead=true;m.beforeChange(b.live.tile);b.live.tile.build=null;
            var replacement=built(b.x,b.block);replacement.live.tile=b.live.tile;replacement.live.tile.build=replacement.live;
            load(m,save(m));m.apply(List.of(replacement),1);
            check(m.position(g.group(List.of(replacement),3).get(0))==null,"F10 off: same type rebuild cannot resurrect last point");
            replacement.live.team=mindustry.game.Team.crux;
            var foreign=g.group(List.of(replacement),3).get(0);m.remember(foreign,1,2);
            check(m.position(foreign)==null,"foreign building cannot own a point");
        }finally{world.tiles=previous;}
    }
    static void run()throws Exception{
        legacy();regroup();physical();
        Groups g=new Groups();PanelMemory m=new PanelMemory(g);
        var a=built(5,Blocks.graphitePress);var b=built(30,Blocks.multiPress);
        var plan=new Site(40,5,0,Blocks.multiPress,null);plan.factory=true;plan.ghost=true;
        var sites=List.of(a,b,plan);m.apply(sites,1);
        g.join(g.group(sites,3).get(0),b);g.detach(plan);
        var cs=g.group(sites,3);check(cs.size()==2,"manual group and plan");
        m.remember(cs.get(0),-12.25f,99);m.remember(cs.get(1),10,10);
        check(m.position(cs.get(1))==null,"no virtual position");
        g.toggle(cs.get(1));byte[] data=save(m);
        load(m,data);check(Arrays.equals(data,save(m)),"save while panels disabled");
        var reversed=List.of(built(30,b.block),built(5,a.block),built(40,plan.block));
        m.apply(List.of(),1);m.apply(reversed,1);
        check(g.pins.size()==2&&g.hidden.isEmpty()&&!g.pins.containsKey(plan.key()),"only completed pins");
        var joined=g.group(reversed,3).get(0);var p=m.position(joined);
        check(joined.sites.size()==2&&p!=null&&p.x==-12.25f&&p.y==99,"stable reordered buildings");
        check(m.position(g.group(List.of(a),3).get(0)).x==-12.25f,"partial group keeps position");
        g.detach(reversed.get(2));check(g.group(reversed,3).size()==2,"fresh pin IDs after load");
        g.toggle(joined);check(m.position(joined)==null,"hidden panels do not reserve space");
        g.toggle(joined);check(m.position(joined).x==-12.25f,"F9 restores manual point");
        g.toggle(joined);load(m,save(m));m.apply(reversed,1);joined=g.group(reversed,3).get(0);
        check(m.position(joined).y==99&&g.pins.size()==3&&!joined.hidden,"save while hidden");
        g.restore(joined);m.apply(reversed,1);check(g.pins.size()==1,"F7 not undone by refresh");
        load(m,data);m.apply(List.of(built(5,b.block),b,plan),1);
        var replaced=g.group(List.of(built(5,b.block),b),3);
        check(!g.pins.containsKey(a.key())&&m.position(replaced.get(0))==null&&m.position(replaced.get(1)).y==99,
            "wrong type excluded, matching survivor restores v1 position");
        var work=new Site(5,5,0,a.block,null);
        load(m,data);m.apply(List.of(work,plan),1);m.apply(sites,1);
        check(g.pins.isEmpty()&&m.position(joined)==null,"construction cannot inherit a saved building");
        var mixed=new Cluster();mixed.sites.addAll(List.of(work,plan,b));
        m.remember(mixed,12,34);m.remember(mixed,Float.NaN,4);
        load(m,save(m));m.apply(reversed,1);
        var single=g.group(List.of(b),3).get(0);
        check(g.pins.isEmpty()&&m.position(single).x==12&&m.position(mixed).y==34,"automatic position ignores unfinished members");
        load(m,data);m.apply(sites,2);m.apply(sites,1);check(g.pins.isEmpty()&&m.position(joined)==null,"wrong team");
        load(m,data);m.apply(sites,1);m.reset();m.apply(sites,2);check(g.pins.isEmpty()&&m.position(joined)==null,"team switch");
        load(m,data);m.discard();m.reset();m.apply(sites,1);check(g.pins.isEmpty()&&m.position(joined)==null,"old save without chunk");
        var corrupt=data.clone();corrupt[corrupt.length-1]^=1;
        var invalid=data.clone();var row=new DataInputStream(new ByteArrayInputStream(invalid));
        row.skipNBytes(12);row.readUTF();row.skipNBytes(8);
        var buffer=java.nio.ByteBuffer.wrap(invalid);buffer.putFloat(invalid.length-row.available(),Float.NaN);
        var crc=new java.util.zip.CRC32();crc.update(invalid,0,invalid.length-4);buffer.putInt(invalid.length-4,(int)crc.getValue());
        for(byte[] bad:List.of(corrupt,invalid,Arrays.copyOf(data,data.length-1),Arrays.copyOf(data,data.length+1),new byte[0],new byte[2*1024*1024+1])){
            load(m,bad);m.apply(sites,1);check(g.pins.isEmpty()&&m.position(joined)==null,"invalid chunk rejected atomically");
        }
        var state=mindustry.Vars.state;var before=state.getState();
        try{
            state.set(State.playing);load(m,data);m.apply(sites,1);
            check(!m.writeNet()&&m.shouldWrite(),"local-only panels");
            SaveVersion.addCustomChunk("va-panel-test",m);var codec=SaveIO.getSaveWriter();
            for(boolean network:new boolean[]{false,true}){
                var bytes=new ByteArrayOutputStream();codec.writeCustomChunks(new DataOutputStream(bytes),network);
                m.discard();codec.readCustomChunks(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
                m.reset();m.apply(sites,1);check((m.position(joined)!=null)==!network,"native panel codec");
            }
        }finally{m.discard();state.set(before);}
    }
}
