package viola;

import arc.Core;
import arc.Events;
import arc.struct.Queue;
import arc.struct.Seq;
import arc.util.Reflect;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.zip.*;
import mindustry.content.Blocks;
import mindustry.entities.units.BuildPlan;
import mindustry.game.EventType.*;
import mindustry.game.Schematic;
import mindustry.game.Team;
import mindustry.ui.dialogs.SchematicsDialog.*;
import mindustry.world.Block;
import mindustry.world.blocks.logic.LogicBlock;
import mindustry.world.blocks.logic.LogicBlock.LogicLink;
import static java.nio.charset.StandardCharsets.UTF_8;
import static mindustry.Vars.*;
import static viola.Lang.t;

/** Reads only the visible preview or freshly pasted plans. Never loads or edits a library entry. */
final class CourierBlueprints {
    private CourierBlueprints(){}
    private static final int maxCompressed=16000, maxCode=102400, maxLinks=6000;
    record Program(String code,Seq<LogicLink> links){}

    // Native v1: zlib, version, UTF-8 code, then named relative short pairs. No LogicBuild or assembler.
    static Program read(Object config){
        if(!(config instanceof byte[] bytes)||bytes.length>maxCompressed)return null;
        var inflater=new Inflater();
        try(var in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(bytes),inflater))){
            if(in.readUnsignedByte()!=1)return null;
            int size=in.readInt();
            if(size<0||size>maxCode)return null;
            byte[] source=new byte[size];in.readFully(source);
            String code=UTF_8.newDecoder().decode(ByteBuffer.wrap(source)).toString();
            int count=in.readInt();
            if(count<0||count>maxLinks)return null;
            var links=new Seq<LogicLink>();
            for(int i=0;i<count;i++){
                int length=in.readUnsignedShort();
                if(length<1||length>64)return null;
                // The accepted identifiers are ASCII, identical in writeUTF and UTF-8.
                byte[] name=new byte[length];in.readFully(name);
                String id=new String(name,UTF_8);
                if(!id.matches("[a-zA-Z_][a-zA-Z_0-9-]*"))return null;
                links.add(new LogicLink(in.readShort(),in.readShort(),id,true));
            }
            if(in.read()!=-1||!inflater.finished()||inflater.getBytesRead()!=bytes.length)return null;
            return new Program(code,links);
        }catch(IOException malformed){return null;}
        finally{inflater.end();}
    }

    record Status(boolean used,boolean replaceable){}
    private record Tile(int x,int y,Block block,Object config,BuildPlan plan){}
    private record Pos(int x,int y){}

    static Status inspect(Schematic schematic){
        var tiles=new ArrayList<Tile>();
        for(var s:schematic.tiles)tiles.add(new Tile(s.x,s.y,s.block,s.config,null));
        return scan(tiles,null);
    }

    // Index whole footprints: a rotated link can point at a non-anchor tile of an even-sized target.
    private static Status scan(List<Tile> tiles,Set<Object> sources){
        var index=new HashMap<Pos,Tile>();
        for(var tile:tiles){
            if(tile.block==null||tile.block.size<1||tile.block.size>16)return new Status(false,false);
            int size=tile.block.size,low=-(size-1)/2;
            for(int dx=low;dx<low+size;dx++)for(int dy=low;dy<low+size;dy++){
                if(index.size()>=65536||index.put(new Pos(tile.x+dx,tile.y+dy),tile)!=null)return new Status(false,false);
            }
        }
        boolean used=false,replaceable=false;
        int budget=2_000_000,processors=256;
        for(var tile:tiles){
            if(!(tile.block instanceof LogicBlock logic)||logic.privileged||!(tile.config instanceof byte[]))continue;
            if(logic!=Blocks.microProcessor&&logic!=Blocks.logicProcessor&&logic!=Blocks.hyperProcessor)continue;
            if(sources!=null&&(!sources.contains(tile.config)||!logic.configurable||state.rules.isBanned(logic)))continue;
            if(--processors<0||budget<=0)break;
            var data=read(tile.config);
            if(data==null)continue;
            budget-=data.code.length()+data.links.size*64;
            if(CourierLogic.marked(data.code)){used=true;continue;}
            var targets=targets(tile,logic,data,index);
            if(targets==null||CourierLogic.delivery(data.code,targets)==null)continue;
            String marked=CourierLogic.mark(data.code);
            if(marked==null)continue;
            byte[] replacement=LogicBlock.compress(marked,data.links);
            if(replacement.length>maxCompressed)continue;
            replaceable=true;
            // Native beginPlace / constructFinish carry this configuration to every peer.
            if(tile.plan!=null)tile.plan.config=replacement;
        }
        return new Status(used,replaceable);
    }

    private static Map<String,Block> targets(Tile origin,LogicBlock logic,Program data,Map<Pos,Tile> index){
        var targets=new LinkedHashMap<String,Block>();
        var seen=new HashSet<Pos>();
        boolean supported=false;
        for(var link:data.links){
            var pos=new Pos(origin.x+link.x,origin.y+link.y);
            var tile=index.get(pos);
            if(tile==null){
                if(!link.name.equals("sorter1")&&!link.name.equals("sorter2"))return null;
                if(origin.plan!=null&&world!=null&&world.build(pos.x,pos.y)!=null)return null;
                if(!seen.add(pos)||targets.put(link.name,Blocks.air)!=null)return null;
                continue;
            }
            Block block=tile.block;
            if(block.privileged||!CourierGoods.supports(block)||!link.name.startsWith(LogicBlock.getLinkName(block))
                ||!seen.add(new Pos(tile.x,tile.y))||targets.put(link.name,block)!=null)return null;
            float dx=(tile.x-origin.x)*tilesize+block.offset-logic.offset;
            float dy=(tile.y-origin.y)*tilesize+block.offset-logic.offset;
            float range=logic.range+block.size*tilesize/2f;
            if(!arc.math.Mathf.within(dx,dy,range))return null;
            supported=true;
        }
        return supported?targets:null;
    }

    // DesktopInput.useSchematic fills selectPlans even when lastSchematic is null. flushPlans copies
    // each placeable plan, sharing its config. Observe that one input interval before the next world tick.
    static final class Paste {
        private Queue<BuildPlan> queue;
        private Team team;
        private boolean hosted;
        private final Set<BuildPlan> previous=Collections.newSetFromMap(new IdentityHashMap<>());
        private final Set<Object> sources=Collections.newSetFromMap(new IdentityHashMap<>());
        private final Set<BuildPlan> held=Collections.newSetFromMap(new IdentityHashMap<>());
        void clear(){queue=null;team=null;previous.clear();sources.clear();held.clear();}
        void update(Seq<BuildPlan> selection,Queue<BuildPlan> plans){
            if(selection==null||plans==null||!Courier.local()||!Core.settings.getBool(Courier.enabled,false)){
                clear();return;
            }
            if(queue==plans&&team==player.team()&&hosted==net.active()&&!held.isEmpty()){
                for(var p:held)sources.add(p.config); // flipped or rotated since the last update
                var added=new ArrayList<Tile>();
                boolean candidate=false;
                for(int i=0;i<plans.size;i++){
                    var p=plans.get(i);
                    if(previous.contains(p)||p.breaking||p.initialized||held.contains(p))continue;
                    added.add(new Tile(p.x,p.y,p.block,p.config,p));
                    if(p.block instanceof LogicBlock&&sources.contains(p.config))candidate=true;
                }
                if(candidate)scan(added,sources);
            }
            clear();
            for(var p:selection)if(!p.breaking&&p.block instanceof LogicBlock&&!p.block.privileged&&p.config instanceof byte[]){
                held.add(p);sources.add(p.config);
            }
            if(held.isEmpty())return;
            queue=plans;team=player.team();hosted=net.active();
            for(int i=0;i<plans.size;i++)previous.add(plans.get(i));
        }
    }

    private static SchematicImage last;
    private static void details(){
        if(Core.scene==null||!(Core.scene.getDialog() instanceof SchematicInfoDialog info))return;
        SchematicImage image=info.cont.find(e->e instanceof SchematicImage);
        if(image==null||image==last)return;
        last=image;
        Schematic source;
        try{source=Reflect.get(image,"schematic");}catch(RuntimeException unsupported){return;}
        if(source==null)return;
        var result=inspect(source);
        if(!result.used&&!result.replaceable)return;
        info.cont.row();
        if(result.used)info.cont.add(Brief.text(t("已使用 Viola 外卖","Uses Viola delivery"),
            t("蓝图中已有处理器使用 Viola 外卖。","This schematic already uses Viola delivery."))).color(mindustry.graphics.Pal.accent).row();
        if(result.replaceable)info.cont.add(Brief.text(t("单人玩家或房主启用 Viola 外卖后，粘贴将替换纯运输逻辑并备份。",
            "With Viola delivery enabled, solo players and hosts replace and back up delivery-only logic on paste."),
            t("地图允许逻辑控制单位且已启用 Viola 外卖时，粘贴将替换纯运输逻辑。联机仅限允许联机配送的房主。原代码备份在新处理器中，蓝图不变。",
            "With logic unit control and Viola delivery enabled, pasting replaces delivery-only logic. In multiplayer, only hosts who allow multiplayer deliveries can do this. New processors keep the original code as a backup. The schematic stays unchanged.")))
            .color(mindustry.graphics.Pal.accent).wrap().growX().pad(6).row();
    }

    static void install(){
        var paste=new Paste();
        Events.on(WorldLoadBeginEvent.class,e->paste.clear());
        Events.on(ResetEvent.class,e->paste.clear());
        Events.run(Trigger.update,()->{
            try{
                details();
                if(control==null||control.input==null||player==null||player.unit()==null){paste.clear();return;}
                paste.update(control.input.selectPlans,player.unit().plans());
            }catch(RuntimeException|LinkageError failure){
                paste.clear();arc.util.Log.warn("Viola: skipped unsupported schematic: @",failure.getClass().getSimpleName());
            }
        });
    }
}
