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
    void clear(){routes.clear();assigned.clear();roster=List.of();clients=List.of();origin=null;}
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
        var counts=new HashMap<UnitType,Integer>();
        for(Unit u:team.data().units){
            if(u==player.unit()||recovery.held(u)||!CourierFleet.idle(u,team)||u.stack.amount!=0&&!jobs.containsKey(u))continue;
            int max=CourierFleet.limit(u.type,team.data().countType(u.type),building);
            if(max<=counts.getOrDefault(u.type,0))continue;
            if(u.itemCapacity()>=30)large.add(u);else if(u.itemCapacity()>=10)small.add(u);else continue;
            counts.merge(u.type,1,Integer::sum);
        }
        if(domes.size()<8||work<small.size()*.78f||small.size()<4){clear();return;}
        domes.sort(Comparator.comparingDouble((Building b)->-core.dst2(b)).thenComparingInt(Building::pos));
        var order=Comparator.comparingInt((Unit u)->u.id);small.sort(order);large.sort(order);
        int pairs=Math.min(large.size()/2,Math.max(0,(domes.size()-4)/3));
        if(domes.size()-pairs*3>small.size()){clear();return;}
        var units=new ArrayList<>(small);units.addAll(large.subList(0,pairs*2));
        if(origin==core&&roster.equals(units)&&clients.equals(domes))return;
        var previous=new IdentityHashMap<>(routes);
        clear();origin=core;roster=units;clients=List.copyOf(domes);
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
