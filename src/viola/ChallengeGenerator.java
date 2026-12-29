package viola;

import arc.Core;
import arc.mock.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.io.*;
import mindustry.type.*;
import mindustry.world.WorldParams;
import java.io.*;
import static mindustry.Vars.*;

/** Only constructed inside the isolated vanilla loader. Never borrow a running world or settings. */
public final class ChallengeGenerator {
    public ChallengeGenerator(){
        if(Core.app!=null||state!=null)throw new IllegalStateException("Expected isolated runtime");
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();
        Core.graphics=new MockGraphics();Core.files=new MockFiles();
        tree=new FileTree();customMapDirectory=Core.files.classpath("maps");mapPreviewDirectory=customMapDirectory;
        net=new mindustry.net.Net(null);mods=new mindustry.mod.Mods();maps=new mindustry.maps.Maps();
        Core.assets=new arc.assets.AssetManager(Core.files::internal,false);
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        // ContentLoader.init populates this registry. Without it LogicBuild drops code on map read.
        logicVars=new mindustry.logic.GlobalVars();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();
        waves=new Waves();logic=new Logic();indexer=new mindustry.ai.BlockIndexer();
        spawner=new mindustry.ai.WaveSpawner();asyncCore=new mindustry.async.AsyncCore();
        player=mindustry.gen.Player.create();player.team(Team.sharded);
        universe=new Universe();bases=new mindustry.ai.BaseRegistry();bases.load();
        content.loadColors();
    }
    Sector generate(boolean erekir,int id){
        logic.reset();
        Planet planet=erekir?Planets.erekir:Planets.serpulo;
        Sector sector=planet.sectors.get(id);
        if(erekir&&sector.preset==null)throw new IllegalArgumentException("No Erekir map");
        sector.info=new SectorInfo();planet.applyDefaultRules(planet.campaignRules);
        universe.updateLoadout((mindustry.world.blocks.storage.CoreBlock)planet.defaultCore);
        WorldParams params=new WorldParams();params.saveInfo=false;
        world.loadSector(sector,params);
        state.rules.sector=null;
        if(state.rules.defaultTeam.core()==null)throw new IllegalStateException("No player core: "+sector.id);
        return sector;
    }
    public byte[] worldBytes(boolean erekir,int id){
        generate(erekir,id);
        var bytes=new ByteArrayOutputStream();
        SaveIO.write(bytes,new SaveOptions());
        return bytes.toByteArray();
    }
    // MapIO also touches world.generating and the content mapper. Keep both paths isolated.
    // Only platform classes may cross the loader boundary.
    public Object[] raster(boolean erekir,int id)throws IOException{
        var sector=(erekir?Planets.erekir:Planets.serpulo).sectors.get(id);
        arc.graphics.Pixmap image;
        if(sector.preset!=null){
            image=MapIO.generatePreview(sector.preset.generator.map);
        }else{
            generate(erekir,id);
            image=MapIO.generatePreview(world.tiles);
        }
        try{
            int w=image.width,h=image.height;
            int[] pixels=new int[w*h];
            for(int y=0;y<h;y++)for(int x=0;x<w;x++)pixels[y*w+x]=image.getRaw(x,y);
            return new Object[]{w,h,pixels};
        }finally{image.dispose();}
    }
}
