package viola;

import arc.*;
import arc.math.Mathf;
import arc.scene.ui.layout.Table;
import mindustry.content.StatusEffects;
import mindustry.game.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.type.Planet;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.BaseDialog;
import static mindustry.Vars.*;

/** Setup shares this planet's campaign settings. A running challenge owns its rules. */
final class ChallengeDifficulty {
    private static final String level=ChallengePlan.key+"difficulty", rts=ChallengePlan.key+"rts";
    private final Planet planet;
    private boolean resetAI;

    ChallengeDifficulty(Planet planet){this.planet=planet;}
    String label(){return planet.campaignRules.difficulty.localized()+Lang.t(" · 与本星战役共用"," \u00b7 Campaign sync");}

    private void copyShared(CampaignRules source,CampaignRules target){
        target.difficulty=source.difficulty;
        target.fog=source.fog;target.hideSpawns=source.hideSpawns;
        target.randomWaveAI=source.randomWaveAI;target.pauseDisabled=source.pauseDisabled;
        if(planet.showRtsAIRule)target.rtsAI=source.rtsAI;
    }
    CampaignRules setupDraft(){
        var draft=new CampaignRules();
        copyShared(planet.campaignRules,draft);
        return draft;
    }
    void saveSetup(CampaignRules draft){
        if(!state.isMenu()||net.active())return;
        copyShared(draft,planet.campaignRules);
        planet.saveRules();
    }

    private static Difficulty difficulty(Rules r){
        String name=r.tags.get(level);
        for(var d:Difficulty.all)if(d.name().equals(name))return d;
        return Difficulty.normal; // pre-difficulty challenge saves
    }
    static CampaignRules from(Rules r){
        var c=new CampaignRules();c.difficulty=difficulty(r);
        c.fog=r.fog;c.hideSpawns=r.hideSpawns;c.randomWaveAI=r.randomWaveAI;c.pauseDisabled=r.pauseDisabled;
        c.rtsAI=r.tags.containsKey(rts)?r.tags.getBool(rts):r.teams.get(r.waveTeam).rtsAi;
        return c;
    }
    private static boolean active(Rules r){return ChallengePlan.sector(r)!=null&&r.tags.containsKey(level);}
    private static Rules observed;
    private static void observe(Rules r){
        if(r==observed)return;
        observed=r;
        if(active(r))scaleGroups(r,difficulty(r));
    }
    static void install(){
        Events.on(ResetEvent.class,e->observed=null);
        Events.on(WorldLoadEvent.class,e->observe(state.rules));
        // NetClient.setRules replaces the rules without firing a world load event.
        Events.run(Trigger.update,()->{if(net.client()&&state.isGame())observe(state.rules);});
        Events.on(WaveEvent.class,e->{if(!net.client()&&active(state.rules))state.wavetime*=difficulty(state.rules).waveTimeMultiplier;});
    }
    void apply(Rules r){
        if(!state.isMenu()||net.active()||ChallengePlan.sector(r)==null||r.planet!=planet)return;
        apply(r,setupDraft());
    }
    private void apply(Rules r,CampaignRules choice){
        r.tags.put(level,choice.difficulty.name());
        if(planet.showRtsAIRule)r.tags.put(rts,Boolean.toString(choice.rtsAI));
        boolean previous=r.teams.get(r.waveTeam).rtsAi;
        choice.apply(planet,r);
        // CampaignRules resets controllers only in a running game, not in the launch menu.
        resetAI=!state.isGame()&&previous!=r.teams.get(r.waveTeam).rtsAi;
        scaleGroups(r,choice.difficulty);
    }
    void afterPlay(){
        var r=state.rules;if(!active(r)||r.planet!=planet)return;
        state.wavetime*=difficulty(r).waveTimeMultiplier;
        if(resetAI)mindustry.gen.Groups.unit.each(u->{if(u.team==r.waveTeam&&!u.isPlayer())u.resetController();});
    }
    static void attackChanged(Rules r){
        if(active(r)&&r.planet.showRtsAIRule)from(r).apply(r.planet,r);
    }

    // WaveSpawner applies campaign multipliers *after* growth and caps, per group. Arc JSON
    // serializes an anonymous subclass as its superclass: saves keep vanilla base values only.
    private static void scaleGroups(Rules r,Difficulty d){
        float factor=d.enemySpawnMultiplier;
        r.spawns=r.spawns.map(base->{
            SpawnGroup g=new SpawnGroup(base.type){
                @Override public int getSpawned(int wave){
                    int n=super.getSpawned(wave);
                    return n==0?0:Math.max(1,effect==StatusEffects.boss?(int)(n*factor):Mathf.round(n*factor));
                }
            };
            g.begin=base.begin;g.end=base.end;g.spacing=base.spacing;g.max=base.max;
            g.unitAmount=base.unitAmount;g.unitScaling=base.unitScaling;g.spawn=base.spawn;
            g.shields=base.shields;g.shieldScaling=base.shieldScaling;g.effect=base.effect;
            g.items=base.items;g.payloads=base.payloads;g.team=base.team;
            return g;
        });
    }

    private static boolean canEdit(Rules r){
        return state.rules==r&&!net.client()&&state.isGame()&&!state.isEditor()&&ChallengePlan.sector(r)!=null;
    }
    void applyCurrent(Rules r,CampaignRules draft){
        if(!canEdit(r)||r.planet!=planet)return;
        apply(r,draft);
        FogSwitch.changed();
        if(net.server())Call.setRules(r);
    }
    static void editCurrent(){
        var r=state.rules;
        if(canEdit(r))new ChallengeDifficulty(r.planet).show(r);
    }
    void show(){show(null);}
    private void show(Rules current){
        var d=new BaseDialog(current==null?Lang.t("开局难度","Starting difficulty"):Lang.t("本局难度","Difficulty"));d.addCloseButton();
        var draft=current==null?setupDraft():from(current);
        String scope=current==null?Brief.text(
            Lang.t("此页设置与本星战役双向同步，应用后保存。","Shared with this planet's campaign. Apply to save changes for both."),
            Lang.t("此页设置与本星战役双向同步。应用后保存，同星新挑战沿用，已有挑战不变。",
                "These settings sync both ways with this planet's campaign. Apply to save them for new challenges here. Existing challenges keep their own settings.")):
            Brief.text(Lang.t("仅随本局存档保存。","Saved only in this game."),
                Lang.t("更改仅随本局存档保存，不影响战役或新挑战。","Changes stay in this save. Campaign and new challenge settings are unchanged."));
        d.cont.pane(t->{
            t.defaults().left().pad(5);
            int columns=Core.graphics.isPortrait()?2:5;
            t.add(scope).wrap().width(columns*126).color(arc.graphics.Color.lightGray).row();
            t.table(row->{
                for(var diff:Difficulty.all){
                    row.button(diff.localized(),Styles.flatTogglet,()->draft.difficulty=diff)
                        .checked(b->draft.difficulty==diff).size(126,50).tooltip(diff.info());
                    if((diff.ordinal()+1)%columns==0)row.row();
                }
            }).row();
            option(t,"fog",draft.fog,v->draft.fog=v);
            option(t,"hidespawns",draft.hideSpawns,v->draft.hideSpawns=v);
            option(t,"randomwaveai",draft.randomWaveAI,v->draft.randomWaveAI=v);
            option(t,"pauseDisabled",draft.pauseDisabled,v->draft.pauseDisabled=v);
            if(planet.showRtsAIRule)option(t,"rtsai.campaign",draft.rtsAI,v->draft.rtsAI=v);
        }).growY();
        d.buttons.button(Lang.t("应用","Apply"),Icon.ok,()->{
            if(current==null)saveSetup(draft);
            else applyCurrent(current,draft);
            d.hide();
        }).size(180,64);
        d.show();
    }
    private static void option(Table t,String key,boolean value,arc.func.Boolc change){
        String text="rules."+key;
        var cell=t.check("@"+text,change).checked(value);
        if(Core.bundle.has(text+".info"))cell.tooltip("@"+text+".info");
        cell.row();
    }
}
