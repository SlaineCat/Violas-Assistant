package viola;

import arc.*;
import mindustry.content.*;
import mindustry.game.EventType.*;
import mindustry.type.*;
import static mindustry.Vars.*;

/** Routes belong to sectors, not individual buildings. No sector save is opened here. */
final class LaunchPlan {
    private LaunchPlan(){}
    static void install(){
        LaunchUI.install();LaunchProcessor.install();
        Events.run(Trigger.beforeGameUpdate,LaunchWatch::before);
        Events.run(Trigger.afterGameUpdate,LaunchWatch::after);
        Events.on(LaunchItemEvent.class,e->LaunchWatch.arrived(e.stack));
        Events.on(TilePreChangeEvent.class,e->LaunchWatch.changed(e.tile.build));
        Events.on(BuildRotateEvent.class,e->LaunchWatch.changed(e.build));
        Events.on(ConfigEvent.class,e->LaunchWatch.changed(e.tile));
        Events.on(SaveWriteEvent.class,e->{LaunchNetwork.persist();LaunchWatch.capture();});
        Events.run(Trigger.update,LaunchLedger::flush);
        Events.on(DisposeEvent.class,e->{LaunchNetwork.persist();LaunchLedger.flush();});
        Events.on(WorldLoadBeginEvent.class,e->LaunchWatch.reset());
        Events.on(ResetEvent.class,e->LaunchWatch.reset());
        Events.on(WorldLoadEvent.class,e->LaunchWatch.reset());
        Events.on(TurnEvent.class,e->{if(current()!=null)LaunchNetwork.turn();});
        Events.on(SectorLoseEvent.class,e->{
            if(local()&&e.sector.planet==Planets.serpulo){
                for(String suffix:new String[]{"lock","gate","sample"})Core.settings.remove(key(e.sector,suffix));
                LaunchLedger.forget(e.sector);
                LaunchNetwork.invalidate();
            }
        });
        ui.planet.shown(()->{if(local())LaunchLedger.sync();});
    }
    static boolean local(){
        return net!=null&&!net.active()&&state!=null&&(!state.isGame()||state.isCampaign()&&!state.isEditor()&&!state.gameOver&&state.getPlanet()==Planets.serpulo);
    }
    static boolean allowed(Sector s){
        return s!=null&&s.planet==Planets.serpulo&&local()&&(s.hasBase()||s.isBeingPlayed());
    }
    static Sector current(){return local()&&state.isGame()?state.getSector():null;}
    static String key(Sector s,String field){return "va-launch-"+s.id+"-"+s.info.attempts+"-"+field;}
    static boolean eligible(Sector s){
        if(!allowed(s))return false;
        if(s.isBeingPlayed())return LaunchWatch.hasPads();
        var sample=LaunchLedger.sample(s);
        return sample==null?s.info.anyExports():sample.pads;
    }
    static boolean managed(Sector s){
        if(!allowed(s))return false;
        if(s.isBeingPlayed())return LaunchWatch.managed();
        var sample=LaunchLedger.sample(s);
        return sample!=null&&sample.managed;
    }
    static boolean locked(Sector s){
        int id=Core.settings.getInt(key(s,"lock"),-1);
        if(id<0)return false;
        var to=s.info.destination;
        if(to!=null&&to.planet==s.planet&&to.id==id&&to.hasBase())return true;
        if(local())Core.settings.remove(key(s,"lock"));
        return false;
    }
    static void lock(Sector s,boolean on){
        if(!allowed(s))return;
        Sector to=s.info.destination;
        if(!on)Core.settings.remove(key(s,"lock"));
        else if(to!=s&&allowed(to)&&eligible(s))Core.settings.put(key(s,"lock"),to.id);
    }
    static int redirect(Sector target){
        if(!allowed(target))return 0;
        int count=0;
        for(Sector s:target.planet.sectors){
            if(s==target||!eligible(s)||locked(s)||s.info.destination==target)continue;
            LaunchLedger.trackReceiver(s.info.destination);
            s.info.destination=target;s.saveInfo();count++;
        }
        if(count>0){LaunchLedger.trackReceiver(target);LaunchLedger.sync();}
        return count;
    }
    static String gate(Sector s){return Core.settings.getString(key(s,"gate"),"");}
    static boolean gate(Sector s,String text){
        if(!allowed(s)||text==null)return false;
        text=text.strip().replace('％','%');
        if(!text.isEmpty()&&threshold(text,100)<0)return false;
        if(text.isEmpty()&&!s.isBeingPlayed()&&!gate(s).isEmpty())LaunchLedger.releaseProjection(s);
        Core.settings.put(key(s,"gate"),text);
        LaunchLedger.sync();return true;
    }
    // Reach the reserve, rounding a fractional item up. 100% opens at full storage.
    static int threshold(String text,int capacity){
        if(text.isEmpty())return -1;
        boolean percent=text.endsWith("%");
        String n=percent?text.substring(0,text.length()-1):text;
        if(n.isEmpty()||n.length()>10||!n.chars().allMatch(c->c>='0'&&c<='9'))return -1;
        long value=Long.parseLong(n);
        if(percent)return value>100?-1:(int)((value*Math.max(0,capacity)+99)/100);
        return value>Integer.MAX_VALUE?-1:(int)value;
    }
}
