package viola;

import java.util.*;
import mindustry.content.*;
import mindustry.gen.Building;
import arc.Core;
import static viola.CourierPlan.*;
import static viola.Lang.t;

/** One manifest per material and customer, not a binary lock per destination. */
final class CourierSupply {
    record Arrival(float eta,int amount){}
    static final class Ledger {
        final List<Arrival> arrivals=new ArrayList<>();
        int risk;
        boolean seenStock,empty,blocked;
        double lastMiss;
        void observe(int have,double now){
            if(have>0)seenStock=true;
            if(have==0&&!empty&&seenStock){risk=Math.min(3,risk+1);lastMiss=now;}
            empty=have==0;
            if(risk>0&&now-lastMiss>=CourierRates.window){risk--;lastMiss=now;}
        }
        float first(){return arrivals.isEmpty()?Float.POSITIVE_INFINITY:arrivals.get(0).eta;}
        // Horizon of already scheduled flights, capped at storage capacity at each arrival.
        float horizon(int stock,int capacity,float period,float progress){
            float until=Math.max(0,stock*period-progress);
            for(var a:arrivals)until=Math.min(a.eta+capacity*period,Math.max(until,a.eta)+a.amount*period);
            return until;
        }
        // Stop at the first uncovered interval. A late flight cannot cover an earlier gap.
        int covered(int have,int capacity,float period,float progress){
            int sum=have;
            for(var a:arrivals){
                if(a.eta>sum*period-progress)break;
                int consumed=(int)((a.eta+progress)/period);
                sum=Math.min(sum+a.amount,capacity+consumed);
            }
            return sum;
        }
    }
    enum Reason {
        STOCK("核心可用库存不足","Low available core stock"),FLEET("无可派单位（忙碌、指挥或限额）","No available couriers"),
        FIRST("首批物资在途","First delivery en route"),LATE("到货晚于耗尽","Late delivery"),
        FAR("单程超过满仓续航","Flight exceeds buffer"),OFF("客户断电或停用","Unpowered or disabled"),
        UNSAFE("航线受阻，等待安全路径","Waiting for a safe route");
        final String zh,en;
        Reason(String zh,String en){this.zh=zh;this.en=en;}
    }
    private final EnumSet<Reason> causes=EnumSet.noneOf(Reason.class);
    private final EnumMap<Reason,Double> recorded=new EnumMap<>(Reason.class);
    void cause(Reason reason){causes.add(reason);}
    String summary(double now){
        var lines=new StringJoiner("\n");
        for(var r:Reason.values()){
            if(causes.contains(r))lines.add(t(r.zh,r.en));
            else if(causes.isEmpty()&&now-recorded.getOrDefault(r,Double.NEGATIVE_INFINITY)<=CourierRates.window)
                lines.add(t("近期：","Recent: ")+t(r.zh,r.en));
        }
        return lines.toString();
    }
    private final Map<Key,Ledger> ledgers=new HashMap<>();
    private final Map<String,Integer> issues=new LinkedHashMap<>();
    private final Map<String,Double> recent=new LinkedHashMap<>();
    private final Set<String> initial=new HashSet<>();
    private void initial(String reason){initial.add(reason);issue(reason);}
    private String example="";
    private double exampleAt;
    private final Map<Key,String> blocked=new HashMap<>();
    void clear(){causes.clear();recorded.clear();example="";ledgers.clear();initial.clear();issues.clear();recent.clear();blocked.clear();}
    // Observe between scans too: an inventory can hit zero and be refilled on the same update.
    void observe(double now){
        for(var e:ledgers.entrySet()){
            var k=e.getKey();var b=k.target();var l=e.getValue();
            if(!b.isValid()||b.items==null||!b.enabled||!Core.settings.getBool(CourierGoods.key(b.block),true))continue;
            int have=b.items.get(k.item());
            if(!l.empty&&l.seenStock&&have==0){
                String why=blocked.get(k);
                if(why==null)why=l.arrivals.isEmpty()?t("未及时补货","Restock overdue"):t("到货晚于耗尽","Delivery behind consumption");
                recent.put(k.item().localizedName+" · "+why,now);
                if(!blocked.containsKey(k))recorded.put(Reason.LATE,now);
                Building core=b.closestCore();
                exampleAt=now;
                example=b.block.localizedName+" ("+b.tileX()+", "+b.tileY()+") · "+k.item().localizedName+" · "+why;
                if(core!=null)example+=t(" · 距核心 "," · Core distance ")+Math.round(b.dst(core)/mindustry.Vars.tilesize)+t(" 格"," tiles");
            }
            l.observe(have,now);
        }
    }
    void begin(Set<Building> customers,Collection<Trip> jobs,double now){
        causes.clear();initial.clear();issues.clear();blocked.clear();recent.entrySet().removeIf(e->now-e.getValue()>CourierRates.window);ledgers.keySet().removeIf(k->!customers.contains(k.target()));
        for(var l:ledgers.values()){l.arrivals.clear();l.blocked=false;}
        for(Trip trip:jobs){
            if(trip.paused||trip.awaitingRoom)continue;
            float speed=Math.max(.1f,trip.unit.speed());
            float eta=Math.max(0,(float)(trip.ready-now));
            Building from=null;int left=trip.load;
            if(!trip.picked){from=trip.core;eta=Math.max(eta,trip.unit.dst(from)/speed);}
            for(Stop stop:trip.stops){
                if(left<=0)break;
                Building to=stop.key().target();
                eta=from==null?Math.max(eta,trip.unit.dst(to)/speed):eta+Math.max(delay,from.dst(to)/speed);
                if(trip.blocked)ledger(stop.key()).blocked=true;
                ledger(stop.key()).arrivals.add(new Arrival(eta,Math.min(left,stop.amount())));
                from=to;left-=stop.amount();
            }
        }
        for(var l:ledgers.values())if(l.arrivals.size()>1)l.arrivals.sort(Comparator.comparingDouble(Arrival::eta));
    }
    Ledger ledger(Key key){return ledgers.computeIfAbsent(key,k->new Ledger());}
    void issue(String reason){issues.merge(reason,1,Integer::sum);}
    void check(Need n,int available,boolean noPlane){
        var l=ledger(n.key());
        String reason=available<=0?t("核心可用库存不足（含保留和预订）","No unreserved core stock"):
            noPlane?t("无可派单位（忙碌、指令或限额）","No free eligible unit or quota"):null;
        if(reason!=null&&l.arrivals.isEmpty())blocked.put(n.key(),reason);
        if(!l.empty)return;
        if(!l.seenStock&&l.first()<Float.POSITIVE_INFINITY)cause(Reason.FIRST);
        else if(l.first()<Float.POSITIVE_INFINITY)cause(flight(n.core(),n.target(),UnitTypes.flare.speed)>=n.period()*n.target().getMaximumAccepted(n.item())?Reason.FAR:Reason.LATE);
        else cause(available<=0?Reason.STOCK:noPlane?Reason.FLEET:l.seenStock?Reason.LATE:Reason.FIRST);
        String label=n.item().localizedName+" · ";
        if(l.first()<Float.POSITIVE_INFINITY){
            if(!l.seenStock)initial(label+t("首批在途","Initial delivery en route"));
            else if(flight(n.core(),n.target(),UnitTypes.flare.speed)>=n.period()*n.target().getMaximumAccepted(n.item()))
                issue(label+t("单程超过满仓续航","Flight exceeds full buffer"));
            else issue(label+t("到货晚于耗尽","Delivery behind consumption"));
        }else if(reason!=null)issue(label+reason);
        else if(l.seenStock)issue(label+t("正在补派","Redispatching"));
        else initial(label+t("等待首批送达","Awaiting initial delivery"));
    }
    void finish(double now){
        for(var cause:causes)if(cause!=Reason.FIRST)recorded.put(cause,now);
        for(String reason:issues.keySet())if(!initial.contains(reason))recent.put(reason,now);
    }
    String report(double now){
        var s=new StringBuilder();
        if(!issues.isEmpty()){
            s.append(t("\n当前情况","\nCurrent issues"));
            issues.forEach((issue,count)->s.append('\n').append(issue).append(" ×").append(count));
        }
        boolean title=false;
        for(var e:recent.entrySet())if(now-e.getValue()<=CourierRates.window&&!issues.containsKey(e.getKey())){
            if(!title)s.append(t("\n近 3 分钟记录","\nLast 3 min"));title=true;
            s.append('\n').append(e.getKey());
        }
        if(!example.isEmpty()&&now-exampleAt<=CourierRates.window)
            s.append(t("\n最近耗尽：","\nLast depleted: ")).append(example);
        return s.toString();
    }
}
