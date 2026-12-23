package viola;

import arc.struct.StringMap;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import mindustry.content.SectorPresets;
import mindustry.game.Rules;
import mindustry.io.*;
import static viola.Checks.check;

final class SectorChecks {
    static void run(){
        var sector=SectorPresets.facility32m.sector;
        var rules=new Rules();rules.sector=sector;rules.planet=sector.planet;rules.winWave=45;
        var tags=StringMap.of("rules",JsonIO.write(rules),"sectorPreset","facility32m","wave","5","saved","42","mapname","test","build","160","playtime","123");
        var writer=SaveIO.getSaveWriter();byte[] body=new byte[8192];new Random(42).nextBytes(body);
        try{
            var bytes=new ByteArrayOutputStream();
            try(var out=new DataOutputStream(new DeflaterOutputStream(bytes))){
                out.write(SaveIO.header);out.writeInt(writer.version);
                writer.writeRegion("meta",out,d->writer.writeStringMap(d,tags));out.write(body);
            }
            byte[] snapshot=bytes.toByteArray();
            var exported=new ByteArrayOutputStream();
            SectorFiles.detach(new ByteArrayInputStream(snapshot),exported,sector);
            try(var in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(exported.toByteArray())))){
                SaveIO.readHeader(in);check(in.readInt()==writer.version,"snapshot version");
                int n=in.readInt();var map=writer.readStringMap(new DataInputStream(new ByteArrayInputStream(in.readNBytes(n))));
                var decoded=JsonIO.read(Rules.class,map.get("rules"));
                check(decoded.sector==null&&decoded.winWave==45&&decoded.planet==sector.planet,"test copy detached");
                check(map.get("sectorPreset","").isEmpty()&&map.get("wave").equals("5"),"preserve wave");
                check(map.getLong("playtime")==123 && map.getLong("saved")==42,"preserve nonzero game clock and timestamp");
                check(Arrays.equals(in.readAllBytes(),body),"unaltered map, entities and custom chunks");
            }
            check(JsonIO.read(Rules.class,tags.get("rules")).sector==sector,"unchanged original");
            try{SectorFiles.detach(new ByteArrayInputStream(snapshot),new ByteArrayOutputStream(),SectorPresets.groundZero.sector);throw new AssertionError("accepted different sector");}catch(IOException expected){}
            try{SectorFiles.detach(new ByteArrayInputStream(Arrays.copyOf(snapshot,snapshot.length-40)),new ByteArrayOutputStream(),sector);throw new AssertionError("accepted truncated data");}catch(IOException expected){}
            check(!SectorFiles.safeName("../bad:name").contains("/"),"user name is not a path");
            System.out.println("PASS: isolated sector metadata, cross-sector refusal, intact chunks, truncated input");
        }catch(IOException e){throw new AssertionError(e);}
    }
}
