package viola;

import arc.Core;
import arc.Events;
import mindustry.content.Planets;
import mindustry.content.SectorPresets;
import mindustry.game.EventType.RulesLoadEvent;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.type.Sector;
import static mindustry.Vars.*;
import static mindustry.content.Blocks.*;

/** Restore HP lost when a built-in map kept the absolute HP of an older block revision. */
final class ErekirHealth {
    static final String key="va-erekir-health";

    static void install(){
        // Control.playNewSector fires this before Logic.play and the initial sector save.
        // WorldLoad also runs for saves, network joins and previews.
        Events.on(RulesLoadEvent.class,e->{
            if(!e.fromSave&&e.rules==state.rules&&e.rules.sector!=null)apply(e.rules.sector);
        });
    }

    static void apply(Sector sector){
        if(sector.planet!=Planets.erekir||sector.preset==null||!sector.preset.isVanilla()||
            net.client()||!Core.settings.getBool(key,true))return;
        for(var tile:world.tiles){
            var b=tile.build;
            if(b==null||b.tile!=tile||b.team==Team.derelict||!b.damaged()||b.health<=0)continue;
            int old=oldMax(sector,b);
            if(b.health<=old&&old<b.maxHealth)b.heal(b.maxHealth-old);
        }
    }

    // The 160.8 maps contain multiple generations of recipes, even within Basin.
    // Require the audited new cap as well so a modded stat change doesn't count as an upgrade.
    private static int oldMax(Sector sector,Building b){
        var block=b.block;
        if((block==reinforcedLiquidRouter||block==reinforcedBridgeConduit)&&b.maxHealth==250)return 60;
        if(block==reinforcedLiquidContainer&&b.maxHealth==400)return 380;
        if(block==reinforcedLiquidTank&&b.maxHealth==900)return 860;
        if(block==payloadUnloader&&b.maxHealth==645)return 540;
        if(block==electricHeater&&b.maxHealth==460)return 365;
        if(block==cyanogenSynthesizer&&b.maxHealth==1150)return 970;
        // Basin's two older fabricators are adjacent to a 645 HP one at (254,174).
        // A damaged newer one may also have 575 HP, so identify the old pair by position.
        if(block==mechFabricator&&b.maxHealth==860)
            return sector.preset==SectorPresets.basin&&b.tileX()==254&&(b.tileY()==168||b.tileY()==171)?575:645;
        return 0;
    }
}
