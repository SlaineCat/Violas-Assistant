package viola;

import arc.Core;
import arc.util.Log;
import java.io.*;
import java.util.*;
import mindustry.gen.Building;
import mindustry.io.SaveFileReader.CustomChunk;
import static mindustry.Vars.*;
import static viola.Flow.*;

/** Rolling per-building measurements. 5 samples per simulation second, never per rendered frame. */
final class History implements CustomChunk {
    static final int HZ=5, MAX=60*HZ, LIMIT=8*1024*1024;
    private final Map<Integer,Series> rows=new HashMap<>();
    private int generation;
    private float elapsed;
    private int team=-1;
    private byte[] pending;
    static int window(){return HZ*Math.max(1,Math.min(60,Core.settings.getInt("va-seconds",10)));}
    static final class Series {
        final Building owner;
        final int signature,width;
        final float[] ring;
        final double[] sums;
        final Line[] schema;
        int cursor,count,window,seen;
        Series(Site s,int key){
            owner=s.live;signature=key;width=4+s.lines.size()*2;
            ring=new float[MAX*width];sums=new double[width];schema=s.lines.toArray(Line[]::new);
        }
        // Fuel/booster rows may appear or disappear without changing the building.
        // Preserve samples for unchanged products, rather than restarting the clock.
        void inherit(Series old){
            cursor=old.cursor;count=old.count;
            for(int k=0;k<count;k++)System.arraycopy(old.ring,k*old.width,ring,k*width,4);
            for(int j=0;j<schema.length;j++)for(int i=0;i<old.schema.length;i++){
                if(schema[j].resource!=old.schema[i].resource||schema[j].input!=old.schema[i].input)continue;
                for(int k=0;k<count;k++)System.arraycopy(old.ring,k*old.width+4+2*i,ring,k*width+4+2*j,2);
                break;
            }
        }
        void resize(int n){
            if(window==n)return;
            window=n;Arrays.fill(sums,0);
            for(int i=1;i<=Math.min(count,n);i++){
                int at=(cursor+MAX-i)%MAX*width;
                for(int j=0;j<width;j++)sums[j]+=ring[at+j];
            }
        }
        void put(int j,float value){
            if(!Float.isFinite(value))value=0;
            if(count>=window)sums[j]-=ring[((cursor+MAX-window)%MAX)*width+j];
            sums[j]+=value;ring[cursor*width+j]=value;
        }
        void record(Site s,int n){
            resize(n);
            put(0,s.actualPowerIn);put(1,s.actualPowerOut);put(2,s.actualHeat);
            float work=s.work;
            int j=4;
            for(Line l:s.lines){
                float cap=l.supplied?l.accelerated:l.normal;
                put(j++,l.actual);put(j++,cap);
                if(work<0&&!l.input&&cap>0)work=l.actual/cap;
            }
            put(3,Math.min(1,Math.max(0,work)));
            cursor=(cursor+1)%MAX;count=Math.min(MAX,count+1);
        }
        float mean(int i){return (float)(sums[i]/Math.min(count,window));}
        void apply(Site s,int n){
            resize(n);s.actualPowerIn=mean(0);s.actualPowerOut=mean(1);s.actualHeat=mean(2);s.work=mean(3);
            for(int i=0;i<s.lines.size();i++){
                Line l=s.lines.get(i);int j=4+2*i;
                Line avg=new Line(l.resource,l.input,l.normal,l.accelerated,mean(j),l.supplied);
                avg.capacity=mean(j+1);avg.measured=avg.capacity>0?avg.actual/avg.capacity:0;
                s.lines.set(i,avg);
            }
        }
    }
    private static int signature(Site s){
        int h=31*s.block.name.hashCode()+s.rotation;
        for(Line l:s.lines){h=31*h+l.resource.name.hashCode();h=31*h+l.resource.getContentType().ordinal()*2+(l.input?1:0);}
        return h;
    }
    void clear(){rows.clear();elapsed=0;team=-1;}
    void discard(){clear();pending=null;}
    boolean due(float delta){
        if(!Float.isFinite(delta)||delta<=0)return false;
        elapsed+=delta;if(elapsed<60f/HZ)return false;
        elapsed%=60f/HZ;return true;
    }
    void record(List<Site> sites,int teamId,int n){
        if(team!=teamId){clear();team=teamId;}
        generation++;
        for(Site s:sites)if(s.live!=null){
            int pos=s.key(),key=signature(s);Series r=rows.get(pos);
            if(r==null||r.owner!=s.live||r.signature!=key||r.width!=4+s.lines.size()*2){
                Series old=r;r=new Series(s,key);
                if(old!=null&&old.owner==s.live)r.inherit(old);
                rows.put(pos,r);
            }
            r.record(s,n);r.seen=generation;
        }
        rows.values().removeIf(r->r.seen!=generation);
    }
    void apply(List<Site> sites,int n){
        for(Site s:sites)if(s.live!=null){
            Series r=rows.get(s.key());
            if(r!=null&&r.owner==s.live&&r.width==4+s.lines.size()*2&&r.signature==signature(s))r.apply(s,n);
        }
    }
    // Local save only. Unknown chunks are skipped by Mindustry. Keep the snapshot
    // bounded; save one mean per channel rather than writing the complete ring.
    public boolean writeNet(){return false;}
    public boolean shouldWrite(){
        return Core.settings.getBool("va-history",true)&&!rows.isEmpty()&&state!=null&&state.isGame()&&!state.isEditor()&&(net==null||!net.active());
    }
    public void write(DataOutput out)throws IOException{
        out.writeInt(1);out.writeInt(team);int bytes=8;
        for(var entry:rows.entrySet()){
            Series r=entry.getValue();if(r.width>512)continue;
            bytes+=12+4*r.width;if(bytes>LIMIT)break;
            out.writeInt(entry.getKey());out.writeInt(r.signature);
            out.writeShort(Math.min(r.count,r.window));out.writeShort(r.width);
            for(int i=0;i<r.width;i++)out.writeFloat(r.mean(i));
        }
    }
    public void read(DataInput in)throws IOException{throw new IOException("Missing VA chunk length");}
    public void read(DataInput in,int size)throws IOException{
        pending=null;
        if(size<0)throw new IOException("Negative VA chunk length");
        if(size>LIMIT||!Core.settings.getBool("va-history",true)||net!=null&&net.active()){
            while(size>0){int step=in.skipBytes(size);if(step==0){in.readByte();step=1;}size-=step;}return;
        }
        byte[] data=new byte[size];in.readFully(data);pending=data;
    }
    boolean waiting(){return pending!=null;}
    void restore(List<Site> sites,int teamId,int n){
        if(pending==null)return;
        byte[] data=pending;pending=null;
        try(var in=new DataInputStream(new ByteArrayInputStream(data))){
            if(in.readInt()!=1||in.readInt()!=teamId)return;
            Map<Integer,Site> live=new HashMap<>();for(Site s:sites)if(s.live!=null)live.put(s.key(),s);
            team=teamId;
            while(in.available()>0){
                int pos=in.readInt(),key=in.readInt(),count=in.readUnsignedShort(),width=in.readUnsignedShort();
                if(count<1||count>MAX||width<4||width>512)throw new IOException("Invalid VA history");
                Site s=live.remove(pos);
                if(s==null||key!=signature(s)||width!=4+s.lines.size()*2){in.skipNBytes(width*4L);continue;}
                Series r=new Series(s,key);r.count=count;r.cursor=count%MAX;
                for(int j=0;j<width;j++){
                    float mean=in.readFloat();if(!Float.isFinite(mean))throw new IOException("Invalid VA mean");
                    for(int i=0;i<count;i++)r.ring[i*width+j]=mean;
                }
                r.resize(n);rows.put(pos,r);
            }
        }catch(IOException e){clear();Log.warn("Viola: ignoring invalid production history: @",e.getMessage());}
    }
}
