package viola;

import arc.math.geom.Vec2;
import java.io.*;
import java.util.*;
import java.util.zip.CRC32;
import mindustry.io.SaveFileReader.CustomChunk;
import static mindustry.Vars.*;
import static viola.Flow.*;

/** Local layout only. Never persist entity IDs, content IDs, preview pins or visibility. */
final class PanelMemory implements CustomChunk {
    private static final int VERSION=1, LIMIT=2*1024*1024, MAX=32768;
    private final Groups groups;
    private final Map<Integer,Placement> positions=new HashMap<>();
    private List<Site> sites=List.of();
    private int team=-1;
    private Snapshot pending;
    private long serial;

    private static final class Placement {
        // First projected survivor owns the point. Never change this order for previews.
        final Map<Integer,String> members=new LinkedHashMap<>();
        final Vec2 point;
        int owner=-1;
        long priority;
        Placement(float x,float y){point=new Vec2(x,y);}
    }
    private record Pin(String block,int group){}
    private record Snapshot(int team,Map<Integer,Pin> pins,List<Placement> boxes,byte[] bytes){}

    PanelMemory(Groups groups){this.groups=groups;groups.memory=this;}
    void discard(){reset();pending=null;}
    void reset(){groups.clear();positions.clear();sites=List.of();team=-1;serial=0;}
    private boolean built(Site s){
        var b=s.live;
        return b!=null&&!s.ghost&&b.team.id==team&&b.block==s.block&&
            !(b instanceof mindustry.world.blocks.ConstructBlock.ConstructBuild)&&
            (b.tile==null||b.isValid()&&b.pos()==s.key());
    }
    private static boolean coordinate(float f){return Math.abs(f)<=1_000_000f;}

    void apply(List<Site> sites,int team){
        if(this.team!=-1&&this.team!=team)discard();
        this.team=team;this.sites=sites;
        if(pending==null){
            if(!positions.isEmpty()&&world!=null&&world.tiles!=null&&!world.isGenerating()){
                // A capture or scripted replacement may not have gone through Tile.setBlock.
                positions.entrySet().removeIf(e->{
                    int key=e.getKey();var tile=world.tile(key);
                    if(tile==null)return false;
                    var b=tile.build;
                    if(b!=null&&b.pos()==key&&b.team.id==team&&b.isValid()&&
                        e.getValue().members.get(key).equals(b.block.name))return false;
                    e.getValue().members.remove(key);return true;
                });
            }
            return;
        }
        if(pending.team!=team){pending=null;return;}
        var live=liveBlocks();if(sites.isEmpty()&&live.isEmpty())return;
        Map<Integer,Integer> pins=new HashMap<>();
        pending.pins.forEach((key,p)->{if(p.block.equals(live.get(key)))pins.put(key,p.group);});
        groups.restorePins(pins);
        for(var box:pending.boxes){
            box.members.entrySet().removeIf(e->!e.getValue().equals(live.get(e.getKey())));
            index(box);
        }
        pending=null;
    }
    private Map<Integer,String> liveBlocks(){
        Map<Integer,String> live=new HashMap<>();
        for(Site s:sites)if(built(s))live.put(s.key(),s.block.name);
        // Demolition and replacement previews can mask a still-standing building in Projection.
        if(pending!=null){
            physical(live,pending.pins.keySet());
            for(var box:pending.boxes)physical(live,box.members.keySet());
        }else{
            physical(live,groups.pins.keySet());physical(live,positions.keySet());
        }
        return live;
    }
    private void physical(Map<Integer,String> live,Set<Integer> keys){
        if(world==null||world.tiles==null)return;
        for(int key:keys)if(!live.containsKey(key)){
            var b=world.build(key);
            if(b!=null&&b.pos()==key&&b.team.id==team&&b.isValid()&&
                !(b instanceof mindustry.world.blocks.ConstructBlock.ConstructBuild))live.put(key,b.block.name);
        }
    }
    // Pre-change still identifies the old center, even for multiblocks and same-tick rebuilds.
    void beforeChange(mindustry.world.Tile tile){
        var b=tile.build;
        if(b==null||b instanceof mindustry.world.blocks.ConstructBlock.ConstructBuild)return;
        if(pending!=null&&pending.team==b.team.id){
            // F10 may be off. A destroyed last building can already be dead before preChange;
            // unlike an empty initial projection, the world is authoritative at this point.
            apply(List.of(),pending.team);
            pending=null;
        }
        if(team!=b.team.id)return;
        int key=b.pos();var box=positions.remove(key);
        if(box!=null)box.members.remove(key);
        groups.pins.remove(key);groups.hidden.remove(key);
    }
    private void index(Placement box){
        box.priority=++serial;
        for(int key:box.members.keySet()){
            if(box.owner==-1)box.owner=key;
            var old=positions.put(key,box);
            if(old!=null&&old!=box)old.members.remove(key);
        }
    }
    void remember(Cluster c,float x,float y){
        if(c.hidden||!coordinate(x)||!coordinate(y))return;
        Placement box=new Placement(x,y);
        for(Site s:c.sites)if(built(s))box.members.put(s.key(),s.block.name);
        index(box);
    }
    void detach(Site s){
        var box=positions.get(s.key());
        if(box!=null&&built(s)){
            // The remainder, not the detached building, gets first choice on a split.
            String block=box.members.remove(s.key());box.members.put(s.key(),block);
        }
    }
    void join(Cluster target,Site added){
        var box=placement(target);
        if(box==null){detach(added);return;}
        for(Site s:target.sites)if(built(s))box.members.put(s.key(),s.block.name);
        if(built(added))box.members.put(added.key(),added.block.name);
        index(box);
    }
    // Resolve before rendering: neither selected-first drawing nor culling can steal a point.
    void resolve(Collection<Cluster> clusters){
        if(positions.isEmpty())return;
        Set<Integer> visible=new HashSet<>();
        for(var c:clusters)for(Site s:c.sites){
            var box=positions.get(s.key());
            if(box!=null&&built(s)&&s.block.name.equals(box.members.get(s.key())))visible.add(s.key());
        }
        for(var box:new HashSet<>(positions.values())){
            box.owner=-1;
            for(int key:box.members.keySet())if(visible.contains(key)){box.owner=key;break;}
        }
    }
    private Placement placement(Cluster c){
        if(positions.isEmpty())return null;
        Placement best=null;
        for(Site s:c.sites){
            var box=positions.get(s.key());
            if(box!=null&&box.owner==s.key()&&built(s)&&s.block.name.equals(box.members.get(s.key()))&&
                (best==null||best.priority<box.priority))best=box;
        }
        return best;
    }
    Vec2 position(Cluster c){
        var box=c.hidden?null:placement(c);
        return box==null?null:box.point;
    }

    public boolean writeNet(){return false;}
    public boolean shouldWrite(){
        return state!=null&&state.isGame()&&!state.isEditor()&&(net==null||!net.active())&&
            (pending!=null||team>=0&&(!groups.pins.isEmpty()||!positions.isEmpty()));
    }
    public void write(DataOutput out)throws IOException{
        // F10 may have kept projection disabled since loading the world.
        if(pending!=null){out.write(pending.bytes);return;}
        var live=liveBlocks();var bytes=new ByteArrayOutputStream();var data=new DataOutputStream(bytes);
        data.writeInt(VERSION);data.writeInt(team);
        // Keep the v1 rows: placement order encodes priority, member order breaks split ties.
        var boxes=new ArrayList<>(new HashSet<>(positions.values()));
        boxes.sort(Comparator.comparingLong(b->b.priority));
        Set<Integer> keys=new LinkedHashSet<>();
        for(var box:boxes)keys.addAll(box.members.keySet());
        keys.addAll(groups.pins.keySet());
        Map<Placement,Integer> ids=new IdentityHashMap<>();int count=0;
        for(int key:keys){
            String block=live.get(key);if(block==null)continue;
            int pin=groups.pins.getOrDefault(key,0);Placement box=positions.get(key);
            int id=0;
            if(box!=null&&block.equals(box.members.get(key))){
                Integer known=ids.get(box);
                if(known==null){id=-(ids.size()+1);ids.put(box,-id);}
                else id=known;
            }
            if(pin==0&&id==0)continue;
            if(++count>MAX||block.length()>256)return;
            data.writeInt(key);data.writeUTF(block);data.writeInt(pin);data.writeInt(id);
            if(id<0){data.writeFloat(box.point.x);data.writeFloat(box.point.y);}
            if(bytes.size()>LIMIT-4)return;
        }
        byte[] body=bytes.toByteArray();CRC32 crc=new CRC32();crc.update(body);
        out.write(body);out.writeInt((int)crc.getValue());
    }
    public void read(DataInput in)throws IOException{throw new IOException("Missing VA panel chunk length");}
    public void read(DataInput in,int size)throws IOException{
        pending=null;
        if(size<0)throw new IOException("Negative VA panel chunk length");
        if(size<12||size>LIMIT||net!=null&&net.active()){
            while(size>0){int n=in.skipBytes(size);if(n==0){in.readByte();n=1;}size-=n;}return;
        }
        byte[] bytes=new byte[size];in.readFully(bytes);
        // Decode in isolation: bad optional metadata must not partially change the world.
        try{pending=decode(bytes);}catch(IOException ignored){}
    }
    private static Snapshot decode(byte[] bytes)throws IOException{
        int length=bytes.length-4;
        CRC32 crc=new CRC32();crc.update(bytes,0,length);
        if(java.nio.ByteBuffer.wrap(bytes).getInt(length)!=(int)crc.getValue())return null;
        var in=new DataInputStream(new ByteArrayInputStream(bytes,0,length));
        if(in.readInt()!=VERSION)return null;
        int team=in.readInt();if(team<0||team>255)return null;
        Map<Integer,Pin> pins=new HashMap<>();Map<Integer,Placement> boxes=new LinkedHashMap<>();
        Set<Integer> seen=new HashSet<>();
        while(in.available()>0){
            int key=in.readInt();String block=in.readUTF();int pin=in.readInt(),id=in.readInt();
            if((key&0x80008000)!=0||!seen.add(key)||seen.size()>MAX||block.isEmpty()||block.length()>256||
                pin<0||pin==0&&id==0||id < -MAX||id>MAX)return null;
            if(pin>0)pins.put(key,new Pin(block,pin));
            if(id<0){
                id=-id;float x=in.readFloat(),y=in.readFloat();
                if(!coordinate(x)||!coordinate(y)||boxes.containsKey(id))return null;
                boxes.put(id,new Placement(x,y));
            }
            if(id!=0){var box=boxes.get(id);if(box==null)return null;box.members.put(key,block);}
        }
        return new Snapshot(team,pins,new ArrayList<>(boxes.values()),bytes);
    }
}
