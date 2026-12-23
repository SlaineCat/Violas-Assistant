package viola;

import arc.Core;
import arc.files.Fi;
import arc.mock.*;
import arc.util.io.*;
import java.io.*;
import java.nio.file.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.*;
import mindustry.io.*;
import static mindustry.Vars.*;

/** Real waves and ordinary .msav round trips in a disposable world. */
public final class ChallengeDifficultyChecks {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args)throws Exception{
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();
        Core.graphics=new MockGraphics();Core.files=new MockFiles();tree=new FileTree();
        dataDirectory=new Fi(Files.createTempDirectory(Files.createDirectories(Path.of("build","rules061")),"mock-").toFile());
        saveDirectory=dataDirectory.child("saves");saveDirectory.mkdirs();
        customMapDirectory=dataDirectory.child("maps");mapPreviewDirectory=dataDirectory.child("previews");
        net=new mindustry.net.Net(null);mods=new mindustry.mod.Mods();maps=new mindustry.maps.Maps();
        Core.assets=new arc.assets.AssetManager(Core.files::internal,false);
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();
        waves=new Waves();logic=new Logic();indexer=new mindustry.ai.BlockIndexer();
        spawner=new mindustry.ai.WaveSpawner();asyncCore=new mindustry.async.AsyncCore();
        player=mindustry.gen.Player.create();player.team(Team.sharded);universe=new Universe();
        fogControl=new FogControl();ChallengeDifficulty.install();
        try(var generator=new ChallengeMaps()){
            for(var sector:new mindustry.type.Sector[]{SectorPresets.groundZero.sector,SectorPresets.onset.sector}){
                var planet=sector.planet;var setup=new ChallengeDifficulty(planet);
                var campaign=planet.campaignRules=new CampaignRules();
                campaign.difficulty=Difficulty.hard;campaign.pauseDisabled=campaign.fog=campaign.hideSpawns=campaign.randomWaveAI=true;
                campaign.rtsAI=campaign.clearSectorOnLose=campaign.sectorInvasion=true;
                String before=JsonIO.write(campaign);
                SaveIO.load(new ByteArrayInputStream(generator.fresh(sector).get()),world.context);
                Rules r=state.rules;r.tags.put(ChallengePlan.key+"id",""+sector.id);
                var regular=new SpawnGroup(UnitTypes.dagger);regular.unitAmount=1;regular.max=1;
                var boss=regular.copy();boss.effect=StatusEffects.boss;
                r.spawns=arc.struct.Seq.with(regular,boss);r.attackMode=false;
                r.waveSpacing=1000;r.initialWaveSpacing=planet==Planets.serpulo?500:0;
                if(planet==Planets.erekir){setup.choose(new CampaignRules());setup.follow();}
                setup.apply(r);logic.play();setup.afterPlay();fogControl.update();
                check(state.wavetime==(planet==Planets.serpulo?400:1600),"first wave");
                check(r.fog&&r.staticFog&&r.hideSpawns&&r.pauseDisabled&&r.randomWaveAI,"four options");
                var enemy=r.teams.get(r.waveTeam);
                check(enemy.blockHealthMultiplier==1.25f&&enemy.unitHealthMultiplier==1.25f&&enemy.unitCostMultiplier==1f/1.5f&&enemy.unitBuildSpeedMultiplier==1.5f&&r.objectiveTimerMultiplier==0.8f,"live campaign at launch");
                check(r.spawns.first().getSpawned(0)==2&&r.spawns.peek().getSpawned(0)==1&&r.spawns.peek().getSpawned(-1)==0,"round after max; boss floor; absent wave");
                check(!JsonIO.write(r).contains("ChallengeDifficulty"),"no mod class in rules");
                var raw=r.copy();
                check(raw.spawns.first().getClass()==SpawnGroup.class&&raw.spawns.first().getSpawned(0)==1,"copy has unscaled vanilla groups");
                var bytes=new ByteArrayOutputStream();TypeIO.writeRules(new Writes(new DataOutputStream(bytes)),r);
                var synced=TypeIO.readRules(new Reads(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))));
                check(synced.spawns.first().getClass()==SpawnGroup.class&&ChallengeDifficulty.from(synced).difficulty==Difficulty.hard,"network packet");
                var originalNet=net;
                try{
                    net=new mindustry.net.Net(null){@Override public boolean client(){return true;}};
                    NetClient.setRules(synced);
                    arc.Events.fire(mindustry.game.EventType.Trigger.update);
                    var groups=synced.spawns;
                    check(groups.first().getSpawned(0)==2,"client preview after receiving rules");
                    arc.Events.fire(mindustry.game.EventType.Trigger.update);
                    check(synced.spawns==groups,"do not rebuild unchanged client rules");
                }finally{net=originalNet;state.rules=r;}
                logic.runWave();check(state.wavetime==800,"later wave");
                r.attackMode=true;ChallengeDifficulty.attackChanged(r);
                if(planet.showRtsAIRule)check(enemy.rtsAi,"stored RTS preference");
                var local=ChallengeDifficulty.from(r);local.difficulty=Difficulty.eradication;local.fog=false;
                setup.choose(local);campaign.difficulty=Difficulty.easy;setup.apply(r);
                check(!r.fog&&!r.staticFog&&state.wavetime==800&&r.spawns.peek().getSpawned(1)==2,"local choice, no timer reset");
                campaign.difficulty=Difficulty.hard;check(before.equals(JsonIO.write(campaign)),"campaign untouched");
                var file=saveDirectory.child(planet.name+".msav");SaveIO.save(file);SaveIO.load(file);
                r=state.rules;check(!state.isCampaign()&&ChallengeDifficulty.from(r).difficulty==Difficulty.eradication&&!r.fog&&r.pauseDisabled&&state.wavetime==800,"ordinary save");
                check(r.spawns.first().getSpawned(1)==2&&r.spawns.peek().getSpawned(1)==2,"load exactly once");
                logic.runWave();check(state.wavetime==600,"loaded wave");
                local.difficulty=Difficulty.casual;local.fog=true;setup.choose(local);setup.apply(r);
                fogControl.update();check(r.fog&&r.staticFog,"fog re-enabled");
                check(r.spawns.first().getSpawned(2)==1&&r.spawns.peek().getSpawned(2)==1,"minimum one");
                for(var diff:Difficulty.all){
                    local.difficulty=diff;setup.choose(local);setup.apply(r);
                    check(ChallengeDifficulty.from(r).difficulty==diff,"round-trip "+diff);
                    check(r.teams.get(r.waveTeam).unitHealthMultiplier==diff.enemyHealthMultiplier,"health "+diff);
                    check(r.waveSpacing==1000&&r.objectiveTimerMultiplier==diff.waveTimeMultiplier,"no cumulative scaling "+diff);
                }
                var other=new Rules();other.planet=planet;other.sector=sector;setup.apply(other);
                check(other.tags.isEmpty()&&!other.pauseDisabled,"campaign rejected");
                check(before.equals(JsonIO.write(campaign))&&!Core.settings.has(planet.name+"-campaign-rules"),"no campaign writes");
                logic.reset();System.out.println("PASS difficulty "+planet.name);
            }
        }
    }
}
