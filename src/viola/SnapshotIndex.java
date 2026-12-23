package viola;

import arc.util.Strings;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Pattern;
import mindustry.game.Saves.SaveSlot;
import mindustry.io.SaveMeta;
import mindustry.type.Sector;
import static mindustry.Vars.*;

/** File identities are captured for one UI session. X slots are references, never cleanup targets. */
final class SnapshotIndex {
    static final String relative="va-sl-relative",showX="va-sl-show-x";
    static final String sourceKey="viola-source",typeKey="viola-kind",labelKey="viola-label";
    static final Pattern fileName=Pattern.compile("^\\d{8}-\\d{6}-\\d{3}_.+\\.msav$");
    static final DateTimeFormatter clock=DateTimeFormatter.ofPattern("HH:mm");
    static String time(LocalDateTime when,LocalDateTime now,boolean ago){
        if(Lang.en()){
            if(ago&&!when.isAfter(now)&&!when.isBefore(now.minusYears(2))){
                long s=ChronoUnit.SECONDS.between(when,now),m=ChronoUnit.MONTHS.between(when,now);
                return s==0?"Just now":(s<60?s+"s":s<3600?s/60+"m":s<86400?s/3600+"h":m<1?s/86400+"d":m<12?m+"mo":m/12+"y")+" ago";
            }
            return when.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        }
        var d=when.toLocalDate();var n=now.toLocalDate();
        if(ago&&!when.isAfter(now)&&!when.isBefore(now.minusYears(2))){
            long seconds=ChronoUnit.SECONDS.between(when,now);
            if(seconds<60)return seconds==0?"刚刚":seconds+"秒前";
            if(seconds<3600)return seconds/60+"分钟前";
            if(seconds<86400)return seconds/3600+"小时前";
            long months=ChronoUnit.MONTHS.between(when,now);
            if(months<1)return seconds/86400+"天前";
            if(months<12)return months+"个月前";
            return months/12+"年前";
        }
        String date=d.equals(n)?"":(d.getYear()!=n.getYear()?d.getYear()+"年":"")+
            (YearMonth.from(d).equals(YearMonth.from(n))?"":d.getMonthValue()+"月")+d.getDayOfMonth()+"日 ";
        return date+clock.format(when);
    }
    static String playtime(long millis){long m=Math.max(0,millis)/60000;return m/60+":"+(m%60<10?"0":"")+m%60;}
    static String clean(String value){return value==null?"":Strings.stripColors(value).replace('\n',' ').strip();}
    static String sectorName(Sector s){
        String planet=s.planet.name,name=clean(s.name());
        if(name.isEmpty()||name.equals(String.valueOf(s.id)))name="#"+s.id;
        return Character.toUpperCase(planet.charAt(0))+planet.substring(1)+" · "+name;
    }
    static String label(String file,int id,int wave){
        String name=fileName.matcher(file).matches()?file.substring(20,file.length()-5):file;
        return name.equals("区块"+id+"-波次"+wave)||name.equals("区块"+id)||name.equals("快照")?"":name;
    }
    record Scope(Sector sector,String map,String slot){
        static Scope current(){
            var s=state.getSector();if(s!=null)return new Scope(s,"","");
            var current=control.saves.getCurrent();
            return new Scope(null,clean(state.map.name()),current==null?"":current.file.nameWithoutExtension());
        }
        String group(){return sector==null?(map.isBlank()?Lang.t("自定义地图","Custom map"):map):sectorName(sector);}
        boolean accepts(Item item){
            if(sector!=null)return item.sector==sector;
            // A fresh map may acquire its first ordinary save after the checkpoint.
            return item.sector==null&&map.equals(item.map)&&(item.slot.isEmpty()||slot.equals(item.slot));
        }
    }
    record Item(Path path,Sector sector,String map,String slot,String title,int wave,long played,long timestamp,
                boolean passive,boolean external,BasicFileAttributes identity){
        String group(){return new Scope(sector,map,slot).group();}
        String detail(){String shown=passive?Lang.t("回退前","Before rollback"):title;return (shown.isBlank()?"":shown+"   ")+Lang.t("第 ","Wave ")+wave+Lang.t(" 波   游戏时间 ","   Playtime ")+playtime(played);}
        String when(LocalDateTime now,boolean ago){return Brief.text("",Lang.t("保存时间  ","Saved  "))+time(LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp),ZoneId.systemDefault()),now,ago);}
        void verify()throws IOException{
            if(!external&&!managed(path))throw new IOException(Lang.t("快照路径已变更","Snapshot path changed"));
            var current=attrs(path);
            if(!current.isRegularFile()||current.size()!=identity.size()||!current.lastModifiedTime().equals(identity.lastModifiedTime())
                ||!Objects.equals(current.fileKey(),identity.fileKey()))throw new IOException(Lang.t("文件已变更，请刷新","File changed. Refresh the list."));
        }
    }
    private static BasicFileAttributes attrs(Path p)throws IOException{return Files.readAttributes(p,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);}
    static boolean managed(Path path)throws IOException{
        Path root=SectorFiles.root();Path p=path.toAbsolutePath().normalize();
        if(!p.startsWith(root)||root.relativize(p).getNameCount()!=2||!fileName.matcher(p.getFileName().toString()).matches())return false;
        return Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&p.toRealPath().equals(p)&&root.toRealPath().equals(root)&&p.getParent().toRealPath().equals(p.getParent());
    }
    static Item entry(Path path,SaveMeta meta,SaveSlot external)throws IOException{
        var p=path.toAbsolutePath().normalize();Sector s=meta.rules.sector;var tags=meta.tags;
        if(meta.isMap()||meta.rules.editor)throw new IOException(Lang.t("地图文件","Map file"));
        String kind=tags.get(typeKey,"");String file=p.getFileName().toString();
        if(external==null&&(!managed(p)||!p.getParent().equals(SectorFiles.folder(s))||(s==null&&kind.isEmpty())))throw new IOException(Lang.t("未知来源","Unknown source"));
        String name=external!=null?"X #"+external.file.nameWithoutExtension()+" · "+clean(external.getName()):
            tags.get(labelKey,label(file,s==null?-1:s.id,meta.wave));
        boolean passive=external==null&&(kind.equals("auto")||kind.isEmpty()&&name.equals("回退前"));
        return new Item(p,s,clean(tags.get("mapname","")),tags.get(sourceKey,""),name,meta.wave,meta.timePlayed,meta.timestamp,passive,external!=null,attrs(p));
    }
    static void delete(Item item)throws IOException{
        if(item.external)throw new IOException(Lang.t("只读存档","Read-only save"));
        item.verify();var checked=entry(item.path,SectorFiles.meta(item.path),null);
        if(checked.timestamp!=item.timestamp||checked.sector!=item.sector||checked.passive!=item.passive)throw new IOException(Lang.t("快照已变更","Snapshot changed"));
        item.verify();Files.delete(item.path);
    }
    final List<Item> items=new ArrayList<>();int skipped;
    void scan(Scope scope,boolean includeExternal)throws IOException{
        items.clear();skipped=0;
        Path root=SectorFiles.root();
        if(Files.isDirectory(root,LinkOption.NOFOLLOW_LINKS)&&root.toRealPath().equals(root)){
            try(var paths=Files.walk(root,2)){
                for(var p:paths.filter(path->fileName.matcher(path.getFileName().toString()).matches()).toList()){
                    if(scope!=null&&!p.getParent().equals(SectorFiles.folder(scope.sector)))continue;
                    try{
                        if(!managed(p))continue;
                        var item=entry(p,SectorFiles.meta(p),null);
                        if(scope==null||scope.accepts(item))items.add(item);
                    }catch(IOException|RuntimeException bad){skipped++;}
                }
            }
        }
        if(includeExternal)for(var slot:control.saves.getSaveSlots()){
            if(slot.meta==null||slot.getSector()==null||!slot.file.name().matches("[0-9]+\\.msav"))continue;
            if(scope!=null&&scope.sector!=slot.getSector())continue;
            try{items.add(entry(slot.file.file().toPath(),slot.meta,slot));}catch(IOException|RuntimeException bad){skipped++;}
        }
        items.sort(Comparator.comparingLong(Item::timestamp).reversed());
    }
}
