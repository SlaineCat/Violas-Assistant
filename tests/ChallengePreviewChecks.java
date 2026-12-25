package viola;

import java.nio.file.*;
import java.util.*;
import mindustry.content.*;
import mindustry.io.MapIO;
import mindustry.type.Sector;
import static mindustry.Vars.*;

/** Temporary cache and mock content only, no scene or GL. */
public final class ChallengePreviewChecks {
    private static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    private static void preset(ChallengeMaps maps,Sector s)throws Exception{
        var map=s.preset.generator.map;
        var info=s.info;var tiles=world.tiles;
        map.spawns=12345;
        var card=maps.image(s,256).get();
        var detail=maps.image(s,ChallengePreview.maxSide).get();
        check(map.spawns==12345&&s.info==info&&world.tiles==tiles,"preview changed caller state");
        check(detail.width()==map.width&&detail.height()==map.height,"native resolution");
        check(Math.max(card.width(),card.height())==Math.min(256,Math.max(map.width,map.height)),"card size");
        check(Math.abs(card.width()*map.height-card.height()*map.width)<=Math.max(map.width,map.height)/2,"aspect");
        check(Arrays.equals(detail.fit(256).pixels(),card.pixels()),"same source for card and detail");
        var expected=MapIO.generatePreview(map);
        try{
            for(int y=0;y<map.height;y++)for(int x=0;x<map.width;x++)
                if(detail.pixels()[y*map.width+x]!=expected.getRaw(x,y))throw new AssertionError("MapIO mismatch: "+s.id+" at "+x+","+y);
        }finally{expected.dispose();}
        System.out.println(s.planet.name+" #"+s.id+" "+map.width+"x"+map.height+" -> "+card.width()+"x"+card.height());
    }
    private static void restart(Path root,Sector sector)throws Exception{
        var file=ChallengePreview.path(root,"mock",false,sector.id);
        var thumb=ChallengePreview.cardPath(file);
        var source=new ChallengePreview(512,320,new Random(8).ints(512*320).toArray());
        var expected=source.fit(256);
        check(source.save(file),"seed simulated v2 cache");
        try(var maps=new ChallengeMaps(root,"mock")){
            check(Arrays.equals(maps.preview(sector,256).get(),expected.pixels()),"migrate v2 lazily");
            check(maps.nativeReads==1&&maps.downscales==1&&maps.rasters==0,"one initial decode and fit");
        }
        for(int i=0;i<10;i++)try(var maps=new ChallengeMaps(root,"mock")){
            check(Arrays.equals(maps.preview(sector,256).get(),expected.pixels()),"warm disk card");
            check(maps.cardHits==1&&maps.nativeReads==0&&maps.downscales==0&&maps.rasters==0,"cold process uses card only");
            check(Arrays.equals(maps.preview(sector,1024).get(),source.pixels()),"detail never upscales thumbnail");
        }
        System.out.println("10 fresh loaders: 10 card hits, 0 native reads, 0 downscales, 0 generations before detail");
        byte[] bytes=Files.readAllBytes(thumb);bytes[bytes.length-8]^=1;Files.write(thumb,bytes);
        try(var maps=new ChallengeMaps(root,"mock")){
            check(Arrays.equals(maps.preview(sector,256).get(),expected.pixels())&&maps.downscales==1&&maps.rasters==0,"card CRC repair from native");
            check(ChallengePreview.load(thumb,ChallengePreview.Stamp.read(file))!=null,"card repaired on disk");
        }
        var replacement=new ChallengePreview(512,320,new int[512*320]);replacement.save(file);
        try(var maps=new ChallengeMaps(root,"mock")){
            check(Arrays.equals(maps.preview(sector,256).get(),replacement.fit(256).pixels())&&maps.cardHits==0,"source replacement invalidates card");
        }
        Files.write(file,new byte[3]);
        try(var maps=new ChallengeMaps(root,"mock")){
            check(maps.image(sector,256).get()!=null&&maps.rasters==1,"bad source with old card regenerates");
            check(ChallengePreview.load(file)!=null,"native repair persisted");
        }
        Path blocked=Files.createTempFile(root,"not-a-directory",".tmp");
        try(var maps=new ChallengeMaps(blocked,"mock")){
            var card=maps.image(sector,256).get();var detail=maps.image(sector,1024).get();
            check(Arrays.equals(detail.fit(256).pixels(),card.pixels())&&maps.rasters==1,"unwritable cache, native reuse");
        }
    }
    public static void main(String[] args)throws Exception{
        ChallengeBrowserChecks.init();content.loadColors();
        check(new ChallengePreview(1,300,new int[300]).fit(128).width()==1,"minimum dimension");
        check(new ChallengePreview(2,1,new int[]{0xff0000ff,0x0000ffff}).fit(1).pixels()[0]==0x7f007fff,"retain both pixels");
        Path root=Files.createTempDirectory(Files.createDirectories(Path.of("build","preview070")),"preview-");
        var sector=SectorPresets.groundZero.sector;
        restart(root,sector);
        var file=ChallengePreview.path(root,"160.8",false,sector.id);
        check(file.getParent().endsWith("v2-160.8"),"retire old thumbnail cache");
        check(!file.equals(ChallengePreview.path(root,"160.9",false,sector.id)),"version separation");
        check(!file.equals(ChallengePreview.path(root,"160.8",true,sector.id)),"planet separation");
        new ChallengePreview(1025,1,new int[1025]).save(file);
        check(ChallengePreview.load(file)==null,"oversize rejected");
        int[] pixels=new Random(5).ints(128*64).toArray();
        new ChallengePreview(128,64,pixels).save(file);
        var hit=ChallengePreview.load(file);
        check(hit.width()==128&&hit.height()==64&&Arrays.equals(hit.pixels(),pixels),"rectangular cache round trip");
        byte[] bytes=Files.readAllBytes(file);bytes[bytes.length/2]^=7;Files.write(file,bytes);
        check(ChallengePreview.load(file)==null,"corrupt cache rejected");
        Files.write(file,new byte[3]);check(ChallengePreview.load(file)==null,"truncated cache rejected");
        try(var maps=new ChallengeMaps(root,"160.8")){
            preset(maps,sector);
            check(Arrays.stream(ChallengePreview.load(file).pixels()).distinct().count()>3,"repair persisted");
            var numbered=Planets.serpulo.sectors.get(55);
            check(ChallengeBrowser.numbered(numbered)&&numbered.preset!=null,"numbered preset fixture");
            preset(maps,numbered);preset(maps,SectorPresets.siege.sector);
            var generated=Planets.serpulo.sectors.get(1);
            check(generated.preset==null,"procedural fixture");
            var info=generated.info;var tiles=world.tiles;
            var small=maps.image(generated,256);
            var large=maps.image(generated,ChallengePreview.maxSide).get();
            check(tiles==world.tiles&&generated.info==info&&Arrays.stream(large.pixels()).distinct().count()>3,"isolated terrain");
            check(Arrays.equals(large.fit(256).pixels(),small.get().pixels()),"procedural card from full image");
            check(maps.image(generated,ChallengePreview.maxSide).get()==large,"reuse native raster");
            preset(maps,Planets.serpulo.sectors.get(0)); // Switch back after loading a procedural world.
            check(maps.fresh(sector).get().length>0&&tiles==world.tiles,"fresh world remains isolated after preview");
        }
        hit.save(file);
        try(var maps=new ChallengeMaps(root,"160.8")){
            check(Arrays.equals(maps.preview(sector,512).get(),pixels),"new browser uses disk across sizes");
        }
        System.out.println("PASS: native preset previews, isolated terrain, aspect, shared v2 cache and corruption repair");
    }
}
