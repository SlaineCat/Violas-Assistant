package viola;

import arc.Core;
import java.io.*;
import java.util.*;
import java.util.zip.CRC32;
import mindustry.content.*;
import mindustry.gen.Unit;
import mindustry.io.SaveFileReader.CustomChunk;
import mindustry.type.UnitType;
import static mindustry.Vars.*;

/** Optional single-player manifest. Items and units are always read from the native save, never created here. */
final class CourierMemory implements CustomChunk {
    private static final int limit=2048,version=2;
    private final Courier owner;
    private List<Row> pending=List.of();
    CourierMemory(Courier owner){this.owner=owner;}
    void discard(){pending=List.of();}
    private static int type(UnitType t){return t==UnitTypes.flare?1:t==UnitTypes.poly?2:t==UnitTypes.mega?3:t==UnitTypes.zenith?4:0;}
    private static int cargo(Unit u){return u.stack.amount==0?0:u.stack.item==Items.silicon?1:u.stack.item==Items.phaseFabric?2:-1;}
    private record Row(int team,int id,int kind,int item,int amount,float x,float y,double flag,int target,boolean outbound){
        boolean matches(Unit u){return u!=null&&u.isValid()&&team==u.team.id&&id==u.id&&kind==type(u.type)&&item==cargo(u)
            &&amount==u.stack.amount&&flag==u.flag&&u.within(x,y,tilesize*2f);}
    }
    public boolean writeNet(){return false;}
    public boolean shouldWrite(){return Courier.local()&&Core.settings.getBool(Courier.enabled,false);}
    public void write(DataOutput out)throws IOException{
        var buf=new ByteArrayOutputStream();var data=new DataOutputStream(buf);data.writeInt(version);
        if(shouldWrite()){
            int count=0;
            for(Unit u:player.team().data().units){
                if(!owner.owned(u)||!CourierFleet.idle(u,player.team())||cargo(u)<0||type(u.type)==0)continue;
                if(++count>limit)break;
                data.writeByte(u.team.id);data.writeInt(u.id);data.writeByte(type(u.type));data.writeByte(cargo(u));data.writeInt(u.stack.amount);
                data.writeFloat(u.x);data.writeFloat(u.y);data.writeDouble(u.flag);
                var trip=owner.manifest(u);
                data.writeInt(trip==null||!trip.line||trip.stops.isEmpty()?-1:trip.stops.peek().key().target().pos());
                data.writeBoolean(trip!=null&&trip.picked);
            }
        }
        var bytes=buf.toByteArray();var crc=new CRC32();crc.update(bytes);out.write(bytes);out.writeInt((int)crc.getValue());
    }
    public void read(DataInput in)throws IOException{throw new IOException("Missing courier chunk length");}
    public void read(DataInput in,int size)throws IOException{
        discard();
        if(size<0)throw new IOException("Negative courier chunk length");
        if(size<8||size>8+limit*32||net!=null&&net.active()){
            while(size>0){int n=in.skipBytes(size);if(n==0){in.readByte();n=1;}size-=n;}return;
        }
        byte[] bytes=new byte[size-4];in.readFully(bytes);var crc=new CRC32();crc.update(bytes);if((int)crc.getValue()!=in.readInt())return;
        var data=new DataInputStream(new ByteArrayInputStream(bytes));int format=data.readInt();if(format!=1&&format!=version)return;
        int width=format==1?27:32;if((size-8)%width!=0||(size-8)/width>limit)return;
        var rows=new ArrayList<Row>();var ids=new HashSet<Integer>();
        while(data.available()>0){
            var r=new Row(data.readUnsignedByte(),data.readInt(),data.readUnsignedByte(),data.readUnsignedByte(),data.readInt(),data.readFloat(),data.readFloat(),data.readDouble(),format==1?-1:data.readInt(),format!=1&&data.readBoolean());
            if(!ids.add(r.id)||r.kind<1||r.kind>4||r.item>2||r.amount<0||!Float.isFinite(r.x)||!Float.isFinite(r.y)||!Double.isFinite(r.flag))return;
            rows.add(r);
        }
        pending=rows;
    }
    void apply(Iterable<Unit> units){
        if(pending.isEmpty())return;
        var byId=new HashMap<Integer,Unit>();for(var u:units)byId.put(u.id,u);
        if(byId.isEmpty())return;
        for(var row:pending){var u=byId.get(row.id);if(row.matches(u))owner.continueSaved(u,row.target,row.outbound);}
        discard();
    }
}
