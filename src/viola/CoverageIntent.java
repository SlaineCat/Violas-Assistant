package viola;

import arc.struct.FloatSeq;
import arc.struct.Queue;
import arc.struct.Seq;
import java.util.IdentityHashMap;
import mindustry.ai.UnitCommand;
import mindustry.ai.types.CommandAI;
import mindustry.content.Blocks;
import mindustry.entities.Units;
import mindustry.entities.units.BuildPlan;
import mindustry.game.Team;
import mindustry.gen.BlockUnitc;
import mindustry.gen.Building;
import mindustry.gen.Payloadc;
import mindustry.gen.Unit;
import mindustry.type.Category;
import mindustry.world.Block;
import mindustry.world.blocks.defense.OverdriveProjector;
import mindustry.world.blocks.defense.turrets.BaseTurret;
import mindustry.world.blocks.power.PowerNode;
import viola.CoverageTabs.Page;
import static mindustry.Vars.indexer;
import static mindustry.Vars.tilesize;

/** Automatic pages follow construction gestures. Combat context only affects manual opening. */
final class CoverageIntent {
    enum Action { KEEP, SPEED, REPAIR, CLOSE }
    private boolean manual;
    private Page autoPage;
    private Block last;
    private BuildPlan schematic;
    private int heldSize;
    private boolean holdingSpeed;
    private Queue<BuildPlan> queue;
    private final Seq<BuildPlan> previous=new Seq<>();
    private final IdentityHashMap<BuildPlan,Boolean> known=new IdentityHashMap<>();
    private final Batch held=new Batch(),added=new Batch();
    private final Seq<BuildPlan> recent=new Seq<>();
    private float aimX=Float.NaN,aimY,reach;
    private static final long commandGraceMillis=3000;
    private static final float nearby=30*tilesize;
    private Team commandTeam;
    private long lastCommand;
    private boolean directAttack;
    private final FloatSeq destinations=new FloatSeq();

    private static boolean combat(Unit u,Team own){
        return u!=null&&u.team==own&&u.isValid()&&u.type!=null&&u.type.isEnemy&&!u.spawnedByCore
            &&u.type.defaultCommand==UnitCommand.moveCommand&&!(u instanceof BlockUnitc)
            &&!u.mining()&&!u.activelyBuilding()&&!u.hasItem()&&!(u instanceof Payloadc carrier&&carrier.hasPayload())
            &&BattleFireDamage.reach(u,false)>0;
    }

    // Watch the local selection only. Native command triggers also fire for other players.
    void command(Team own,boolean commanding,Seq<Unit> selected,long now){
        if(own!=commandTeam||now<lastCommand||now-lastCommand>commandGraceMillis)commandTeam=null;
        if(!commanding||selected.isEmpty())return;
        commandTeam=null;destinations.clear();
        for(int i=0;i<selected.size;i++){
            Unit u=selected.get(i);
            if(u==null||!(u.controller() instanceof CommandAI ai)||ai.currentCommand()!=UnitCommand.moveCommand)continue;
            boolean attack=ai.attackTarget!=null||u.isShooting||u.hasTarget;
            if(!attack&&ai.targetPos==null)continue;
            if(!combat(u,own))continue;
            commandTeam=own;lastCommand=now;directAttack=attack;
            if(attack)return;
            // CommandAI mutates targetPos. Snapshot coordinates and collapse consecutive shared orders.
            var p=ai.targetPos;
            int n=destinations.size;
            if(n==0||destinations.get(n-2)!=p.x||destinations.get(n-1)!=p.y)destinations.add(p.x,p.y);
        }
    }

    // closestTarget filters fogged units and undiscovered buildings on both clients.
    // Use the native spatial queries directly, without changing visibility or targeting.
    private static boolean enemies(Team own,float x,float y,float radius){
        boolean[] found={false};
        Units.nearbyEnemies(own,x,y,radius,u->{
            if(u.team!=Team.derelict&&u.isValid())found[0]=true;
        });
        if(!found[0])indexer.allBuildings(x,y,radius,b->{
            if(b.team!=own&&b.team!=Team.derelict&&b.isValid())found[0]=true;
        });
        return found[0];
    }

    Page opening(CoverageTabs tabs,Block block,Seq<BuildPlan> plans,Team own,Building hover,Unit controlled){
        Page construction=tabs.construction(block,plans);
        if(construction!=null)return construction;
        if(hover!=null&&hover.block instanceof BaseTurret&&hover.team!=own&&hover.team!=Team.derelict&&hover.isValid())
            return Page.TURRETS;
        if(commandTeam==own){
            if(directAttack)return Page.TURRETS;
            for(int i=0;i<destinations.size;i+=2){
                if(enemies(own,destinations.get(i),destinations.get(i+1),nearby))return Page.TURRETS;
            }
        }
        if(combat(controlled,own)&&enemies(own,controlled.x,controlled.y,Math.max(nearby,controlled.range()+10*tilesize)))
            return Page.TURRETS;
        return tabs.first();
    }

    void opened(Page page,boolean byHand){
        manual=byHand;autoPage=manual?null:page;
        if(autoPage!=Page.SPEED)clearSites();
    }
    private void clearSites(){recent.clear();aimX=Float.NaN;}
    void close(){
        // Keep the selection and queue baseline: closing must consume the current gesture.
        manual=false;autoPage=null;clearSites();
    }
    void reset(){
        commandTeam=null;destinations.clear();
        close();last=null;schematic=null;heldSize=0;holdingSpeed=false;queue=null;previous.clear();held.clear();added.clear();
    }
    // Only the held block owns automatic repair, not the construction queue. Null means deselected.
    boolean leaveRepair(Block current){return autoPage==Page.REPAIR&&CoverageMode.kind(current)!=2;}

    private static final class Batch {
        final Seq<BuildPlan> speed=new Seq<>();
        int other;
        boolean any,near;
        void clear(){speed.clear();other=0;any=near=false;}
        void add(BuildPlan p){
            Block b=p.block;
            if(p.breaking||b==null)return;
            any=true;
            if(b instanceof OverdriveProjector)speed.add(p);
            else if(b.category!=Category.distribution&&!(b instanceof PowerNode)&&b!=Blocks.unloader
                &&b!=Blocks.microProcessor&&b!=Blocks.battery&&b!=Blocks.batteryLarge)other++;
        }
        boolean focused(){return speed.size>other;}
    }

    // DesktopInput moves the preview in place and enqueues copies. Ignore queue rotations,
    // completed plans and the pre-existing queue when taking control of a different unit.
    private void changes(Queue<BuildPlan> plans){
        added.clear();
        if(queue==plans&&previous.size==plans.size){
            int i=0;
            while(i<plans.size&&previous.get(i)==plans.get(i))i++;
            if(i==plans.size)return;
        }
        if(queue==plans)for(var p:previous)known.put(p,true);
        previous.clear();
        for(int i=0;i<plans.size;i++){
            var p=plans.get(i);previous.add(p);
            if(queue!=plans||known.containsKey(p)||p.breaking||p.block==null)continue;
            added.add(p);
            if(autoPage==Page.SPEED&&!added.near)added.near=near(p);
        }
        known.clear();queue=plans;
    }
    // Leave a twelve-tile margin beyond maximum coverage for supply and power links.
    private static float reach(OverdriveProjector b){return b.range+b.phaseRangeBoost+12*tilesize;}
    private boolean near(BuildPlan p){
        float x=p.drawx(),y=p.drawy();
        if(Math.hypot(x-aimX,y-aimY)<=reach)return true;
        for(int i=0;i<recent.size;i++){
            var q=recent.get(i);
            if(q.block instanceof OverdriveProjector b&&Math.hypot(x-q.drawx(),y-q.drawy())<=reach(b))return true;
        }
        return false;
    }

    Action observe(Block block,Seq<BuildPlan> selection,Queue<BuildPlan> plans,float x,float y,boolean automatic){
        boolean changed=last!=block,wasHolding=holdingSpeed;
        last=block;
        BuildPlan first=selection.isEmpty()?null:selection.first();
        boolean fresh=first!=schematic;
        if(fresh||heldSize!=selection.size){
            schematic=first;heldSize=selection.size;held.clear();
            for(var p:selection)held.add(p);
        }
        holdingSpeed=block instanceof OverdriveProjector||held.focused();
        changes(plans);
        if(manual)return Action.KEEP;
        if(automatic&&changed&&CoverageMode.kind(block)==2)return Action.REPAIR;
        boolean start=changed&&block instanceof OverdriveProjector||fresh&&held.focused();
        // A paste/placement on release is still part of the dismissed selection.
        boolean placed=added.focused()&&!holdingSpeed&&!wasHolding;
        if((automatic&&(start||placed))||autoPage==Page.SPEED){
            if(added.focused()){
                aimX=Float.NaN;
                for(var p:added.speed){
                    if(recent.size==8)recent.remove(0);
                    recent.add(p);
                }
            }else if(holdingSpeed&&recent.isEmpty()){
                // A held preview is only a fallback. Once placed, looking elsewhere must
                // not move the work site to the next project before switching blocks.
                if(held.focused()){
                    var p=held.speed.first();aimX=p.drawx();aimY=p.drawy();reach=reach((OverdriveProjector)p.block);
                }else if(!Float.isNaN(x)){
                    aimX=x;aimY=y;reach=reach((OverdriveProjector)block);
                }
            }
            if(autoPage!=Page.SPEED)return Action.SPEED;
            boolean located=!recent.isEmpty()||!Float.isNaN(aimX);
            if(located&&!holdingSpeed&&added.any&&!added.focused()&&!added.near)return Action.CLOSE;
        }
        return leaveRepair(block)?Action.CLOSE:Action.KEEP;
    }
}
