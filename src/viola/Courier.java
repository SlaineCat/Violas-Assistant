package viola;

import arc.*;
import arc.struct.Seq;
import arc.util.*;
import java.util.*;
import mindustry.content.*;
import mindustry.game.EventType.*;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;
import static mindustry.Vars.*;
import static viola.CourierPlan.*;

/** One dispatcher on the simulation owner. Inventory changes use the same calls as LExecutor. */
final class Courier {
    static final String enabled="va-courier";
    private final Seq<Building> destinations=new Seq<>();
    private final Set<Building> linked=new HashSet<>();
    private final List<Need> needs=new ArrayList<>();
    private final Map<Unit,Trip> jobs=new LinkedHashMap<>();
    private final Map<Unit,Double> rest=new HashMap<>(),cooldown=new HashMap<>();
    private final Set<Key> reserved=new HashSet<>();
    private final Map<Trip,Float> forecast=new HashMap<>();
    private final Map<Item,Integer> stock=new HashMap<>();
    private final Map<UnitType,Integer> counts=new HashMap<>();
    private Team team;
    private double scan,buildingUntil,clock;
    final CourierLines lines=new CourierLines();
    private final Map<Unit,CourierMemory.Row> resumeLegs=new IdentityHashMap<>();
    final CourierMemory memory=new CourierMemory(this);
    private final CourierAirspace air=new CourierAirspace();
    private final Map<Unit,CourierDepot.Claim> retiring=new IdentityHashMap<>();
    private final CourierDepot depot=new CourierDepot();
    private final CourierRates rates=new CourierRates();
    private final CourierSupply supply=new CourierSupply();
    final CourierResume recovery=new CourierResume();
    private boolean failed;
    private int waiting,shortages;
    static boolean local(){
        return state!=null&&state.isGame()&&!state.isEditor()&&!state.gameOver&&Multiplayer.dispatch()
            &&player!=null&&player.team()!=Team.derelict&&state.rules.logicUnitControl;
    }
    void install(Coverage coverage){
        rates.install(coverage,this);
        CourierBlueprints.install();
        CourierProcessors.install(this);
        installMemory();
        Events.run(Trigger.afterGameUpdate,()->{
            if(failed)return;
            try{update();}catch(RuntimeException|LinkageError ex){
                clear();failed=true;Log.err("Viola: courier stopped",ex);
                ui.showInfoToast(Lang.t("外卖平台出错，已停止派单","Courier error. Dispatch stopped."),5);
            }
        });
    }
    void installMemory(){
        mindustry.io.SaveVersion.addCustomChunk("violas-assistant-couriers-v1",memory);
        Events.on(WorldLoadBeginEvent.class,e->{memory.discard();clear();});
        Events.on(ResetEvent.class,e->{memory.discard();clear();});
    }
    private void clear(){
        resumeLegs.clear();lines.finishLoad();lines.clear();CourierCargo.clear();retiring.clear();depot.clear();air.clear();rates.clear();supply.clear();recovery.clear();team=null;failed=false;clock=scan=buildingUntil=0;waiting=shortages=0;
        jobs.clear();rest.clear();cooldown.clear();destinations.clear();linked.clear();needs.clear();reserved.clear();stock.clear();forecast.clear();counts.clear();
    }
    void retire(mindustry.world.blocks.logic.LogicBlock.LogicBuild p,List<CourierDepot.Claim> claims){
        for(var claim:claims)if(claim.release(p)&&Core.settings.getBool(enabled,false))retiring.put(claim.u(),claim);
    }
    private void handoff(){
        for(var it=retiring.values().iterator();it.hasNext();){
            var claim=it.next();var u=claim.u();
            if(u.controller()==claim.ai()&&u.isValid()&&claim.ai().controlTimer<=0)continue;
            it.remove();
            if(u.id!=claim.id()||u.lastCommanded!=claim.stamp()||!CourierFleet.idle(u,team)||!availableForReturn(u)
                ||CourierFleet.limit(u.type,team.data().countType(u.type),false)<=0)continue;
            if(u.stack.amount==0)depot.park(u,clock);
            else if((u.stack.item==Items.silicon||u.stack.item==Items.phaseFabric)&&u.closestCore()!=null){
                var trip=new Trip(u,u.closestCore(),u.stack.item);trip.load=u.stack.amount;trip.picked=true;
                trip.ready=clock+delay;jobs.put(u,trip);
            }
        }
    }
    private void refreshLinks(){
        destinations.clear();CourierProcessors.targets(team,destinations);linked.clear();for(var dst:destinations)linked.add(dst);
    }
    void update(){
        if(!local()||!Core.settings.getBool(enabled,false)){if(team!=null)clear();return;}
        if(control!=null&&control.input!=null)tick(CourierFleet.building(),clock+Time.delta);
    }
    int active(){return (int)jobs.values().stream().filter(t->!t.paused&&!t.awaitingRoom).count();}
    void tick(boolean constructing,double now){
        if(!local()||!Core.settings.getBool(enabled,false)){if(team!=null)clear();return;}
        if(state.isPaused())return;
        if(team!=player.team()){clear();team=player.team();}
        clock=now;handoff();
        if(constructing)buildingUntil=now+180;
        boolean building=now<buildingUntil;
        boolean plan=now>=scan;
        if(plan){
            refreshLinks();rates.links(destinations);recovery.prune(team);CourierCargo.prune(team);
            if(!destinations.isEmpty())memory.apply(team.data().units);
            if(!resumeLegs.isEmpty()){
                lines.plan(team,linked,jobs,recovery,building);
                lines.finishLoad();
                resumeLegs.forEach((u,row)->{
                    if(row.slot()>=0)lines.cursor(u,row.next());
                    else if(row.target()!=-1&&!lines.resume(u,row.target(),row.outbound(),jobs.get(u)))legacyTarget(u,row);
                });
                resumeLegs.clear();
            }
            scan=now+15;
            rest.entrySet().removeIf(e->e.getValue()<=now||!e.getKey().isValid());
            cooldown.entrySet().removeIf(e->e.getValue()<=now||!e.getKey().isValid());
        }
        rates.sample(Time.delta);supply.observe(now);
        if(!jobs.isEmpty()||depot.active()){air.couriers(jobs.keySet());air.update(team,now);}
        counts.clear();
        for(var it=jobs.values().iterator();it.hasNext();){
            var trip=it.next();Unit u=trip.unit;
            int limit=CourierFleet.limit(u.type,team.data().countType(u.type),false);
            if(u.id==trip.id&&u.isValid()&&u.team==team&&(CourierFleet.piloted(u)||trip.interrupted()||
                u.controller() instanceof mindustry.ai.types.CommandAI ai&&(ai.hasCommand()||ai.attackTarget!=null||!ai.commandQueue.isEmpty()
                    ||ai.currentCommand()!=mindustry.ai.UnitCommand.moveCommand))){
                CourierCargo.forget(u);it.remove();recovery.hold(trip);continue;
            }
            // Passive fire must not strand a courier inside a newly visible anti-air envelope.
            if(u.id==trip.id&&limit>0&&!(building&&CourierFleet.support(u.type)&&net.active())&&CourierFleet.movable(u,team)&&air.danger(u)){
                trip.blocked=true;air.steer(u,u,0);counts.merge(u.type,1,Integer::sum);continue;
            }
            if(u.id!=trip.id||!CourierFleet.idle(u,team)||limit==0
                ||u.stack.amount!=(trip.picked?trip.load:trip.carried)||u.stack.amount>0&&u.stack.item!=trip.item){
                it.remove();
                if(u.id==trip.id&&u.team==team&&u.isValid()&&u.stack.item==trip.item&&u.stack.amount>0&&(trip.picked||trip.carried>0))
                    recovery.hold(trip); // allow explicit recovery after combat, logic or quota interruption
                else rest.put(u,now+600);
                continue;
            }
            trip.paused=building&&CourierFleet.support(u.type)||counts.getOrDefault(u.type,0)>=limit;
            if(trip.paused){
                if(!trip.picked&&trip.carried==0)it.remove();else {trip.picked=true;trip.load=u.stack.amount;trip.stops.clear();} // return held cargo only after building stops
                continue;
            }
            if(trip.line&&trip.picked&&trip.stops.isEmpty()&&trip.load>0&&lines.item(u)==trip.item&&plan&&validCore(trip.core,team)){
                int available=supply(trip.core,trip.item);
                for(var other:jobs.values())if(other.item==trip.item&&!other.picked)available-=Math.max(0,other.load-other.carried);
                Trip repeat=lines.next(u,Math.max(0,available));
                if(repeat!=null){
                    trip.stops.addAll(repeat.stops);trip.picked=false;trip.line=true;trip.awaitingRoom=false;
                    trip.load=repeat.load;trip.carried=repeat.carried;
                }
            }
            if(trip.awaitingRoom&&plan)CourierCargo.redirect(trip,destinations,jobs.values());
            if(trip.awaitingRoom){
                var home=u.closestCore();
                if(home!=null&&home.items.get(trip.item)>=home.storageCapacity){
                    CourierDepot.waitOutside(u,home,air);continue;
                }
                if(now<trip.ready)continue;
            }
            if(step(trip,now)){
                it.remove();
                // Transfer cooldown does not prevent flight back to the core.
                if(u.stack.amount>0)recovery.hold(trip);
                else if(trip.ready>now+delay)rest.put(u,trip.ready);
                else {rest.put(u,now+1);if(trip.ready>now)cooldown.put(u,trip.ready);depot.park(u,now);}
            }
            else counts.merge(u.type,1,Integer::sum);
        }
        if(plan)assign(now,building);
        depot.update(team,now,building,air);
    }
    Trip manifest(Unit u){return jobs.get(u);}
    float remaining(double until){return (float)Math.min(36000,Math.max(0,until-clock));}
    float cooldownLeft(Unit u){return remaining(cooldown.getOrDefault(u,0d));}
    void continueSaved(Unit u,CourierMemory.Row row){
        if(u==player.unit()||!CourierFleet.freeMovement(u,team)||u.lastCommanded!=null||!availableForReturn(u)
            ||CourierFleet.limit(u.type,team.data().countType(u.type),false)<=0||u.flag!=0&&!CourierCargo.oldRoute(u,team))return;
        var saved=row.order();
        if(saved!=null){
            var core=world.build(saved.core());
            if(!validCore(core,team)||core.pos()!=saved.core()||saved.load()>u.itemCapacity()){
                adopt(u,true);return;
            }
            Trip t=new Trip(u,core,saved.item());t.load=saved.load();t.picked=saved.picked();t.carried=t.picked?0:u.stack.amount;
            t.ready=clock+saved.remaining();t.relay=saved.relay();t.line=saved.line();t.awaitingRoom=saved.waiting();
            for(var stop:saved.stops()){
                Building dst=world.build(stop.pos());
                if(dst!=null&&dst.pos()==stop.pos()&&linked.contains(dst)&&dst.team==team&&CourierGoods.enabled(dst,t.item))
                    t.stops.add(new Stop(new Key(dst,t.item),stop.amount()));
            }
            // Only use existing cargo, never resurrect a missing destination or its reservation.
            if(t.stops.isEmpty()&&!saved.stops().isEmpty()){adopt(u,true);return;}
            CourierCargo.permit(u);jobs.put(u,t);
        }else if(!adopt(u,true)&&u.stack.amount!=0)return;
        if(row.cooldown()>0)cooldown.put(u,clock+row.cooldown());
        if(row.slot()>=0||row.target()!=-1){lines.prefer(u,row.slot());resumeLegs.put(u,row);}
    }
    private void legacyTarget(Unit u,CourierMemory.Row row){
        var t=jobs.get(u);var dst=world.build(row.target());
        if(t==null||!row.outbound()||dst==null||dst.pos()!=row.target()||!linked.contains(dst)||!CourierGoods.enabled(dst,t.item))return;
        t.stops.clear();t.stops.add(new Stop(new Key(dst,t.item),t.load));
    }
    boolean owned(Unit u){
        var t=jobs.get(u);
        if(recovery.held(u)||team!=u.team||player.unit()==u)return false;
        if(t==null)return u.stack.amount==0&&(CourierCargo.permitted(u)||lines.owns(u)||cooldown.containsKey(u));
        if(t.id!=u.id||t.interrupted())return false;
        return u.stack.amount==(t.picked?t.load:t.carried)&&(u.stack.amount==0||u.stack.item==t.item);
    }
    boolean adopt(Unit u,boolean allowFlag){
        if(team==null||!availableForReturn(u)||!CourierCargo.canAdopt(u,team,allowFlag)||u.closestCore()==null)return false;
        CourierCargo.permit(u);rest.remove(u);depot.release(u);
        if(u.stack.amount>0){
            var trip=CourierCargo.loaded(u,clock);CourierCargo.redirect(trip,destinations,jobs.values());jobs.put(u,trip);
        }
        scan=0;return true;
    }
    boolean availableForReturn(Unit u){return !jobs.containsKey(u)&&!recovery.held(u);}
    boolean reclaim(CourierDepot.Legacy old){
        var u=old.unit();
        if(team==null||!local()||team!=player.team()||!Core.settings.getBool(enabled,false)||!availableForReturn(u)
            ||old.stamp()!=u.lastCommanded||!old.equals(CourierDepot.candidate(u,team)))return false;
        return adopt(u,true);
    }
    boolean resume(CourierResume.Choice c,boolean confirmed){
        if(!recovery.release(c,team,confirmed))return false;
        Trip previous=c.trip();Unit u=previous.unit;rest.remove(u);scan=0;
        if(u.stack.amount>0){
            // An interrupted route can already have replacements. Never replay stale stops.
            previous.stops.clear();previous.commandStamp=u.lastCommanded;previous.controller=u.controller();previous.blocked=false;
            previous.picked=true;previous.carried=0;previous.line=previous.relay=false;previous.load=u.stack.amount;previous.paused=previous.awaitingRoom=false;
            previous.ready=clock+delay;jobs.put(u,previous);
        }else depot.park(u,clock);
        return true;
    }
    private Building core(Building target){
        Building best=null;
        for(CoreBuild b:team.cores())if(validCore(b,team)&&(best==null||b.dst2(target)<best.dst2(target)))best=b;
        return best;
    }
    static boolean validCore(Building b,Team team){return b instanceof CoreBuild&&b.team==team&&b.isValid()&&b.items!=null;}
    private static int supply(Building b,Item item){return Math.max(0,b.items.get(item)-Math.max(0,Core.settings.getInt("va-courier-stock",CourierSettings.defaultStock)));}
    private static boolean relay(Building b,Item item,float period,float travel){
        return b.block==Blocks.overdriveDome&&travel*2>=period*(b.getMaximumAccepted(item)-2);
    }
    private void assign(double now,boolean building){
        waiting=shortages=0;needs.clear();reserved.clear();stock.clear();forecast.clear();
        supply.begin(linked,jobs.values(),now);
        for(var trip:jobs.values())if(trip.blocked){
            supply.cause(CourierSupply.Reason.UNSAFE);supply.issue(Lang.t("航线受阻，等待安全路径","No safe flight path"));
        }
        if(linked.isEmpty()){lines.clear();supply.finish(now);return;}
        if(team.cores().isEmpty()){
            lines.clear();supply.cause(CourierSupply.Reason.STOCK);supply.issue(Lang.t("没有己方核心","No friendly core"));supply.finish(now);return;
        }
        for(Building b:destinations)if(Core.settings.getBool(CourierGoods.key(b.block),true)){
            if(!b.enabled||b.power!=null&&b.power.status<=0&&b.efficiency<=0)supply.cause(CourierSupply.Reason.OFF);
            if(!b.enabled)supply.issue(Lang.t("客户已停用","Customer disabled"));
            else if(b.power!=null&&b.power.status<=0&&b.efficiency<=0)supply.issue(Lang.t("客户无电","Customer unpowered"));
        }
        // Friendly cores share one ItemModule in the base game. Reserve uncollected cargo only.
        for(Item item:new Item[]{Items.phaseFabric,Items.silicon}){
            stock.put(item,supply(team.cores().first(),item));
            for(Building b:destinations){
                if(!CourierGoods.enabled(b,item))continue;
                int have=b.items.get(item),space=b.getMaximumAccepted(item)-have;
                Key key=new Key(b,item);var ledger=supply.ledger(key);ledger.observe(have,now);
                float period=CourierGoods.period(b,item);if(!(period>0))continue;
                Building core=core(b);if(core==null)continue;
                float progress=b instanceof mindustry.world.blocks.defense.OverdriveProjector.OverdriveBuild o?
                    Math.min(period,o.useProgress/Math.max(.01f,b.timeScale())):period;
                int covered=ledger.covered(have,have+space,period,progress);
                float travel=flight(core,b,UnitTypes.flare.speed);
                if(relay(b,item,period,travel)){
                    if(have>0&&b.efficiency<=0)continue;
                    float until=ledger.horizon(have,have+space,period,progress);
                    needs.add(new Need(key,have,space,period,core,until-2*travel-2*period));
                    continue;
                }
                if(!ledger.arrivals.isEmpty()){
                    float first=ledger.first();
                    int pending=0;for(var a:ledger.arrivals)pending+=a.amount();
                    boolean late=first>(have-1)*period&&first>travel+delay;
                    boolean pipeline=have+pending<=Math.ceil((2*travel+progress)/period)+ledger.risk;
                    if(!late&&!pipeline){
                        if(have==0)supply.check(new Need(key,0,space,period,core,0),0,false);
                        continue;
                    }
                    if(!late)covered=have+pending;
                }
                float slack=covered*period-progress-2*travel-ledger.risk*period-delay;
                if(space<=0&&slack>period)continue;
                needs.add(new Need(key,covered,have+space-covered,period,core,slack));
            }
        }
        lines.plan(team,linked,jobs,recovery,building);
        for(var t:jobs.values()){
            if(!t.picked)stock.merge(t.item,t.carried-t.load,Integer::sum);
            // In-flight destinations cannot be incidental stops, but may receive a timed follow-up.
            for(var stop:t.stops)reserved.add(stop.key());
        }
        needs.sort(Comparator.comparingInt((Need n)->n.target().block instanceof mindustry.world.blocks.defense.OverdriveProjector?0:1)
            .thenComparingDouble(Need::slack));
        if(needs.isEmpty()){supply.finish(now);return;}
        List<Unit> free=new ArrayList<>();
        for(Unit u:team.data().units){
            if(recovery.held(u)||jobs.containsKey(u)||rest.containsKey(u)||u.stack.amount!=0||u.itemCapacity()<=0)continue;
            if(CourierFleet.limit(u.type,team.data().countType(u.type),building)==0)continue;
            if(!CourierFleet.idle(u,team)||player.unit()==u){rest.put(u,now+600);continue;}
            if(lines.owns(u)){
                if(counts.getOrDefault(u.type,0)>=CourierFleet.limit(u.type,team.data().countType(u.type),building))continue;
                var item=lines.item(u);var trip=lines.next(u,stock.get(item));
                if(trip!=null){
                    trip.ready=cooldown.getOrDefault(u,0d);depot.release(u);jobs.put(u,trip);counts.merge(u.type,1,Integer::sum);
                    stock.merge(item,-trip.load,Integer::sum);
                }
                continue;
            }
            free.add(u);
        }
        // Do not let incidental stops take a slot assigned to a scheduled circuit.
        for(Need n:needs)if(lines.covers(n.key()))reserved.add(n.key());
        for(Need n:needs){
            var ledger=supply.ledger(n.key());
            boolean inbound=!ledger.arrivals.isEmpty();
            float leg=flight(n.core(),n.target(),UnitTypes.flare.speed);
            boolean longHaul=relay(n.target(),n.item(),n.period(),leg);
            if(lines.covers(n.key())){
                supply.check(n,stock.get(n.item()),false);
                if(!ledger.blocked&&ledger.arrivals.size()<2&&!free.isEmpty())rescue(n,ledger,free,building,now);
                continue;
            }
            if(!n.due()||ledger.blocked||reserved.contains(n.key())&&!inbound)continue;
            int available=stock.get(n.item());
            if(!longHaul&&inbound&&n.stock()>n.target().items.get(n.item())&&n.slack()>0)continue;
            if(!longHaul&&inbound&&n.stock()==0&&ledger.first()<=leg+delay){
                supply.check(n,available,false);continue;
            }
            if(available<=0||free.isEmpty())supply.check(n,available,free.isEmpty());
            if(available<=0){shortages++;continue;}
            if(free.isEmpty()){waiting++;continue;}
            if(!longHaul&&ledger.risk==0&&!inbound&&!dispatch(n,jobs.values(),now,forecast)){waiting++;continue;}
            int volume=n.space();
            for(Need m:needs)if(m!=n&&m.item()==n.item()&&m.core()==n.core()&&!reserved.contains(m.key())
                &&m.target().within(n.target(),Math.max(200,n.target().dst(n.core()))))volume+=m.space();
            Unit best=null;float cost=Float.MAX_VALUE;
            for(Unit u:free){
                if(counts.getOrDefault(u.type,0)>=CourierFleet.limit(u.type,team.data().countType(u.type),building)||u.maxAccepted(n.item())<=0)continue;
                float eta=u.dst(n.core())/Math.max(.1f,u.speed())+flight(n.core(),n.target(),u.speed());
                float score=eta>n.deadline()?2000000+eta:CourierFleet.cost(u,n.core(),Math.min(volume,available));
                if(score<cost){cost=score;best=u;}
            }
            supply.check(n,available,best==null);
            if(best==null){waiting++;continue;}
            float eta=best.dst(n.core())/Math.max(.1f,best.speed())+flight(n.core(),n.target(),best.speed());
            Trip trip;
            if(longHaul){
                float until=n.slack()+2*leg+2*n.period();
                float buffer=(2+Math.min(ledger.risk,2))*n.period();
                if(until>eta+buffer+30)continue;
                trip=new Trip(best,n);trip.relay=true;
                trip.load=Math.min(available,Math.min(best.maxAccepted(n.item()),n.target().getMaximumAccepted(n.item())));
                trip.stops.add(new Stop(n.key(),trip.load));reserved.add(n.key());
                trip.ready=now+Math.max(0,until-buffer-flight(n.core(),n.target(),best.speed()));
            }else{
                if(inbound&&ledger.arrivals.size()>=2)continue; // one rescue in addition to the regular run
                if(inbound&&n.stock()<=n.target().items.get(n.item())&&eta+delay>=ledger.first())continue;
                if(inbound&&n.stock()>0&&eta+n.period()*(1+ledger.risk)<n.deadline())continue;
                trip=route(best,n,needs,available,reserved);
            }
            if(trip.load==0)continue;
            trip.ready=Math.max(trip.ready,cooldown.getOrDefault(best,0d));
            depot.release(best);free.remove(best);jobs.put(best,trip);counts.merge(best.type,1,Integer::sum);
            stock.put(n.item(),available-trip.load);
        }
        supply.finish(now);
    }
    // A fixed route is a forecast, not a guarantee. Send a separate run if a delayed
    // carrier will use up the remaining safety margin. Do not chase an earlier delivery.
    private void rescue(Need n,CourierSupply.Ledger ledger,List<Unit> free,boolean building,double now){
        Building b=n.target();Item item=n.item();int have=b.items.get(item);
        if(have>=b.getMaximumAccepted(item)||stock.get(item)<=0)return;
        float progress=b instanceof mindustry.world.blocks.defense.OverdriveProjector.OverdriveBuild o?
            o.useProgress/Math.max(.01f,b.timeScale()):n.period();
        float left=have*n.period()-progress;
        float margin=n.period()*(1+Math.min(ledger.risk,2)*.5f);
        if(ledger.first()+margin<left)return;
        for(var t:jobs.values())if(!t.line&&t.item==item)for(var stop:t.stops)if(stop.key().equals(n.key()))return;
        Unit best=null;float fastest=Float.POSITIVE_INFINITY;
        for(Unit u:free){
            if(counts.getOrDefault(u.type,0)>=CourierFleet.limit(u.type,team.data().countType(u.type),building)||u.maxAccepted(item)<=0)continue;
            float speed=Math.max(.1f,u.speed());
            float eta=Math.max((float)(cooldown.getOrDefault(u,0d)-now),u.dst(n.core())/speed)+flight(n.core(),b,speed);
            if(eta<fastest){best=u;fastest=eta;}
        }
        if(best==null||fastest+delay>=ledger.first()||left>fastest+margin)return;
        var trip=new Trip(best,n);trip.relay=true;
        trip.load=Math.min(stock.get(item),Math.min(best.maxAccepted(item),b.getMaximumAccepted(item)));
        trip.stops.add(new Stop(n.key(),trip.load));trip.ready=cooldown.getOrDefault(best,0d);
        depot.release(best);free.remove(best);jobs.put(best,trip);counts.merge(best.type,1,Integer::sum);
        stock.merge(item,-trip.load,Integer::sum);
    }
    static boolean reached(Unit u,Building b){return u.within(b,logicItemTransferRange+b.block.size*tilesize/2f);}
    static int pickup(Unit u,Building b,Item item,int wanted){
        if(!validCore(b,u.team)||!reached(u,b)||u.stack.amount!=0)return 0;
        int count=Math.min(wanted,Math.min(supply(b,item),u.maxAccepted(item)));
        if(count<=0)return 0;
        Call.takeItems(b,item,count,u);return u.stack.amount;
    }
    static int deliver(Unit u,Building b,Item item,int wanted){
        if(u.stack.item!=item||u.stack.amount<=0||b.team!=u.team||!b.isValid()||b.items==null||!b.allowDeposit()||!reached(u,b))return 0;
        int count=Math.min(u.stack.amount,wanted);
        if(b instanceof CoreBuild core)count=Math.min(count,core.storageCapacity-core.items.get(item));
        if(count<=0)return 0;
        count=Math.min(count,b.acceptStack(item,count,u));if(count<=0)return 0;
        Call.transferItemTo(u,item,count,u.x,u.y,b);return count;
    }
    private boolean valid(Stop s){
        var b=s.key().target();return linked.contains(b)&&b.team==team&&CourierGoods.enabled(b,s.key().item());
    }
    // true releases the unit. Unload surplus only into an accepting core, never discard cargo.
    private boolean step(Trip t,double now){
        Unit u=t.unit;
        while(!t.stops.isEmpty()&&!valid(t.stops.peek()))t.stops.remove();
        if(!t.picked&&(t.stops.isEmpty()||!validCore(t.core,team))){
            if(t.carried==0)return true;
            t.line=false;t.picked=true;t.load=t.carried;t.carried=0;t.stops.clear();
        }
        boolean back=t.stops.isEmpty();
        Building b=!t.picked?t.core:back?u.closestCore():t.stops.peek().key().target();
        if(b==null)return true;
        t.awaitingRoom=false;
        t.blocked=false;
        if(!reached(u,b)||air.danger(u)){
            t.blocked=!air.steer(u,b,logicItemTransferRange+b.block.size*tilesize/2f);
            return false;
        }
        if(now<t.ready){u.approach(arc.math.geom.Vec2.ZERO);return false;}
        if(!back){
            refreshLinks();
            t.stops.removeIf(s->!valid(s));
            if(t.stops.isEmpty())return !t.picked&&t.carried==0;
        }
        if(!t.picked){
            int wanted=0;
            for(var s:t.stops){
                var dst=s.key().target();int space=dst.getMaximumAccepted(t.item)-dst.items.get(t.item);
                int transit=dst.efficiency>0?(int)(Math.max(0,flight(b,dst,u.speed())-30)/CourierGoods.period(dst,t.item)):0;
                wanted+=Math.max(0,Math.min(s.amount(),space+transit));
            }
            if(t.line){
                int extra=Math.min(t.load-u.stack.amount,Math.min(supply(b,t.item),u.maxAccepted(t.item)));
                if(extra>0)Call.takeItems(b,t.item,extra,u);
                t.load=u.stack.amount;t.carried=0;
            }else{
                if(t.relay&&t.stops.peek().key().target().efficiency>0)wanted=t.load;
                t.load=pickup(u,b,t.item,wanted);
            }
            if(t.load==0)return true;
            t.picked=true;t.ready=now+delay;return false;
        }
        if(!back&&t.stops.peek().key().target()!=b)return false;
        int sent=deliver(u,b,t.item,back?t.load:t.stops.peek().amount());
        if(sent>0){t.ready=now+delay;t.load-=sent;}
        if(back&&t.load>0){
            // A full core may incinerate overflow. Wait away from it with the original cargo.
            t.awaitingRoom=true;t.ready=now+delay;
        }else if(!back){
            // Release the reservation even on refusal: a conveyor may have filled the slot.
            // The next scan rechecks actual need. Surplus follows the return path.
            t.stops.remove();
        }
        return t.load<=0;
    }
    String summary(){return supply.summary(clock);}
    String status(){
        if(!Multiplayer.authority())return Lang.t("联机配送由房主管理","The host manages deliveries");
        if(!Multiplayer.dispatch())return Lang.t("联机配送已关闭","Multiplayer deliveries are off");
        if(!local())return Lang.t("请进入允许逻辑控制单位的地图","Requires a map with logic unit control");
        if(failed)return Lang.t("派单已因错误停止","Dispatch stopped after an error");
        if(!Core.settings.getBool(enabled,false))return Lang.t("已停止派单","Dispatch off");
        return Lang.t("接入建筑 ","Linked ")+linked.size()+Lang.t("　配送中 ","   Flying ")+active()+Lang.t("　待派 ","   Waiting ")+waiting+Lang.t("　缺货 ","   Out of stock ")+shortages
            +(recovery.size()==0?"":Lang.t("　待恢复 ","   Interrupted ")+recovery.size())+supply.report(clock);
    }
}
