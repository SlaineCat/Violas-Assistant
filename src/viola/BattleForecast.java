package viola;

import arc.Core;
import arc.scene.ui.layout.Scl;
import arc.struct.Seq;
import java.util.*;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Groups;
import mindustry.gen.Unit;
import mindustry.ui.dialogs.BaseDialog;
import mindustry.world.blocks.defense.*;
import mindustry.world.blocks.defense.turrets.ItemTurret;
import mindustry.world.blocks.distribution.*;
import mindustry.world.blocks.power.PowerGenerator;
import mindustry.world.blocks.storage.CoreBlock;
import mindustry.world.blocks.units.UnitFactory;
import static mindustry.Vars.*;
import static viola.BattleForecastModel.*;
import static viola.BattleTargets.enemy;
import static viola.Lang.t;

/** One on-demand observation. The dialog retains text, never a live target or command. */
final class BattleForecast {
    private BaseDialog dialog;
    void reset(){if(dialog!=null&&dialog.isShown())dialog.hide();dialog=null;}
    void show(Seq<Unit> selected,Building core,BattleFire fire){
        reset();
        if(player==null||!Battle.forecastTarget(core,player.team()))return;
        var lines=new Snapshot(core,player.team()).report(selected,fire);
        var d=dialog=new BaseDialog(t("预估攻核兵力","Estimate assault strength"));
        Runnable layout=()->{
            float width=Math.max(100,Math.min(580,Core.graphics.getWidth()/Scl.scl()-84));
            d.cont.clearChildren();
            d.cont.pane(rows->{
                for(String line:lines)rows.add(line).width(width).wrap().left().padBottom(9).row();
            }).width(width+22).growY().scrollX(false);
        };
        layout.run();d.resized(layout);d.addCloseButton();d.show();
    }
    private static String label(Building b){return b.block.localizedName+" ("+b.tileX()+", "+b.tileY()+")";}
    private static float positive(float x){return Float.isFinite(x)?Math.max(0,x):0;}
    private static final class Group {
        final Unit sample;
        int count;
        float hp,x,y,speed,dps,range;
        Group(Unit u){sample=u;}
        void add(Unit u,float damage){
            count++;hp+=u.health+positive(u.shield);x+=u.x;y+=u.y;
            speed+=positive(u.speed())*60;dps+=damage;range+=positive(BattleFire.buildingRange(u));
        }
        Squad squad(Building core){
            // A long primary mount does not extend the reach of the secondary weapons.
            float[] fraction=new float[Mode.values().length];
            float full=BattleFire.buildingDps(sample,core);
            for(var mode:Mode.values()){
                float distance=range/count*mode.spacing;
                fraction[mode.ordinal()]=Math.min(1,positive(BattleFireDamage.weapons(sample,null,core,distance*distance,0)/full));
            }
            return new Squad(count,hp/count,x/count-core.x,y/count-core.y,speed/count,range/count,dps/count,sample.hitSize/2,fraction);
        }
    }
    static final class Snapshot {
        final Building core;
        final Team own;
        final List<Group> groups=new ArrayList<>();
        final List<Gun> guns=new ArrayList<>();
        final List<Arrival> arrivals=new ArrayList<>();
        Building generator,turret,belt;
        float shield,mend,regen;
        boolean more,capped;
        int ignored,factories;
        Snapshot(Building core,Team own){this.core=core;this.own=own;}
        void select(Seq<Unit> selected){
            for(int k=0;k<selected.size;k++){
                if(k>=4096){capped=true;break;}
                Unit u=selected.get(k);
                if(!BattleTargets.live(u)||u.team!=own)continue;
                float damage=positive(BattleFire.buildingDps(u,core));
                if(damage<=0){ignored++;continue;}
                Group group=null;
                for(var g:groups)if(g.sample.type==u.type&&g.sample.isFlying()==u.isFlying()){group=g;break;}
                if(group==null){
                    if(groups.size()>=12){capped=true;continue;}
                    groups.add(group=new Group(u));
                }
                group.add(u,damage);
            }
        }
        // Limit suggestions to targets already in firing distance, not inferred electrical networks.
        boolean reachable(Building b){
            for(var g:groups)if(g.sample.within(b,g.range/g.count)&&BattleFireDamage.weapons(g.sample,null,b,g.sample.dst2(b),0)>0)return true;
            return false;
        }
        void supports(){
            int size=Groups.build.size();
            if(size>120000)capped=true;
            for(int i=0;i<Math.min(size,120000);i++){
                Building b=Groups.build.index(i);
                if(b==core||!enemy(b,own))continue;
                if(b.block instanceof CoreBlock){more=true;continue;}
                if(b.team!=core.team)continue;
                if(!b.within(core,80*tilesize))continue;
                if(generator==null&&b.block instanceof PowerGenerator&&reachable(b))generator=b;
                if(b instanceof ForceProjector.ForceBuild f&&b.block instanceof ForceProjector p&&!f.broken&&b.within(core,f.realRadius()))
                    shield+=positive(p.shieldHealth+p.phaseShieldBoost*f.phaseHeat-f.buildup);
                if(!b.enabled||b.efficiency<=0)continue;
                float rate=b.efficiency*b.timeScale()*60;
                if(b instanceof MendProjector.MendBuild m&&b.block instanceof MendProjector p&&!b.isHealSuppressed()&&b.within(core,p.range+m.phaseHeat*p.phaseRangeBoost))
                    mend+=positive((p.healPercent+p.phaseBoost*m.phaseHeat)*rate/100/p.reload);
                if(b.block instanceof RegenProjector p&&!b.isHealSuppressed()&&Math.max(Math.abs(b.x-core.x),Math.abs(b.y-core.y))<=p.range*tilesize/2f)
                    regen=Math.max(regen,positive(p.healPercent*rate/100));
                if(b instanceof UnitFactory.UnitFactoryBuild f&&b.block instanceof UnitFactory p&&f.currentPlan>=0&&f.currentPlan<p.plans.size){
                    var plan=p.plans.get(f.currentPlan);
                    float after=(plan.time-f.progress)/(rate*state.rules.unitBuildSpeed(b.team));
                    if(after>=0&&after<=limit&&plan.unit!=null){
                        if(factories>=8){capped=true;continue;}
                        float[] hits=new float[groups.size()];
                        for(int j=0;j<hits.length;j++)if(groups.get(j).sample.checkTarget(plan.unit.targetAir,plan.unit.targetGround))
                            hits[j]=positive(plan.unit.estimateDps());
                        if(addArrival(after,hits))factories++;
                    }
                }
            }
        }
        boolean addArrival(float after,float[] hits){
            for(float hit:hits)if(hit>0){arrivals.add(new Arrival(after,hits));return true;}
            return false;
        }
        // Restrict the snapshot to a corridor from each group's starting position to the core.
        boolean onRoute(float x,float y,float radius){
            x-=core.x;y-=core.y;
            for(var g:groups){
                float dx=g.x/g.count-core.x,dy=g.y/g.count-core.y;
                float t=Math.max(0,Math.min(1,(x*dx+y*dy)/Math.max(1,dx*dx+dy*dy)));
                float ex=x-t*dx,ey=y-t*dy;
                if(ex*ex+ey*ey<=radius*radius)return true;
            }
            return false;
        }
        void threats(BattleFire fire){
            int seen=0;
            float margin=16;
            for(var g:groups)margin=Math.max(margin,16+g.sample.hitSize/2);
            for(var gun:fire.guns()){
                if(++seen>8192||guns.size()>=24){capped=true;break;}
                Building b=gun.building();
                if(!enemy(b,own)||!onRoute(b.x,b.y,gun.range()+margin))continue;
                float[] hits=new float[groups.size()],out=new float[hits.length];boolean active=false;
                for(int i=0;i<hits.length;i++){
                    Unit u=groups.get(i).sample;
                    hits[i]=positive(fire.dps(gun,u));
                    active|=hits[i]>0;out[i]=positive(BattleFire.buildingDps(u,b));
                }
                if(!active)continue;
                guns.add(new Gun(b.x-core.x,b.y-core.y,gun.range(),gun.minRange(),b.health,hits,out));
                if(turret==null&&reachable(b))turret=b;
                if(belt==null&&b.block instanceof ItemTurret){
                    for(var near:b.proximity)if(near.team==b.team&&enemy(near,own)&&(near.block instanceof Conveyor||near.block instanceof Duct)
                        &&near.front()==b&&reachable(near)){belt=near;break;}
                }
            }
            var front=groups.get(0);
            guns.sort(Comparator.comparingDouble(g->front.sample.dst2(core.x+g.x(),core.y+g.y())));
            float approach=0;
            for(var g:groups)approach=Math.max(approach,g.speed/g.count);
            for(int i=0;i<Groups.unit.size();i++){
                if(i>=16384||arrivals.size()-factories>=32){capped=true;break;}
                var u=Groups.unit.index(i);
                if(!enemy(u,own)||!onRoute(u.x,u.y,u.range()+240))continue;
                float[] hits=new float[groups.size()];float after=Float.MAX_VALUE;
                for(int j=0;j<hits.length;j++){
                    Unit target=groups.get(j).sample;
                    hits[j]=positive(BattleFire.unitDps(u,target));
                    if(hits[j]>0)after=Math.min(after,Math.max(0,u.dst(target)-u.range())/Math.max(1,approach+u.speed()*60));
                }
                if(after<=limit)addArrival(after,hits);
            }
        }
        Field field(){
            return new Field(groups.stream().map(g->g.squad(core)).toArray(Squad[]::new),guns.toArray(Gun[]::new),
                arrivals.toArray(Arrival[]::new),core.health,shield,(mend+regen)*core.maxHealth,core.maxHealth);
        }
        List<String> report(Seq<Unit> selected,BattleFire fire){
            select(selected);
            if(groups.isEmpty())return List.of(t("没有可用的对地火力。","No usable ground attack."));
            supports();threats(fire);
            var field=field();
            boolean preserve=more||capped;
            float reserve=preserve?.85f:.70f;
            List<String> lines=new ArrayList<>();
            lines.add("[accent]"+label(core)+"[] · "+field.count()+t(" 个对地单位"," ground attackers")+(ignored==0?"":t("，未计非对地单位 ","; excluded non-attackers: ")+ignored));
            if(capped)lines.add("[scarlet]"+t("规模过大，只抽算部分兵力和威胁。","Large battle: partial force and threat sample only." )+"[]");
            lines.add(more?t("还有敌核，留力续战。","More enemy cores: save strength for the next one."):
                preserve?t("敌核数量未明，留力续战。","Core count uncertain: keep a reserve."):t("仅余一座敌核，优先攻克。","Last enemy core: prioritize taking it."));
            int min=field.need(Mode.rush,0),best=0;Mode choice=null;
            for(Mode mode:Mode.values()){
                int need=field.need(mode,reserve);
                if(need>0&&(best==0||need<best)){choice=mode;best=need;}
            }
            String unknown=t("试算到 ","No match up to ")+field.ceiling()+t(" 仍不足"," units");
            String rush=t("同配比强攻最低约：","Frontal minimum at this mix: ")+(min==0?unknown:min+shortfall(min,field.count()));
            String safe=t("低损建议（保留","Low-loss plan (keep ")+Math.round(reserve*100)+t("% 当前血盾）：","% of current HP + shields): ")+
                (best==0?unknown:best+shortfall(best,field.count())+" · "+name(choice));
            lines.add(preserve?safe+"\n"+rush:rush+"\n"+safe);
            lines.add("[accent]"+t("现有兵力 · 预计血盾损失与耗时","Current force · estimated HP + shield loss and time")+"[]");
            for(Mode mode:Mode.values()){
                var r=field.fight(mode,field.count());
                String loss=r.loss()>0&&r.loss()<.01f?"<1%":Math.round(100*r.loss())+"%";
                lines.add(name(mode)+" · "+(r.taken()?t("可破核","Core falls"):t("未破核","Core holds"))+" · "+loss+" · "+r.seconds()+t(" 秒"," s"));
            }
            lines.add(t("炮塔 ","Guns ")+guns.size()+t(" · 游敌 "," · Roamers ")+(arrivals.size()-factories)+t(" · 在产援军 "," · Reinforcements ")+factories+
                t(" · 核心修复/秒 "," · Repair/s ")+Math.round(field.repair())+t(" · 力墙 "," · Shield ")+Math.round(shield));
            if(generator!=null)lines.add(t("可试断电：","Try cutting power: ")+label(generator));
            if(turret!=null)lines.add(t("射程内可先拆：","In range: focus ")+label(turret));
            if(belt!=null)lines.add(t("可试断弹：","Try cutting ammo: ")+label(belt));
            lines.add(Brief.text(t("只估此核，按直线交火推演 180 秒。地形和走位会改变战损。","This core only. Straight paths, 180 s. Terrain and movement can change losses."),
                t("只估当前目标。按现有编队等比例增减，最多推演 180 秒。拆防与游击先打沿线炮塔；游击让出部分射速，仍可能挨打。游敌持续追击，附近工厂只算在产一批。未模拟寻路、遮挡、补给网络或未知增援。",
                  "This target only. Scales this mix for up to 180 s. Clear and kite attack guns first. Kiting sacrifices fire rate and still risks hits. Roamers keep attacking; nearby factories contribute one batch. No pathfinding, cover, supply networks or further reinforcements.")));
            return lines;
        }
        private static String shortfall(int need,int have){
            return need>have?t("（还差 "," (need ")+(need-have)+t("）"," more)"):"";
        }
        static String name(Mode mode){return switch(mode){
            case rush->t("正面强攻","Frontal assault");case clear->t("稳步拆防","Clear defenses");case edge->t("射程边缘游击","Kite at max range");
        };}
    }
}
