package viola;

import arc.Events;
import arc.util.Log;
import java.io.*;
import java.util.IdentityHashMap;
import mindustry.game.*;
import mindustry.game.EventType.*;
import mindustry.gen.Building;
import mindustry.gen.Call;
import mindustry.io.SaveFileReader.CustomChunk;
import mindustry.io.SaveVersion;
import static mindustry.Vars.*;

/** Change only fog. Reapplying the whole campaign preset also changes AI and wave rules. */
final class FogSwitch {
    private static final String dynamic="viola-fog-dynamic";
    private static final SeenBuildings memory=new SeenBuildings();
    private static boolean installed,previous;

    static void install(){
        if(installed)return;
        installed=true;
        Registry.keepExploration();
        SaveVersion.addCustomChunk("violas-assistant-seen-v1",memory);
        Events.on(ResetEvent.class,e->clear());
        Events.on(WorldLoadBeginEvent.class,e->clear());
        Events.on(WorldLoadEvent.class,e->{
            previous=state.rules.fog;
            // The planet may already have switched off fog while this sector was away.
            // Building.readBase still supplies its last saved flags before custom chunks.
            if(!previous&&state.isCampaign())memory.capture();
        });
        // Includes changes from the native rules dialog and NetClient.setRules.
        Events.run(Trigger.update,FogSwitch::changed);
        Events.run(Trigger.preDraw,FogSwitch::changed);
    }
    private static void clear(){previous=false;memory.seen.clear();}

    static void input(){
        if(!toggle()){
            if(net.client())ui.showInfoFade(Lang.t("仅房主可切换战争迷雾","Only the host can toggle fog of war"),1.5f);
            return;
        }
        String status=state.rules.fog?Lang.t("战争迷雾已开启","Fog of war on"):Lang.t("战争迷雾已关闭","Fog of war off");
        ui.showInfoFade(status+(state.isCampaign()?Lang.t(" · 已同步本星战役"," · Synced with this planet")
            :Brief.text("",Lang.t(" · 仅当前存档"," · This save only"))),1.5f);
    }
    static boolean toggle(){
        if(net.client()||!state.isGame()||state.isEditor()||state.gameOver||world.isGenerating())return false;
        var r=state.rules;
        boolean campaign=state.isCampaign();
        var planet=campaign?state.getPlanet():null;
        if(campaign&&(planet==null||planet.campaignRules==null||!planet.allowCampaignRules))return false;
        changed();
        // Custom maps can use dynamic vision without black unexplored terrain.
        if(r.fog&&!r.staticFog&&!campaign)r.tags.put(dynamic,"true");
        r.fog=!r.fog;
        r.staticFog=r.fog&&(campaign||!r.tags.getBool(dynamic));
        if(r.fog)r.tags.remove(dynamic);
        if(campaign){
            planet.campaignRules.fog=r.fog;
            planet.saveRules();
        }
        changed();
        if(net.server())Call.setRules(r);
        return true;
    }
    static void changed(){
        if(!installed||!state.isGame()||state.isEditor()||world.isGenerating()||previous==state.rules.fog)return;
        previous=state.rules.fog;
        if(previous){
            memory.restore();
            // A paused game skips Logic.update, even on the first frame with fog enabled.
            if(state.isPaused()&&fogControl.getDiscovered(player.team())==null)fogControl.update();
        }else memory.capture();
        if(!headless)renderer.minimap.updateAll();
    }

    // Preserve the native format (including network joins). Only extend shouldWrite when
    // FogControl itself owns this entry. Do not replace another mod's handler.
    private abstract static class Registry extends SaveVersion {
        private Registry(){super(-1);}
        static void keepExploration(){
            final String key="static-fog-data";
            if(fogControl==null||customChunks.get(key)!=fogControl){
                Log.warn("Viola: native fog chunk unavailable. Leaving its handler unchanged.");
                return;
            }
            addCustomChunk(key,new CustomChunk(){
                public boolean shouldWrite(){
                    if(fogControl.shouldWrite())return true;
                    if(state.rules.fog||state.isEditor())return false;
                    for(Team t:Team.all)if(fogControl.getDiscovered(t)!=null)return true;
                    return false;
                }
                public void write(DataOutput out)throws IOException{fogControl.write(out);}
                public void read(DataInput in)throws IOException{fogControl.read(in);}
                public boolean writeNet(){return fogControl.writeNet();}
            });
        }
    }

    // BlockRenderer marks everything in view as seen while fog is off, and Building.writeBase
    // omits visibleFlags entirely. Keep the original flags only for surviving buildings.
    private static final class SeenBuildings implements CustomChunk {
        final IdentityHashMap<Building,Long> seen=new IdentityHashMap<>();
        void capture(){
            seen.clear();
            // Sleeping conveyors are absent from Groups.build but still rendered and saved.
            for(var tile:world.tiles){
                Building b=tile.build;
                if(b!=null&&b.tile==tile&&b.visibleFlags!=0)seen.put(b,b.visibleFlags);
            }
        }
        void restore(){
            var team=player.team();
            for(var tile:world.tiles){
                Building b=tile.build;
                if(b==null||b.tile!=tile)continue;
                b.visibleFlags=seen.getOrDefault(b,0L);
                boolean known=b.team==team||(b.visibleFlags&(1L<<team.id))!=0;
                if(known==b.wasVisible)continue;
                b.wasVisible=known;
                if(!headless){
                    renderer.blocks.updateShadow(b);
                    if(b.block.drawCached)b.recache();
                }
            }
            seen.clear();
        }
        public boolean shouldWrite(){return !state.rules.fog&&!state.isEditor()&&!seen.isEmpty();}
        public void write(DataOutput out)throws IOException{
            for(var entry:seen.entrySet()){
                Building b=entry.getKey();
                if(b.isValid()&&world.build(b.pos())==b){
                    out.writeInt(b.pos());
                    out.writeLong(entry.getValue());
                }
            }
        }
        public void read(DataInput in)throws IOException{throw new IOException("Missing fog history length");}
        public void read(DataInput in,int size)throws IOException{
            seen.clear();
            if(size<0||size%12!=0||size/12>(long)world.width()*world.height())
                throw new IOException("Invalid fog history length");
            for(int i=0;i<size/12;i++){
                int pos=in.readInt();
                long flags=in.readLong();
                Building b=world.build(pos);
                if(b!=null&&b.pos()==pos){
                    seen.put(b,flags);
                    if(state.rules.fog)b.visibleFlags=flags;
                }
            }
            // When the planet turned fog back on between visits, let the first update
            // refresh the renderer. A save reader must not touch GL or UI resources.
            if(state.rules.fog)previous=false;
        }
    }
}
