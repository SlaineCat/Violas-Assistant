package viola;

import arc.Events;
import arc.struct.StringMap;
import mindustry.game.*;
import mindustry.game.EventType.*;
import mindustry.io.SaveIO;
import mindustry.world.modules.ItemModule;
import java.util.*;
import static mindustry.Vars.*;

final class ChallengeGame {
    static arc.files.Fi nextSlot(){
        for(int i=0;;i++){
            var f=saveDirectory.child(i+"."+saveExtension);
            if(java.nio.file.Files.notExists(f.file().toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)&&
                java.nio.file.Files.notExists(SaveIO.backupFileFor(f).file().toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))return f;
            if(i>=100000)throw new IllegalStateException(Lang.t("找不到空闲存档槽","No free save slot"));
        }
    }
    static Saves.SaveSlot start(ChallengePlan plan,Saves saves){
        var r=state.rules;
        if(!state.isMenu()||net.active()||r.sector!=null||r.planet!=plan.sector.planet||!plan.valid())
            throw new IllegalStateException(Lang.t("请从主菜单重新选择区块和核心","Select the sector and core again from the main menu"));
        var file=nextSlot();
        if(file.exists()||SaveIO.backupFileFor(file).exists())throw new IllegalStateException(Lang.t("新槽位存在存档或备份","Save slot already has a file or backup"));
        var core=r.defaultTeam.core();
        if(core==null)throw new IllegalStateException(Lang.t("地图缺少核心","No core on this map"));
        int x=core.tileX(),y=core.tileY();
        var anchor=plan.blueprint.tiles.find(t->t.block==plan.core());
        for(var t:plan.blueprint.tiles){
            int tx=x+t.x-anchor.x,ty=y+t.y-anchor.y;
            for(int i=0;i<t.block.size;i++)for(int j=0;j<t.block.size;j++){
                var tile=world.tile(tx+t.block.sizeOffset+i,ty+t.block.sizeOffset+j);
                if(tile==null||tile.build!=null&&tile.build!=core&&tile.team()!=Team.derelict&&tile.team()!=r.defaultTeam)
                    throw new IllegalArgumentException(Lang.t("该蓝图超出可用着陆区，请换用更小的蓝图","Not enough room to land. Choose a smaller schematic."));
            }
        }
        state.map=new mindustry.maps.Map(StringMap.of("name",plan.title(),"width",""+world.width(),"height",""+world.height()));
        r.editor=false;r.pvp=false;r.allowEditRules=false;
        plan.apply(r);
        plan.difficulty.apply(r);
        ErekirHealth.apply(plan.sector);
        Schematics.placeLoadout(plan.blueprint,x,y,r.defaultTeam);
        var landed=world.build(x,y);
        if(landed==null||landed.block!=plan.core()||landed.team!=r.defaultTeam)throw new IllegalStateException(Lang.t("核心放置失败","Could not place core"));
        // Logic.play() resets all core inventories in a custom game. Preserve authored enemy supplies.
        Map<Team,ItemModule> other=new HashMap<>();
        for(var data:state.teams.getActive())if(data.team!=r.defaultTeam&&data.hasCore())other.put(data.team,data.core().items.copy());
        r.loadout.clear();
        Events.fire(new RulesLoadEvent(r));
        logic.play();
        plan.difficulty.afterPlay();
        other.forEach((team,items)->team.core().items.set(items));
        plan.supply(landed.items);
        if(!nextSlot().equals(file))throw new IllegalStateException(Lang.t("存档槽已变化","Save slot changed"));
        var slot=saves.new SaveSlot(file);
        slot.setName(plan.title());slot.save();saves.getSaveSlots().add(slot);
        Events.fire(Trigger.newGame);
        return slot;
    }

    // Campaign maps with a second objective must not end at the custom game's wave victory.
    static void update(){
        if(net.client()||!state.rules.waves||state.rules.attackMode)return;
        var r=state.rules;var sector=ChallengePlan.sector(r);
        if(sector!=null&&sector.preset!=null&&sector.preset.attackAfterWaves&&state.enemies==0&&r.winWave>0&&state.wave>=r.winWave&&!spawner.isSpawning()){
            r.attackMode=true;r.waves=false;
            ChallengeDifficulty.attackChanged(r);
            if(net.server())mindustry.gen.Call.setRules(r);
        }
    }
}
