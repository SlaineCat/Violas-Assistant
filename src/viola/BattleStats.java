package viola;

import arc.Events;
import arc.struct.Seq;
import arc.util.Log;
import mindustry.Vars;
import mindustry.ai.types.CommandAI;
import mindustry.entities.Damage;
import mindustry.game.EventType.*;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;
import java.util.*;

/** Local command history. Only selected allies enter the roster; never enumerate the world. */
final class BattleStats {
    record View(int count, float hp, float max, int deaths, float taken, float dealt,
                float incomingDps, float outgoingDps, float[] low, boolean wiped, boolean estimated){}

    private static final double window=180, timeout=3600, resultTime=300;
    private static final float radius=80*Vars.tilesize;
    private static final float[] none=new float[0];
    private final IdentityHashMap<Unit,Member> roster=new IdentityHashMap<>();
    private final ArrayList<Front> fronts=new ArrayList<>();
    private final IdentityHashMap<Healthc,Impact> hits=new IdentityHashMap<>();
    private boolean installed,eventFailure;
    private Team own;
    private double now;
    private View visible;
    private float[] lows=none;

    private static final class Front {
        double last, wipedAt=Double.NaN;
        int live, deaths;
        float x,y,taken,dealt;
        CoreBuild objective;
        boolean focused, selected, estimated;
        Front(double tick){last=tick;}
        void add(Unit u,CoreBuild core){
            if(core!=null&&objective==null)objective=core;
            live++;
            x+=(u.x-x)/live;
            y+=(u.y-y)/live;
        }
    }

    private record Sample(double tick,float taken,float dealt){}
    private static final class Member {
        final int id;
        final Front front;
        final ArrayDeque<Sample> recent=new ArrayDeque<>();
        float hp,taken,dealt;
        double incoming,outgoing;
        boolean destroyed,selected,estimated;
        Member(Unit u,Front front){
            id=u.id;
            this.front=front;
            hp=u.health;
        }
        void sample(Unit u){
            float current=Math.max(0,u.health);
            if(current<hp){
                taken+=hp-current;
                estimated=true;
            }
            hp=current;
        }
        void flush(double tick,boolean died){
            if(taken>0||dealt>0||died){
                front.last=tick;
                front.taken+=taken;
                front.dealt+=dealt;
                front.estimated|=estimated;
                if(died)front.deaths++;
                recent.addLast(new Sample(tick,taken,dealt));
                incoming+=taken;
                outgoing+=dealt;
                taken=dealt=0;
                estimated=false;
            }
            while(!recent.isEmpty()&&tick-recent.peekFirst().tick>=window){
                var old=recent.removeFirst();
                incoming-=old.taken;
                outgoing-=old.dealt;
            }
        }
    }

    void install(){
        if(installed)return;
        installed=true;
        Events.on(ResetEvent.class,e->reset());
        Events.on(WorldLoadEvent.class,e->reset());
        Events.on(UnitDestroyEvent.class,e->{
            Member m=member(e.unit);
            if(m!=null)m.destroyed=true;
        });
        Events.on(UnitDamageEvent.class,e->record(e.unit,e.bullet));
        Events.on(BuildDamageEvent.class,e->record(e.build,e.source));
        try{
            var type=Class.forName("mindustryX.events.HealthChangedEvent");
            var entity=type.getField("entity");
            var source=type.getField("source");
            var amount=type.getField("amount");
            var splash=type.getField("isSplash");
            Events.on(type,event->{
                if(eventFailure||roster.isEmpty())return;
                try{
                    if(entity.get(event) instanceof Healthc target){
                        changed(target,source.get(event),amount.getFloat(event),splash.getBoolean(event));
                    }
                }catch(IllegalAccessException|RuntimeException|LinkageError ex){failEvents(ex);}
            });
        }catch(ReflectiveOperationException|LinkageError|SecurityException ignored){ /* vanilla */ }
    }

    void reset(){
        eventFailure=false;
        roster.clear();
        fronts.clear();
        hits.clear();
        visible=null;
        own=null;
        now=0;
    }

    View view(){return visible;}

    // These callbacks are synchronous within the host's damage path. A nonstandard modded
    // projectile must not prevent the remainder of that path from running.
    private void record(Healthc target,Bullet bullet){
        if(eventFailure||roster.isEmpty())return;
        try{nativeHit(target,bullet);}catch(RuntimeException|LinkageError ex){failEvents(ex);}
    }
    private void failEvents(Throwable ex){
        eventFailure=true;hits.clear();
        Log.err("Viola: combat event attribution unavailable; using HP observations",ex);
    }

    private Member member(Unit u){
        Member m=roster.get(u);
        return m!=null&&m.id==u.id&&u.team==own?m:null;
    }

    private Member shooter(Object source){
        if(source instanceof Bullet b){
            if(b.team!=own)return null;
            if(b.owner instanceof Unit u){
                Member owner=member(u);
                if(owner!=null)return owner;
            }
            source=b.shooter;
        }
        return source instanceof Unit u?member(u):null;
    }

    private boolean enemy(Healthc target){
        if(Vars.state==null)return false;
        // Native damage events can arrive after a killing blow has removed its victim.
        if(target instanceof Unit u)return BattleTargets.enemy(u,own)||u.health<=0&&BattleTargets.hostile(u.team,own);
        return target instanceof Building b&&(BattleTargets.enemy(b,own)||b.health<=0&&BattleTargets.hostile(b.team,own));
    }

    // X B518 fires after the HP subtraction but before vanilla's hit event. Its singleton
    // is reused; for direct unit hits source is the victim, not the firing bullet.
    private record Impact(float hp,float unclaimed){}
    private void changed(Healthc target,Object source,float amount,boolean splash){
        if(!Float.isFinite(amount))return;
        float hp=target.health();
        float loss=Math.max(0,Math.min(target.maxHealth(),amount+Math.min(0,hp)));
        if(target instanceof Unit u&&u.team==own){
            Member m=member(u);
            if(m!=null){
                if(m.hp!=Math.max(0,hp))m.taken+=loss;
                m.hp=Math.max(0,hp);
            }
            return;
        }
        if(amount<=0){hits.remove(target);return;}
        boolean needsBullet=!splash&&source==target;
        Member m=needsBullet?null:shooter(source);
        if((!needsBullet&&m==null)||!enemy(target))return;
        Impact previous=hits.get(target);
        if(previous!=null&&previous.hp==hp)return;
        hits.put(target,new Impact(hp,needsBullet?loss:0));
        if(m!=null)m.dealt+=loss;
    }

    private void nativeHit(Healthc target,Bullet bullet){
        if(roster.isEmpty()||target==null)return;
        if(target instanceof Unit u&&u.team==own){
            Member m=member(u);
            if(m!=null)m.sample(u);
            return;
        }
        Member m=shooter(bullet);
        if(m==null||!enemy(target))return;
        float hp=target.health();
        Impact previous=hits.put(target,new Impact(hp,0));
        if(previous!=null&&previous.hp==hp){
            m.dealt+=previous.unclaimed;
            return;
        }
        // Vanilla reports only post-hit HP. Bound a first hit by missing HP and
        // subtract negative HP (overkill); later hits in this frame also have a baseline.
        float damage=estimate(target,bullet);
        float before=previous!=null&&previous.hp>hp?previous.hp:target.maxHealth();
        float loss=Math.min(before-Math.max(0,hp),damage+Math.min(0,hp));
        if(loss>0&&Float.isFinite(loss))m.dealt+=loss;
        m.estimated=true;
    }

    private static float estimate(Healthc target,Bullet bullet){
        float damage=bullet.damage;
        var type=bullet.type;
        var rules=Vars.state.rules;
        if(target instanceof Unit u){
            if(u.shield>0)return 0;
            if(type!=null){
                if(type.maxDamageFraction>0)damage=Math.min(damage,type.maxDamageFraction*u.maxHealth);
                float armor=u.armorOverride>=0?u.armorOverride:u.armor;
                if(!type.pierceArmor)damage=Damage.applyArmor(damage,armor*type.armorMultiplier);
            }
            float multiplier=u.healthMultiplier*rules.unitHealth(u.team);
            if(multiplier>0)damage/=multiplier;
        }else if(target instanceof Building b){
            if(type!=null){
                damage=type.buildingDamage(bullet);
                if(!type.pierceArmor&&b.block!=null){
                    damage=Damage.applyArmor(damage,b.block.armor*type.armorMultiplier*type.blockArmorMultiplier);
                }
            }
            float multiplier=rules.blockHealth(b.team);
            if(multiplier>0)damage/=multiplier;
        }
        return damage;
    }

    private CoreBuild objective(Unit u){
        return u.controller() instanceof CommandAI ai&&ai.attackTarget instanceof CoreBuild core&&BattleTargets.enemy(core,own)?core:null;
    }

    // Reinforcements join the nearest live formation. An existing member stays with its
    // front across splits; selecting several distant fronts never permanently merges them.
    private Front nearest(Unit u,CoreBuild core){
        Front found=null;
        float best=radius*radius;
        for(Front f:fronts){
            if(f.live==0||core!=null&&f.objective!=null&&core!=f.objective)continue;
            float dx=u.x-f.x,dy=u.y-f.y,d=dx*dx+dy*dy;
            if(d<=best){best=d;found=f;}
        }
        if(found==null){found=new Front(now);fronts.add(found);}
        return found;
    }

    void update(Seq<Unit> selected,Team team,double tick,boolean commandMode){
        if(team!=own||tick<now||team==null)reset();
        if(team==null)return;
        own=team;
        now=tick;
        visible=null;
        hits.clear();
        for(Front f:fronts){
            f.live=0;
            f.objective=null;
            f.selected=false;
            if(tick-f.last>=timeout){f.taken=f.dealt=0;f.deaths=0;f.estimated=false;}
        }
        for(var it=roster.keySet().iterator();it.hasNext();){
            Unit u=it.next();
            Member m=roster.get(u);
            Front f=m.front;
            m.selected=false;
            if(u.id!=m.id||u.team!=own){it.remove();continue;}
            // A first impact on the expiration tick belongs to the next engagement.
            if(tick-f.last>=timeout&&!m.destroyed&&!u.dead&&m.dealt==0&&m.taken==0&&u.health>=m.hp){it.remove();continue;}
            boolean died=m.destroyed||u.dead;
            if(died||u.isAdded())m.sample(u);
            m.flush(tick,died);
            if(died)f.wipedAt=tick;
            if(died||!u.isAdded())it.remove();
            else f.add(u,objective(u));
        }
        for(var it=fronts.iterator();it.hasNext();){
            Front f=it.next();
            if(f.live>0)f.wipedAt=Double.NaN;
            else if(!(tick-f.wipedAt<resultTime))it.remove();
        }
        if(!commandMode)return;
        int count=0,n=0;
        float hp=0,max=0,incoming=0,outgoing=0;
        if(selected!=null)for(Unit u:selected){
            if(!BattleTargets.live(u)||u.team!=own)continue;
            Member m=roster.get(u);
            if(m==null){
                CoreBuild core=objective(u);
                m=new Member(u,nearest(u,core));
                roster.put(u,m);
                m.front.add(u,core);
            }
            if(m.selected)continue;
            m.selected=m.front.selected=true;
            count++;
            hp+=u.health;
            max+=u.maxHealth;
            incoming+=m.incoming;
            outgoing+=m.outgoing;
            float fraction=u.health/u.maxHealth;
            if(fraction<.5f){
                if(n==lows.length)lows=Arrays.copyOf(lows,Math.max(8,n*2));
                lows[n++]=fraction;
            }
        }
        float taken=0,dealt=0;
        int deaths=0;
        boolean estimated=eventFailure,wiped=false;
        for(Front f:fronts){
            if(count>0)f.focused=f.selected;
            if(!f.focused)continue;
            if(count==0){
                if(f.live>0)return;
                wiped=true;
            }
            taken+=f.taken;
            dealt+=f.dealt;
            deaths+=f.deaths;
            estimated|=f.estimated;
        }
        if(count==0&&!wiped)return;
        float[] low=n==0?none:Arrays.copyOf(lows,n);
        Arrays.sort(low);
        visible=new View(count,hp,max,deaths,taken,dealt,incoming/3,outgoing/3,low,wiped,estimated);
    }
}
