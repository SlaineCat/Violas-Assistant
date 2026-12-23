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

/** Keep the campaign as a live default only until this challenge makes its own choice. */
final class ChallengeDifficulty {
    private static final String level=ChallengePlan.key+"difficulty", rts=ChallengePlan.key+"rts";
    private final Planet planet;
    private CampaignRules local;
    private boolean resetAI;

    ChallengeDifficulty(Planet planet){this.planet=planet;}
    private CampaignRules selected(){return local==null?planet.campaignRules:local;}
    String label(){return selected().difficulty.localized()+(local==null?Brief.text(Lang.t(" · 随战役"," \u00b7 Campaign"),Lang.t(" · 跟随战役设置"," \u00b7 Campaign settings")):Lang.t(" · 本局"," \u00b7 Local"));}

    private static CampaignRules copy(CampaignRules source){
        var c=new CampaignRules();c.difficulty=source.difficulty;
        c.fog=source.fog;c.hideSpawns=source.hideSpawns;c.randomWaveAI=source.randomWaveAI;
        c.pauseDisabled=source.pauseDisabled;c.rtsAI=source.rtsAI;
        return c;
    }
    void choose(CampaignRules choice){local=copy(choice);}
    void follow(){local=null;}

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
        if(ChallengePlan.sector(r)==null||r.planet!=planet)return;
        var choice=copy(selected());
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

    static void editCurrent(){
        var r=state.rules;
        if(net.client()||!state.isGame()||state.isEditor()||ChallengePlan.sector(r)==null)return;
        var editor=new ChallengeDifficulty(r.planet);editor.choose(from(r));editor.show(r);
    }
    void show(){show(null);}
    private void show(Rules current){
        var d=new BaseDialog(Lang.t("本局难度","Difficulty"));d.addCloseButton();
        var draft=copy(selected());
        d.cont.pane(t->{
            t.defaults().left().pad(5);
            t.table(row->{
                int columns=Core.graphics.isPortrait()?2:5;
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
        if(current==null)d.buttons.button(Brief.text(Lang.t("随战役","Use campaign"),Lang.t("跟随战役设置","Use campaign")),()->{follow();d.hide();}).size(170,64);
        d.buttons.button(Lang.t("应用","Apply"),Icon.ok,()->{
            choose(draft);
            if(current!=null&&state.rules==current&&!net.client()&&state.isGame()&&!state.isEditor()&&ChallengePlan.sector(current)!=null){
                apply(current);if(net.server())Call.setRules(current);
            }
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
