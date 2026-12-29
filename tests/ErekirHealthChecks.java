package viola;

import arc.Core;
import arc.Events;
import java.io.ByteArrayInputStream;
import java.nio.file.*;
import java.util.*;
import mindustry.content.*;
import mindustry.game.*;
import mindustry.game.EventType.RulesLoadEvent;
import mindustry.gen.Building;
import mindustry.io.SaveIO;
import mindustry.type.Sector;
import mindustry.world.WorldParams;
import mindustry.world.blocks.storage.CoreBlock;
import static mindustry.Vars.*;
import static viola.ChallengeChecks.check;

/** Real preset maps, isolated settings and disposable slots. */
public final class ErekirHealthChecks {
    static void load(Sector s){
        logic.reset();
        s.planet.applyDefaultRules(s.planet.campaignRules);
        universe.updateLoadout((CoreBlock)s.planet.defaultCore);
        var params=new WorldParams();params.saveInfo=false;
        world.loadSector(s,params);
        check(state.rules.sector==s,"native campaign reference");
    }
    static List<Building> damaged(){
        var result=new ArrayList<Building>();
        for(var tile:world.tiles)if(tile.build!=null&&tile.build.tile==tile&&tile.build.damaged())result.add(tile.build);
        return result;
    }
    static void start(){Events.fire(new RulesLoadEvent(state.rules));}
    static void campaign(){
        int maps=0,friendly=0,enemy=0,unchanged=0;
        for(var s:Planets.erekir.sectors)if(s.preset!=null){
            load(s);maps++;
            var before=damaged();
            start();
            for(var b:before){
                if(b.block==Blocks.shipFabricator&&s.preset==SectorPresets.basin){
                    check(b.health==360,"unconfirmed Basin ship HP unchanged");unchanged++;continue;
                }
                check(b.health==b.maxHealth,"missing HP "+s+" "+b.block+" "+b.health);
                if(b.team==Team.sharded)friendly++;
                else if(b.team==Team.malis)enemy++;
                else throw new AssertionError("unexpected owner "+b.team);
            }
        }
        check(maps==17&&friendly==33&&enemy==2382&&unchanged==1,"preset coverage "+maps+"/"+friendly+"/"+enemy+"/"+unchanged);
        System.out.println("PASS Erekir HP: "+maps+" maps, "+friendly+" player, "+enemy+" enemy, "+unchanged+" unconfirmed");
    }
    static void boundaries(){
        load(SectorPresets.basin.sector);
        var early=world.build(254,168);var late=world.build(254,174);
        check(early.health==575&&late.health==645,"two original mech recipes");
        early.health=574;late.health=575;start();
        check(early.health==859&&late.health==790,"keep damage across both generations");
        load(SectorPresets.karst.sector);
        var list=damaged();
        var b=list.get(0);b.health=45;
        check(b.maxHealth==250,"old fluid block");
        var ruin=list.get(1);ruin.team=Team.derelict;
        var newer=list.get(2);newer.health=100;
        var custom=list.get(3);custom.maxHealth=350;
        var sector=state.rules.sector;
        state.rules.sector=null;start();
        state.rules.sector=SectorPresets.groundZero.sector;start();
        state.rules.sector=sector;
        Events.fire(new RulesLoadEvent(state.rules,true));
        var offline=net;
        net=new mindustry.net.Net(null){@Override public boolean client(){return true;}};
        start();net=offline;
        Core.settings.put(ErekirHealth.key,false);start();
        check(b.health==45,"custom, Serpulo, reload, client and opt-out");
        Core.settings.put(ErekirHealth.key,true);start();
        check(b.health==235&&ruin.health==60&&newer.health==100&&custom.health==60,"keep damage, ruins and unknown stats");
        b.health=32;
        Events.fire(new RulesLoadEvent(state.rules,true));
        check(b.health==32,"do not heal on return");
    }
    static void challenge()throws Exception{
        var saves=new Saves();var sector=SectorPresets.split.sector;
        try(var maps=new ChallengeMaps()){
            var bytes=maps.fresh(sector).get();
            for(boolean on:new boolean[]{true,false}){
                logic.reset();
                Core.settings.put(ErekirHealth.key,on);
                SaveIO.load(new ByteArrayInputStream(bytes),world.context);
                var b=damaged().stream().filter(t->t.block==Blocks.payloadUnloader).findFirst().orElseThrow();
                int pos=b.pos();
                check(b.health==540,"raw map unchanged");
                var slot=ChallengeGame.start(new ChallengePlan(sector),saves);
                slot.load();
                check(world.build(pos).health==(on?645:540),"initial slot reflects option");
                world.build(pos).health=310;slot.save();slot.load();
                check(world.build(pos).health==310,"challenge reload preserves damage");
            }
        }
    }
    public static void main(String[] args)throws Exception{
        ChallengeChecks.init(Files.createTempDirectory(Path.of("build"),"erekir-hp-"));
        ErekirHealth.install();
        campaign();boundaries();challenge();
        System.out.println("PASS Erekir fresh starts, reloads and opt-out");
    }
}
