package viola;

import java.util.*;
import mindustry.content.*;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.type.*;
import static mindustry.Vars.*;
import static viola.CourierPlan.*;

/** Repeating milk runs when the required full-load flight time approaches the entire idle fleet.
 * Pair far and near calls so that a single aircraft has time for both before a buffer drains. */
final class CourierLines {
    private static final class Line {
        final Item item;
        final List<List<Building>> runs=new ArrayList<>();
        int next;
        Line(Item item){this.item=item;}
        double work(Building core){
            double d=0;
            for(var route:runs){Building last=core;for(var b:route){d+=last.dst(b);last=b;}d+=last.dst(core);}
            return d;
        }
    }
    private final Map<Unit,Line> routes=new IdentityHashMap<>();
    private final Set<Key> assigned=new HashSet<>();
    private List<Unit> roster=List.of();
    private List<Building> clients=List.of();
    private Building origin;
    private int smallSlots;
    private final Map<Unit,Integer> savedSlots=new IdentityHashMap<>();
    int slot(Unit u){return owns(u)?roster.indexOf(u):-1;}
    int nextSite(Unit u){var line=routes.get(u);return line==null?-1:line.runs.get(line.next).get(0).pos();}
    void prefer(Unit u,int slot){if(slot>=0)savedSlots.put(u,slot);}
    void finishLoad(){savedSlots.clear();}
    void cursor(Unit u,int target){
        Line line=routes.get(u);if(line==null)return;
        for(int i=0;i<line.runs.size();i++)if(line.runs.get(i).get(0).pos()==target){line.next=i;return;}
    }
    private void restoreSlots(List<Unit> units,int offset){
        if(savedSlots.isEmpty())return;
        var free=new LinkedHashSet<>(units);
        var placed=new HashSet<Integer>();
        for(Unit u:new ArrayList<>(units)){
            int slot=savedSlots.getOrDefault(u,-1)-offset;
            if(slot>=0&&slot<units.size()&&placed.add(slot)){units.set(slot,u);free.remove(u);}
        }
        var it=free.iterator();for(int i=0;i<units.size();i++)if(!placed.contains(i))units.set(i,it.next());
    }
    // Preserve slot indices (including the material side) when an aircraft appears or leaves.
    static void keepSlots(List<Unit> available,List<Unit> previous){
        var vacant=new ArrayList<Integer>();var free=new LinkedHashSet<>(available);
        for(int i=0;i<previous.size()&&i<available.size();i++){
            var u=previous.get(i);
            if(free.remove(u))available.set(i,u);else vacant.add(i);
        }
        var it=free.iterator();for(int slot:vacant)available.set(slot,it.next());
        for(int i=previous.size();i<available.size();i++)available.set(i,it.next());
    }
    void clear(){routes.clear();assigned.clear();roster=List.of();clients=List.of();origin=null;smallSlots=0;}
    boolean covers(Key key){return assigned.contains(key);}
    boolean owns(Unit unit){return routes.containsKey(unit);}
    void plan(Team team,Collection<Building> customers,Map<Unit,Trip> jobs,CourierResume recovery,boolean building){
        if(team.cores().size!=1||customers.size()<8){clear();return;}
        var core=team.core();var domes=new ArrayList<Building>();float work=0;
        for(var b:customers)if(b.block==Blocks.overdriveDome&&CourierGoods.enabled(b,Items.silicon)&&CourierGoods.enabled(b,Items.phaseFabric)){
            float cycle=CourierGoods.period(b,Items.silicon);if(cycle<=0||flight(core,b,UnitTypes.flare.speed)*2>=cycle*8){clear();return;}
            domes.add(b);work+=4*flight(core,b,UnitTypes.flare.speed)/(10*cycle);
        }
        var small=new ArrayList<Unit>();var large=new ArrayList<Unit>();
        var eligible=new ArrayList<Unit>();
        for(Unit u:team.data().units){
            if(u==player.unit()||recovery.held(u)||!CourierFleet.idle(u,team)||u.stack.amount!=0&&!jobs.containsKey(u))continue;
            if(u.itemCapacity()>=10&&CourierFleet.limit(u.type,team.data().countType(u.type),building)>0)eligible.add(u);
        }
        // Apply the per-type cap *after* preferring incumbents, not in entity iteration order.
        eligible.sort(Comparator.comparingInt((Unit u)->routes.containsKey(u)||savedSlots.containsKey(u)?0:1).thenComparingInt(u->u.id));
        var counts=new HashMap<UnitType,Integer>();
        for(var u:eligible){
            int max=CourierFleet.limit(u.type,team.data().countType(u.type),building);
            if(max<=counts.getOrDefault(u.type,0))continue;
            if(u.itemCapacity()>=30)large.add(u);else small.add(u);
            counts.merge(u.type,1,Integer::sum);
        }
        if(domes.size()<8||work<small.size()*.78f||small.size()<4){clear();return;}
        domes.sort(Comparator.comparingDouble((Building b)->-core.dst2(b)).thenComparingInt(Building::pos));
        restoreSlots(small,0);restoreSlots(large,small.size());
        boolean sameNetwork=origin==core&&clients.equals(domes);
        if(sameNetwork){
            keepSlots(small,roster.subList(0,smallSlots));keepSlots(large,roster.subList(smallSlots,roster.size()));
            int usedLarge=roster.size()-smallSlots;
            if(small.size()>=smallSlots&&large.size()>=usedLarge&&small.subList(0,smallSlots).equals(roster.subList(0,smallSlots))
                &&large.subList(0,usedLarge).equals(roster.subList(smallSlots,roster.size())))return;
        }
        // Leave spare carriers for a late circuit. More eligible support units should not
        // constantly reshuffle working lines or lock the entire fleet to regular service.
        int preferred=Math.max(0,(int)Math.ceil((domes.size()-small.size()*.75f)/3));
        int pairs=Math.min(large.size()/2,Math.min(Math.max(1,preferred),Math.max(0,(domes.size()-4)/3)));
        if(domes.size()-pairs*3>small.size()){clear();return;}
        var units=new ArrayList<>(small);units.addAll(large.subList(0,pairs*2));
        if(origin==core&&roster.equals(units)&&clients.equals(domes))return;
        var previous=new IdentityHashMap<>(routes);
        clear();origin=core;roster=units;smallSlots=small.size();clients=List.copyOf(domes);
        var batches=new ArrayList<List<Building>>();
        for(int i=0;i<pairs;i++){
            var batch=new ArrayList<Building>();batch.add(domes.remove(0));
            while(batch.size()<3){
                Building from=batch.get(batch.size()-1);
                var next=Collections.min(domes,Comparator.comparingDouble(b->from.dst(b)+core.dst(b)*.15));
                batch.add(next);domes.remove(next);
            }
            batches.add(batch);
        }
        int count=Math.min(small.size()/2,domes.size());
        if(count>=6&&domes.size()<=2*(count-1)&&large.size()-pairs*2<2)count--;
        for(int side=0;side<2;side++){
            Item item=side==0?Items.silicon:Items.phaseFabric;
            for(int i=0;i<pairs;i++){
                var line=new Line(item);line.runs.add(batches.get(i));assign(large.get(i*2+side),line);
            }
            var lines=new ArrayList<Line>();for(int i=0;i<count;i++)lines.add(new Line(item));
            for(Building b:domes){
                var line=Collections.min(lines,Comparator.comparingDouble(l->l.work(core)));
                line.runs.add(List.of(b));
            }
            for(int i=0;i<count;i++){
                var u=small.get(i*2+side);var line=lines.get(i);var old=previous.get(u);
                if(old!=null&&old.item==item&&old.runs.equals(line.runs))line.next=old.next;
                else{
                    // A changed roster must not restart every circuit at its first stop.
                    float lowest=Float.POSITIVE_INFINITY;
                    for(int j=0;j<line.runs.size();j++){
                        var b=line.runs.get(j).get(0);
                        float slack=b.items.get(item)*CourierGoods.period(b,item)-flight(core,b,u.speed());
                        if(slack<lowest){line.next=j;lowest=slack;}
                    }
                }
                assign(u,line);
            }
        }
    }
    private void assign(Unit u,Line line){
        routes.put(u,line);
        for(var batch:line.runs)for(Building b:batch)assigned.add(new Key(b,line.item));
    }
    Trip next(Unit u,int stock){
        var line=routes.get(u);if(line==null||stock<=0&&u.stack.amount==0)return null;
        if(u.stack.amount>0&&u.stack.item!=line.item)return null;
        var batch=line.runs.get(line.next);
        Trip t=new Trip(u,origin,line.item);t.line=true;t.carried=u.stack.amount;
        int left=Math.min(u.itemCapacity(),t.carried+Math.max(0,stock));
        for(var b:batch){
            if(left<=0)break;
            int amount=Math.min(left,b.getMaximumAccepted(t.item));
            t.stops.add(new Stop(new Key(b,t.item),amount));t.load+=amount;left-=amount;
        }
        if(t.load<=0)return null;
        line.next=(line.next+1)%line.runs.size();
        return t;
    }
    boolean resume(Unit u,int target,boolean outbound,Trip t){
        var line=routes.get(u);if(line==null||t!=null&&t.item!=line.item)return false;
        for(int i=0;i<line.runs.size();i++){
            var batch=line.runs.get(i);
            for(int j=0;j<batch.size();j++)if(batch.get(j).pos()==target){
                line.next=i;
                if(t!=null){
                    t.stops.clear();t.line=true;t.picked=outbound;
                    if(!outbound){t.carried=u.stack.amount;t.load=0;}
                    for(int k=j;k<batch.size();k++){
                        var dst=batch.get(k);int amount=dst.getMaximumAccepted(t.item);
                        t.stops.add(new Stop(new Key(dst,t.item),amount));
                        if(!outbound)t.load+=amount;
                    }
                    line.next=(i+1)%line.runs.size();
                }
                return true;
            }
        }
        return false;
    }
    Item item(Unit u){var line=routes.get(u);return line==null?null:line.item;}
}
