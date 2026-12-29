package viola;

import mindustry.ai.types.LogicAI;
import mindustry.gen.*;
import mindustry.type.Item;
import java.util.*;
import static mindustry.Vars.*;

/** Time is in simulation ticks. Single-item trips; a dispatch round assigns each material once. */
final class CourierPlan {
    static final float delay=LogicAI.transferDelay;
    record Key(Building target,Item item){}
    record Need(Key key,int stock,int space,float period,Building core,float slack){
        Building target(){return key.target;}
        Item item(){return key.item;}
        float deadline(){return Math.max(0,stock-1)*period;}
        boolean due(){return space>=stock||slack<=2*period;}
    }
    record Stop(Key key,int amount){}
    static final class Trip {
        final Unit unit;
        final int id;
        // Both desktop versions assign a fresh coloredName() on explicit move, mode or stance
        // commands (including Stop). Selection alone never writes this transient marker.
        String commandStamp;
        mindustry.entities.units.UnitController controller;
        final double acceptedFlag;
        final Building core;
        final Item item;
        final ArrayDeque<Stop> stops=new ArrayDeque<>();
        int load,carried;
        boolean picked,paused,awaitingRoom,relay;
        double ready;
        boolean blocked,line;
        Trip(Unit unit,Need seed){
            this(unit,seed.core,seed.item());
        }
        Trip(Unit unit,Building core,Item item){
            this.unit=unit;id=unit.id;commandStamp=unit.lastCommanded;controller=unit.controller();
            acceptedFlag=unit.flag;this.core=core;this.item=item;
        }
        // A pilot can board and leave between updates without writing lastCommanded.
        boolean interrupted(){return unit.controller()!=controller||unit.lastCommanded!=commandStamp;}
        float remaining(double now,Building nextCore){
            float speed=Math.max(.1f,unit.speed());
            float eta=Math.max(0,(float)(ready-now));
            Building last=null;
            if(!picked){eta=Math.max(eta,unit.dst(core)/speed);last=core;}
            for(var stop:stops){
                var b=stop.key.target;
                eta=last==null?Math.max(eta,unit.dst(b)/speed):eta+Math.max(delay,last.dst(b)/speed);
                last=b;
            }
            return last==null?Math.max(eta,unit.dst(nextCore)/speed):eta+Math.max(delay,last.dst(nextCore)/speed);
        }
    }
    static float flight(Building core,Building b,float speed){
        float base=Math.max(delay,Math.max(0,core.dst(b)-2*logicItemTransferRange)/Math.max(.1f,speed))+12;
        // Include extra time for crossing traffic when the live unit index is populated.
        var tree=core.team.data().unitTree;
        return tree!=null&&tree.totalObjects>1?base*1.08f:base;
    }
    // Prefer reusing a working courier when its next delivery can beat the stock-out deadline.
    static boolean dispatch(Need n,Collection<Trip> busy,double now,Map<Trip,Float> forecast){
        if(!n.due())return false;
        Trip best=null;float soonest=n.deadline(),cycle=0;
        for(Trip t:busy){
            if(t.paused||t.awaitingRoom)continue;
            float travel=flight(n.core,n.target(),t.unit.speed());
            float eta=t.remaining(now,n.core)+forecast.getOrDefault(t,0f)+travel+30;
            if(eta+n.period<soonest){best=t;soonest=eta;cycle=travel*2;}
        }
        // Charge this projected trip once. Otherwise one busy aircraft could be counted as
        // available to every station with the same deadline, even when demand exceeds capacity.
        if(best!=null)forecast.merge(best,cycle,Float::sum);
        return best==null;
    }
    static Trip route(Unit unit,Need seed,List<Need> needs,int available,Set<Key> reserved){
        Trip trip=new Trip(unit,seed);
        int left=Math.min(available,unit.maxAccepted(seed.item()));
        Need current=seed;
        float speed=Math.max(.1f,unit.speed());
        float elapsed=unit.dst(seed.core)/speed+Math.max(delay,seed.core.dst(seed.target())/speed)+20;
        while(left>0&&current!=null){
            Building from=current.target();
            reserved.add(current.key);
            Need next=null;float best=Float.MAX_VALUE;
            // Extra distance of visiting this stop before returning versus a separate round trip.
            for(Need n:needs){
                if(n.item()!=seed.item()||n.core!=seed.core||reserved.contains(n.key)||n.space<2)continue;
                float hop=Math.max(delay,from.dst(n.target())/speed);
                if(n.stock>0&&elapsed+hop+n.period>n.deadline())continue;
                float back=flight(seed.core,n.target(),speed),home=flight(seed.core,from,speed);
                float extra=hop+back-home;
                if(extra>1.55f*back||hop>Math.max(2*delay,home+30))continue;
                float cost=hop+.3f*extra+Math.min(3*delay,n.deadline()*.2f);
                if(cost<best){best=cost;next=n;}
            }
            int beforeArrival=(int)(Math.max(0,elapsed-60)/current.period);
            int amount=Math.min(left,Math.min(current.stock+current.space,current.space+beforeArrival));
            if(amount<=0)break;
            // Share the first small payload between nearby empty stations, then top up in batches.
            if(next!=null){
                elapsed+=Math.max(delay,from.dst(next.target())/speed)+12;
                int minimum=Math.max(3,(int)Math.ceil(2*flight(seed.core,next.target(),speed)/next.period));
                if(next.stock<=1&&current.stock<=1&&left>=6&&amount==left&&left/2>=minimum)
                    amount=left/2;
                // Do not lock out another aircraft just to bring a distant station one or two items.
                if(left-amount<minimum)next=null;
            }
            trip.stops.add(new Stop(current.key,amount));trip.load+=amount;left-=amount;
            current=next;
        }
        return trip;
    }
}
