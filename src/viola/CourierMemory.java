package viola;

import arc.Core;
import java.io.*;
import java.util.*;
import java.util.zip.CRC32;
import mindustry.content.*;
import mindustry.gen.Unit;
import mindustry.io.SaveFileReader.CustomChunk;
import mindustry.type.*;
import static mindustry.Vars.*;
import static viola.CourierPlan.*;

/** Local save only, including host checkpoints. Joining clients receive native inventory only. */
final class CourierMemory implements CustomChunk {
    private static final int limit=2048,version=3,maxStops=80,maxBytes=2*1024*1024;
    private final Courier owner;
    private List<Row> pending=List.of();
    private byte[] original;
    CourierMemory(Courier owner){this.owner=owner;}
    void discard(){pending=List.of();original=null;}
    private static int type(UnitType t){return t==UnitTypes.flare?1:t==UnitTypes.poly?2:t==UnitTypes.mega?3:t==UnitTypes.zenith?4:0;}
    private static int item(Item item){return item==Items.silicon?1:item==Items.phaseFabric?2:-1;}
    private static int cargo(Unit u){return u.stack.amount==0?0:item(u.stack.item);}
    record Delivery(int pos,int amount){}
    record Order(int core,Item item,int load,boolean picked,boolean line,boolean relay,boolean waiting,
                 float remaining,List<Delivery> stops){}
    record Row(int team,int id,int kind,int item,int amount,float x,float y,double flag,int target,boolean outbound,
               int slot,int next,float cooldown,Order order){
        boolean matches(Unit u){return u!=null&&u.isValid()&&team==u.team.id&&id==u.id&&kind==type(u.type)&&item==cargo(u)
            &&amount==u.stack.amount&&flag==u.flag&&u.within(x,y,tilesize*2f);}
    }
    public boolean writeNet(){return false;}
    public boolean shouldWrite(){return Courier.local()&&Core.settings.getBool(Courier.enabled,false);}
    public void write(DataOutput out)throws IOException{
        // A paused save immediately after loading must not replace unread orders with an empty table.
        if(original!=null&&shouldWrite()){out.write(original);return;}
        var buf=new ByteArrayOutputStream();var data=new DataOutputStream(buf);data.writeInt(version);
        if(shouldWrite()){
            int count=0;
            for(Unit u:player.team().data().units){
                if(!owner.owned(u)||!CourierFleet.idle(u,player.team())||cargo(u)<0||type(u.type)==0)continue;
                Trip trip=owner.manifest(u);
                if(trip!=null&&(trip.stops.size()>maxStops||item(trip.item)<0))continue;
                if(++count>limit)break;
                data.writeByte(u.team.id);data.writeInt(u.id);data.writeByte(type(u.type));data.writeByte(cargo(u));data.writeInt(u.stack.amount);
                data.writeFloat(u.x);data.writeFloat(u.y);data.writeDouble(u.flag);
                data.writeInt(owner.lines.slot(u));data.writeInt(owner.lines.nextSite(u));data.writeFloat(owner.cooldownLeft(u));
                data.writeBoolean(trip!=null);
                if(trip==null)continue;
                data.writeInt(trip.core.pos());data.writeByte(item(trip.item));data.writeInt(trip.load);
                data.writeBoolean(trip.picked);data.writeBoolean(trip.line);data.writeBoolean(trip.relay);data.writeBoolean(trip.awaitingRoom);
                data.writeFloat(owner.remaining(trip.ready));data.writeByte(trip.stops.size());
                for(var stop:trip.stops){data.writeInt(stop.key().target().pos());data.writeInt(stop.amount());}
            }
        }
        var bytes=buf.toByteArray();var crc=new CRC32();crc.update(bytes);out.write(bytes);out.writeInt((int)crc.getValue());
    }
    public void read(DataInput in)throws IOException{throw new IOException("Missing courier chunk length");}
    public void read(DataInput in,int size)throws IOException{
        discard();
        if(size<0)throw new IOException("Negative courier chunk length");
        if(size<8||size>maxBytes||!Multiplayer.authority()){
            while(size>0){int n=in.skipBytes(size);if(n==0){in.readByte();n=1;}size-=n;}return;
        }
        byte[] bytes=new byte[size];in.readFully(bytes);var crc=new CRC32();crc.update(bytes,0,size-4);
        if((int)crc.getValue()!=java.nio.ByteBuffer.wrap(bytes).getInt(size-4))return;
        try{
            var data=new DataInputStream(new ByteArrayInputStream(bytes,0,size-4));int format=data.readInt();if(format<1||format>version)return;
            var rows=new ArrayList<Row>();var ids=new HashSet<Integer>();var slots=new HashSet<Integer>();
            while(data.available()>0){
                if(rows.size()>=limit)return;
                int team=data.readUnsignedByte(),id=data.readInt(),kind=data.readUnsignedByte(),cargo=data.readUnsignedByte(),amount=data.readInt();
                float x=data.readFloat(),y=data.readFloat();double flag=data.readDouble();
                if(!ids.add(id)||kind<1||kind>4||cargo>2||amount<0||(cargo==0)!=(amount==0)||!Float.isFinite(x)||!Float.isFinite(y)||!Double.isFinite(flag))return;
                int target=-1,slot=-1,next=-1;float cooldown=0;boolean outbound=false;Order order=null;
                if(format==2){target=data.readInt();outbound=data.readBoolean();}
                if(format==3){
                    slot=data.readInt();next=data.readInt();cooldown=data.readFloat();
                    if(slot< -1||slot>=limit||slot>=0&&!slots.add(slot)||!validTime(cooldown))return;
                    if(data.readBoolean()){
                        int core=data.readInt(),goods=data.readUnsignedByte(),load=data.readInt();
                        boolean picked=data.readBoolean(),line=data.readBoolean(),relay=data.readBoolean(),waiting=data.readBoolean();
                        float remaining=data.readFloat();int count=data.readUnsignedByte();
                        if(goods<1||goods>2||cargo!=0&&cargo!=goods||load<1||load<amount||picked&&amount!=load||count>maxStops||!validTime(remaining))return;
                        var stops=new ArrayList<Delivery>();var positions=new HashSet<Integer>();
                        for(int i=0;i<count;i++){
                            int pos=data.readInt(),quantity=data.readInt();if(quantity<1||quantity>10000||!positions.add(pos))return;
                            stops.add(new Delivery(pos,quantity));
                        }
                        order=new Order(core,goods==1?Items.silicon:Items.phaseFabric,load,picked,line,relay,waiting,remaining,stops);
                    }
                }
                rows.add(new Row(team,id,kind,cargo,amount,x,y,flag,target,outbound,slot,next,cooldown,order));
            }
            if(!rows.isEmpty()){pending=rows;original=bytes;}
        }catch(EOFException ignored){discard();}
    }
    private static boolean validTime(float f){return Float.isFinite(f)&&f>=0&&f<=36000;}
    void apply(Iterable<Unit> units){
        if(pending.isEmpty())return;
        var byId=new HashMap<Integer,Unit>();for(var u:units)byId.put(u.id,u);
        if(byId.isEmpty())return;
        for(var row:pending){var u=byId.get(row.id);if(row.matches(u))owner.continueSaved(u,row);}
        discard();
    }
}
