package viola;

import arc.Core;
import arc.mock.MockGraphics;
import java.util.concurrent.Executors;
import mindustry.async.PhysicsProcess;
import mindustry.gen.UnitEntity;
import mindustry.net.Net;
import static mindustry.Vars.*;
import static viola.Checks.*;

/** Run the real physics engine, with a barrier between simulation and movement. */
final class PhysicsChecks {
    static final class Flyer extends UnitEntity {
        Flyer(float x){this.x=x;y=40;hitSize=10;type=mindustry.content.UnitTypes.flare;}
        public boolean isLocal(){return false;}
        public boolean isAdded(){return true;}
        public int collisionLayer(){return PhysicsProcess.layerFlying;}
        public float mass(){return 100;}
        public void move(float dx,float dy){x+=dx;y+=dy;}
    }
    static float displacement(boolean enabled,boolean current) throws Exception {
        Core.settings.put(PhysicsFix.key,enabled);
        var p=new PhysicsProcess();p.init();p.add(new Flyer(40));
        p.reset();p.init();
        if(current)p.add(new Flyer(40));
        var target=new Flyer(45);p.add(target);
        PhysicsFix.cleanup(p);
        for(int i=0;i<2;i++){
            p.begin();mainExecutor.submit(()->{}).get();
        }
        return target.x-45;
    }
    static void run(){
        var executor=mainExecutor;var graphics=Core.graphics;var network=net;
        mainExecutor=Executors.newSingleThreadExecutor();
        try{
            Core.graphics=new MockGraphics();net=new Net(null);
            float before=displacement(false,false),after=displacement(true,false),live=displacement(true,true);
            System.out.println("Cross-map dx: off="+before+", on="+after+", live="+live);
            check(before>0,"reproduce stale collision when disabled");
            close(after,0,"no ghost collision");
            check(live>0,"keep current collisions");
        }catch(Exception e){throw new AssertionError(e);}
        finally{
            mainExecutor.shutdownNow();mainExecutor=executor;Core.graphics=graphics;net=network;
            Core.settings.remove(PhysicsFix.key);
        }
    }
}
