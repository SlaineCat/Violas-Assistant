package viola;

import arc.Events;
import arc.struct.Seq;
import java.util.*;
import mindustry.ai.types.CommandAI;
import mindustry.game.EventType.*;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Unit;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;
import static mindustry.Vars.*;

/** Read-only observations. Never infer the attacker from an enemy's health change alone. */
final class BattleTargets {
    record Bar(Building building,float hp,float max,float trail){}

    /** A burst has one deadline. Reversals change the side of the white strip, not its deadline. */
    static final class Trail {
        private static final double hold=9,duration=36;
        private double last=Double.NaN,start=Double.NaN;
        private float previous,maximum,value;

        void reset(){last=start=Double.NaN;}
        float sample(float hp,float max,double tick){
            if(!Float.isFinite(hp)||!Float.isFinite(max)||max<=0||!Double.isFinite(tick)){
                reset();return 0;
            }
            hp=Math.max(0,Math.min(hp,max));
            if(Double.isNaN(last)||maximum!=max||tick<last||tick-last>=duration){
                start=Double.NaN;value=hp;
            }else{
                if(hp!=previous){
                    if(Double.isNaN(start))start=tick;
                    if(hp>previous&&value>previous||hp<previous&&value<previous){
                        value=previous;last=tick;
                    }
                }
                if(!Double.isNaN(start)){
                    double end=start+duration,from=Math.max(last,start+hold);
                    if(tick>=end||value==hp){value=hp;start=Double.NaN;}
                    else if(tick>from)value+=(hp-value)*(float)((tick-from)/(end-from));
                }
            }
            maximum=max;last=tick;previous=hp;
            return value;
        }
    }

    private static final double linger=300;
    private static final class Target {
        final Building building;
        final Team owner;
        final Trail trail=new Trail();
        final long first;
        double hit=Double.NEGATIVE_INFINITY;
        boolean commanded;
        Target(Building b,long frame){building=b;owner=b.team;first=frame;}
        Bar sample(double tick){
            float max=building.maxHealth,hp=Math.min(building.health,max);
            return new Bar(building,hp,max,trail.sample(hp,max,tick));
        }
    }
    private static final class Order {
        final int id;
        CoreBuild core;
        Team owner;
        double selectedAt;
        Order(Unit u){id=u.id;}
    }

    private final IdentityHashMap<Unit,Order> orders=new IdentityHashMap<>();
    private final IdentityHashMap<CoreBuild,Target> active=new IdentityHashMap<>();
    private final ArrayList<Target> sorted=new ArrayList<>();
    private final ArrayList<Bar> bars=new ArrayList<>();
    private final List<Bar> view=Collections.unmodifiableList(bars);
    private static final Comparator<Target> order=Comparator.comparingLong((Target t)->t.first)
        .thenComparingInt(t->t.building.pos());
    private Team own;
    private long frame;
    private double lastTick;
    private boolean installed;
    private Target underMouse;
    private Bar hover;

    List<Bar> cores(){return view;}
    Bar hover(){return hover;}
    // A capture or removal may land between update and draw. Both layers use the same compact list.
    void beforeDraw(Team team){
        if(team!=own){reset();return;}
        if(hover!=null&&(underMouse.owner!=hover.building.team||!enemy(hover.building,team)))hover=null;
        for(int i=bars.size()-1;i>=0;i--){
            Building b=bars.get(i).building;
            var t=active.get(b);
            if(t==null||t.owner!=b.team||!enemy(b,team))bars.remove(i);
        }
    }

    void install(){
        if(installed)return;
        installed=true;
        Events.on(ResetEvent.class,e->reset());
        Events.on(WorldLoadEvent.class,e->reset());
        Events.on(BuildDamageEvent.class,e->{
            // Both the event and bullet are reused. Consume their fields synchronously.
            if(!(e.build instanceof CoreBuild b)||e.source==null||state==null||player==null)return;
            Team team=player.team();
            if(e.source.team!=team||!enemy(b,team))return;
            if(own!=team||state.tick<lastTick)reset();
            own=team;
            target(b).hit=state.tick;
        });
    }

    void reset(){
        orders.clear();active.clear();sorted.clear();bars.clear();underMouse=null;hover=null;
        own=null;frame=0;lastTick=Double.NEGATIVE_INFINITY;
    }

    static boolean hostile(Team other,Team own){
        return own!=null&&own!=Team.derelict&&other!=null&&other!=own&&other!=Team.derelict;
    }
    static boolean enemy(Building b,Team own){
        return b!=null&&hostile(b.team,own)&&b.block!=null&&b.tile!=null&&b.isValid()
            &&b.health>0&&Float.isFinite(b.health)&&b.maxHealth>0&&Float.isFinite(b.maxHealth);
    }
    static boolean live(Unit u){
        return u!=null&&u.isValid()&&u.health>0&&Float.isFinite(u.health)&&u.maxHealth>0&&Float.isFinite(u.maxHealth);
    }
    static boolean enemy(Unit u,Team own){
        return u!=null&&hostile(u.team,own)&&live(u);
    }

    private Target target(CoreBuild b){
        var t=active.get(b);
        if(t==null||t.owner!=b.team)active.put(b,t=new Target(b,frame));
        return t;
    }

    void update(Seq<Unit> selected,Team team,double tick,boolean commandMode,Building hovered){
        if(team==null||team==Team.derelict||state==null||!Double.isFinite(tick)){reset();return;}
        if(own!=team||tick<lastTick)reset();
        own=team;lastTick=tick;
        if(hovered instanceof CoreBuild||!enemy(hovered,team)){
            underMouse=null;hover=null;
        }else{
            if(underMouse==null||underMouse.building!=hovered||underMouse.owner!=hovered.team)
                underMouse=new Target(hovered,frame);
            hover=underMouse.sample(tick);
        }

        // The native selection may still contain a final command on the frame command mode exits.
        for(var t:active.values())t.commanded=false;
        if(selected!=null)for(int i=0;i<selected.size;i++){
            var u=selected.get(i);
            if(!live(u)||u.team!=team||!(u.controller() instanceof CommandAI))continue;
            var o=orders.get(u);
            if(o==null||o.id!=u.id)orders.put(u,o=new Order(u));
            o.selectedAt=tick;
        }
        // Selection can disappear before a command arrives. Retain actual orders, not the whole army.
        for(var it=orders.keySet().iterator();it.hasNext();){
            var u=it.next();var o=orders.get(u);
            if(o.id!=u.id||u.team!=team||!live(u)||!(u.controller() instanceof CommandAI ai)){
                it.remove();continue;
            }
            if(!(ai.attackTarget instanceof CoreBuild b)||b.tile==null||!b.isValid()){
                o.core=null;
                if(tick-o.selectedAt>30)it.remove();
                continue;
            }
            if(o.core!=b){o.core=b;o.owner=b.team;}
            // A stale command referencing the same object must not transfer to its captor.
            if(o.owner==b.team&&hostile(b.team,team))target(b).commanded=true;
        }
        // Validate the sampled health once per distinct core, not once per soldier.
        sorted.clear();bars.clear();
        for(var it=active.values().iterator();it.hasNext();){
            var t=it.next();
            if(t.owner!=t.building.team||!enemy(t.building,team)||!t.commanded&&tick-t.hit>=linger)it.remove();
            else sorted.add(t);
        }
        sorted.sort(order);
        for(var t:sorted)bars.add(t.sample(tick));
        frame++;
    }
}
