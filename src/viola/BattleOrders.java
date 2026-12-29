package viola;

import arc.math.geom.Position;
import arc.math.geom.Vec2;
import arc.struct.Seq;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import mindustry.ai.UnitCommand;
import mindustry.ai.UnitStance;
import mindustry.ai.types.CommandAI;
import mindustry.game.Team;
import mindustry.gen.Groups;
import mindustry.gen.Player;
import mindustry.gen.Unit;
import mindustry.net.Administration.PlayerAction;
import mindustry.net.NetConnection;
import static mindustry.Vars.*;

/** Admit only a move/attack witnessed in this world. Selection alone is never an order. */
final class BattleOrders {
    private record Owner(Player issuer,int playerId,NetConnection connection) {
        Owner(Player issuer){
            this(issuer,issuer.id,issuer==player?null:issuer.con);
        }
        boolean live(Team team){
            if(issuer.id!=playerId||issuer.team()!=team)return false;
            if(issuer==player)return connection==null;
            return connection!=null&&issuer.con==connection&&connection.player==issuer&&issuer.isAdded()&&
                !connection.kicked&&!connection.hasDisconnected;
        }
    }
    private record Pending(int id,CommandAI ai,String stamp,int queued,Owner issuer){}
    private record Step(Position target,Owner owner){}

    // Null ownership means no assistance for this particular leg. Keep the other
    // legs, including ones behind an unassisted target, until native AI takes them.
    private static final class Order {
        final int id;
        final CommandAI ai;
        final boolean online;
        String stamp;
        Owner owner;
        Position goal;
        ArrayList<Step> queue;

        Order(Unit u,Pending p,Owner owner){
            id=u.id;ai=p.ai;stamp=u.lastCommanded;online=p.queued>=0;
            this.owner=owner;goal=target();
        }
        Position target(){return ai.attackTarget!=null?ai.attackTarget:ai.targetPos;}
        boolean matches(Unit u,Team team){
            return u.id==id&&u.isValid()&&u.team==team&&u.controller()==ai&&u!=player.unit()&&stamp==u.lastCommanded;
        }
        void append(Pending p){
            if(queue==null)queue=new ArrayList<>();
            // A newly observed queue may already have unowned waypoints.
            for(int i=queue.size();i<ai.commandQueue.size;i++)
                queue.add(new Step(ai.commandQueue.get(i),i<p.queued?null:p.issuer));
        }
        void advance(){
            if(!online)return;
            Position next=target();
            if(next!=goal)owner=null;
            if(queue!=null&&queue.size()!=ai.commandQueue.size){
                // updateUnit drops dead attacks anywhere in the queue. finishPath
                // removes the head, copying positions but reusing attack entities.
                int j=0;
                for(int i=0;i<queue.size();){
                    Step step=queue.get(i);
                    if(j<ai.commandQueue.size&&step.target==ai.commandQueue.get(j)){i++;j++;continue;}
                    queue.remove(i);
                    if(step.target==next||next!=goal&&next instanceof Vec2&&next.equals(step.target))
                        owner=step.owner;
                }
                if(queue.isEmpty())queue=null;
            }
            goal=next;
        }
        boolean retain(Team team,Player left){
            if(owner!=null&&(owner.issuer==left||!owner.live(team)))owner=null;
            boolean keep=owner!=null;
            if(queue!=null)for(int i=0;i<queue.size();i++){
                Step step=queue.get(i);
                if(step.owner==null)continue;
                if(step.owner.issuer==left||!step.owner.live(team))queue.set(i,new Step(step.target,null));
                else keep=true;
            }
            return keep;
        }
    }
    private final IdentityHashMap<Unit,Pending> pending=new IdentityHashMap<>();
    private final IdentityHashMap<Unit,Order> active=new IdentityHashMap<>();
    private final Seq<Unit> moving=new Seq<>(Unit.class);
    private Player sender;
    private int[] ids;

    static boolean allowed(boolean playing,boolean enabled,boolean editor,boolean ended){
        return playing&&enabled&&!editor&&!ended;
    }
    void reset(){sender=null;ids=null;pending.clear();active.clear();moving.clear();}
    void leave(Player p){
        if(sender==p){sender=null;ids=null;}
        if(player==null){reset();return;}
        finish(player.team());
        active.values().removeIf(order->!order.retain(player.team(),p));
    }
    void release(Unit u){pending.remove(u);active.remove(u);}

    // The host and remote RPCs both pass through allowAction. The action is pooled.
    // A later filter can still veto this batch, and stance changes use the same action
    // type. Only the subsequent synchronous position/attack trigger consumes it.
    void capture(PlayerAction action){
        finish(player.team()); // seal the preceding batch before another write in the same tick
        sender=action.player;
        ids=action.unitIDs;
    }
    void beginServer(int mode){
        Player issuer=sender;
        int[] batch=ids;
        sender=null;ids=null;
        if(issuer==null||batch==null||issuer.team()!=player.team())return;
        Owner owner=mode==Multiplayer.team||mode==Multiplayer.host&&issuer==player?new Owner(issuer):null;
        for(int id:batch){
            Unit u=Groups.unit.getByID(id);
            if(u==null||u.team!=issuer.team()||!(u.controller() instanceof CommandAI ai))continue;
            Order prior=active.get(u);
            if(prior!=null){
                if(prior.matches(u,u.team))prior.advance();
                else active.remove(u);
            }
            if(owner!=null||prior!=null)
                pending.put(u,new Pending(u.id,ai,u.lastCommanded,ai.commandQueue.size,owner));
        }
    }

    // Offline there is no Administration callback. Keep the local input handshake.
    void begin(Seq<Unit> selection,Team team){
        Owner owner=new Owner(player);
        for(int i=0;i<selection.size;i++){
            Unit u=selection.get(i);
            if(u!=null&&u.team==team&&u.controller() instanceof CommandAI ai&&!pending.containsKey(u))
                pending.put(u,new Pending(u.id,ai,u.lastCommanded,-1,owner));
        }
    }
    // lastCommanded is only a write stamp (reference identity), never a player lookup.
    private void finish(Team team){
        if(!pending.isEmpty()){
            pending.forEach((u,p)->{
                if(u.id!=p.id||!u.isValid()||u.team!=team||u.controller()!=p.ai||u==player.unit()||
                    p.stamp==u.lastCommanded)return;
                int size=p.ai.commandQueue.size;
                if(p.queued<0||size==0){
                    // Offline, a replacement, or a queued click on an idle unit.
                    if(p.issuer==null)active.remove(u);
                    else active.put(u,new Order(u,p,p.issuer));
                }else{
                    // Even duplicate and over-capacity clicks write lastCommanded.
                    // Only a native queue increase can give the sender a new leg.
                    Order order=active.get(u);
                    if(order!=null)order.stamp=u.lastCommanded;
                    if(size>p.queued){
                        if(order==null)active.put(u,order=new Order(u,p,null));
                        order.append(p);
                    }
                }
            });
            pending.clear();
        }
    }
    void prune(Team team){
        sender=null;ids=null;
        finish(team);
        moving.clear();
        for(var it=active.entrySet().iterator();it.hasNext();){
            var e=it.next();Unit u=e.getKey();Order m=e.getValue();CommandAI ai=m.ai;
            if(!m.matches(u,team)||ai.currentCommand()!=UnitCommand.moveCommand||
                ai.targetPos==null&&ai.attackTarget==null||ai.hasStance(UnitStance.ram)||ai.hasStance(UnitStance.patrol)||
                ai.hasStance(UnitStance.holdPosition)){it.remove();continue;}
            m.advance();
            if(!m.retain(team,null))it.remove();
            else if(m.owner!=null)moving.add(u);
        }
    }
    Seq<Unit> current(Team team){
        prune(team);
        // IdentityHashMap order changes across launches. Offer the first path
        // searches to small units that can clear a congested entrance quickly.
        moving.sort((a,b)->{
            int size=Float.compare(a.hitSize,b.hitSize);
            return size==0?Integer.compare(a.id,b.id):size;
        });
        return moving;
    }
}
