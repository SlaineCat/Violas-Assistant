package viola;

import arc.files.Fi;
import arc.util.serialization.JsonReader;
import arc.util.serialization.JsonWriter;
import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.zip.*;
import mindustry.game.Rules;
import mindustry.io.*;
import mindustry.type.Sector;
import static mindustry.Vars.*;

/** Never register campaign snapshots with Saves.load: one sector must have one canonical slot. */
final class SectorFiles {
    static final DateTimeFormatter stamp=DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
    static String safeName(String raw){
        String name=raw.replaceAll("[^\\p{L}\\p{N} _-]","_").strip();
        if(name.length()>48)name=name.substring(0,48);
        return name.isEmpty()?"快照":name;
    }
    static Path root(){return dataDirectory.file().toPath().toAbsolutePath().normalize().resolve("viola-snapshots");}
    static Path folder(Sector sector){
        return root().resolve(sector==null?"games":safeName(sector.planet.name)+"-"+sector.id);
    }
    private static Path directory(Sector s)throws IOException{
        Path dir=folder(s);Files.createDirectories(root());
        if(!root().toRealPath().equals(root()))throw new IOException(Lang.t("快照目录已重定向","Snapshot directory redirected"));
        Files.createDirectories(dir);
        if(!dir.toRealPath().equals(dir))throw new IOException(Lang.t("快照子目录已重定向","Snapshot subdirectory redirected"));
        return dir;
    }
    static SaveMeta meta(Path path)throws IOException{
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))throw new IOException(Lang.t("存档无效：","Invalid save: ")+path.getFileName());
        try(var stream=SaveIO.getStream(new Fi(path.toFile()))){return SaveIO.getMeta(stream);}
    }
    static Path save(Sector sector,String name)throws IOException{
        return save(new SnapshotIndex.Scope(sector,"",""),name,false);
    }
    static Path save(SnapshotIndex.Scope scope,String name,boolean automatic)throws IOException{
        var sector=scope.sector();Path dir=directory(sector);
        var options=new SaveOptions();
        options.extraTags=arc.struct.StringMap.of(SnapshotIndex.typeKey,automatic?"auto":"manual",
            SnapshotIndex.sourceKey,scope.slot(),SnapshotIndex.labelKey,automatic?"回退前":SnapshotIndex.clean(name));
        Path temp=Files.createTempFile(dir,"writing-",".part");
        try{
            SaveIO.write(new Fi(temp.toFile()),options);
            validate(temp,sector);
            return Files.move(temp,dir.resolve(stamp.format(LocalDateTime.now())+"_"+safeName(name)+".msav"));
        }finally{discard(temp,sector);}
    }
    // SaveLoadEvent normally overwrites core inventories and wave from the live SectorInfo.
    // Strip just the campaign link in a separate v13 copy; preserve all binary regions verbatim.
    static void detach(InputStream source,OutputStream target,Sector sector)throws IOException{
        try(var in=new DataInputStream(new InflaterInputStream(source));var out=new DataOutputStream(new DeflaterOutputStream(target))){
            SaveIO.readHeader(in);int version=in.readInt();
            if(version!=13)throw new IOException(Lang.t("仅支持 160 系列的 v13 存档","Requires a v13 save from build 160"));
            var codec=SaveIO.getSaveWriter(version);int size=in.readInt();
            if(size<2||size>16*1024*1024)throw new IOException(Lang.t("元数据长度错误","Invalid metadata length"));
            var region=new DataInputStream(new ByteArrayInputStream(in.readNBytes(size)));
            var tags=codec.readStringMap(region);String raw=tags.get("rules");
            if(region.available()!=0||sector==null||raw==null||JsonIO.read(Rules.class,raw).sector!=sector)throw new IOException(Lang.t("不是当前区块的快照","Snapshot is from another sector"));
            var rules=new JsonReader().parse(raw);rules.remove("sector");
            tags.put("rules",rules.toJson(JsonWriter.OutputType.minimal));tags.remove("sectorPreset");
            if(JsonIO.read(Rules.class,tags.get("rules")).sector!=null)throw new IOException(Lang.t("无法解除区块关联","Could not detach sector"));
            out.write(SaveIO.header);out.writeInt(version);codec.writeRegion("meta",out,d->codec.writeStringMap(d,tags));
            if(in.transferTo(out)==0)throw new IOException(Lang.t("没有地图数据","No map data"));
        }
    }
    static void discard(Path path,Sector sector){
        try{
            Path absolute=path.toAbsolutePath().normalize();
            if(absolute.getParent().equals(folder(sector).toAbsolutePath().normalize())
                &&absolute.getFileName().toString().matches("(?:read|writing)-[0-9]+\\.part")&&!Files.isSymbolicLink(absolute))Files.deleteIfExists(absolute);
        }catch(IOException e){arc.util.Log.warn("Viola: could not remove temporary snapshot @",path);}
    }
    static void validate(Path source,Sector sector)throws IOException{
        var info=meta(source);
        if(info.rules.sector!=sector||info.isMap()||info.rules.editor)
            throw new IOException(Lang.t("快照与当前游戏不匹配","Snapshot does not match this game"));
        try(var in=SaveIO.getStream(new Fi(source.toFile()))){
            SaveIO.readHeader(in);
            if(in.readInt()!=13)throw new IOException(Lang.t("不支持的存档版本","Unsupported save version"));
            in.transferTo(OutputStream.nullOutputStream());
        }
    }
    static Path detached(Path source,Sector sector)throws IOException{
        validate(source,sector);
        Path temp=Files.createTempFile(directory(sector),"read-",".part");
        try{
            try(var in=Files.newInputStream(source);var out=Files.newOutputStream(temp)){
                if(sector==null)in.transferTo(out);else detach(in,out,sector);
            }
            var info=meta(temp);
            if(info.rules.sector!=null||info.rules.editor||info.isMap())throw new IOException(Lang.t("不是独立游戏存档","Not a standalone save"));
            return temp;
        }catch(IOException|RuntimeException e){discard(temp,sector);throw e;}
    }
}
