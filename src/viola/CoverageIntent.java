package viola;

import arc.struct.Queue;
import arc.struct.Seq;
import java.util.IdentityHashMap;
import mindustry.content.Blocks;
import mindustry.entities.units.BuildPlan;
import mindustry.type.Category;
import mindustry.world.Block;
import mindustry.world.blocks.defense.OverdriveProjector;
import mindustry.world.blocks.power.PowerNode;
import viola.CoverageTabs.Page;
import static mindustry.Vars.tilesize;

/** Follow local construction gestures, never elapsed time, camera motion or queue execution. */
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
        close();last=null;schematic=null;heldSize=0;holdingSpeed=false;queue=null;previous.clear();held.clear();added.clear();
    }
    boolean leaveRepair(Block current){return autoPage==Page.REPAIR&&current!=null&&CoverageMode.kind(current)!=2;}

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
