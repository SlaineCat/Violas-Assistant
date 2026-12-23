package viola;

import arc.Core;
import arc.Events;
import arc.struct.Seq;
import arc.util.Log;
import java.util.IdentityHashMap;
import mindustry.Vars;
import mindustry.async.PhysicsProcess;
import mindustry.game.EventType.*;

final class PhysicsFix {
    static final String key="va-physics-fix";
    private static boolean unsupported;

    static void install(){
        // Register after AsyncCore: reset() or init() has dropped the old refs by now.
        Events.on(ResetEvent.class,e->cleanup(Vars.unitPhysics));
        Events.on(WorldLoadEvent.class,e->cleanup(Vars.unitPhysics));
    }
    static void cleanup(PhysicsProcess process){
        if(process==null||unsupported||!Core.settings.getBool(key,true))return;
        try{
            // 160.8 adds the same PhysicRef to both lists. Never discard a new registration.
            var pending=queue(process,"pendingAdds");
            if(pending.isEmpty())return;
            var refs=queue(process,"refs");
            if(refs.isEmpty()){pending.clear();return;}
            var active=new IdentityHashMap<Object,Boolean>();
            for(int i=0;i<refs.size;i++)active.put(refs.get(i),true);
            pending.removeAll(ref->!active.containsKey(ref));
        }catch(ReflectiveOperationException|RuntimeException e){
            unsupported=true;
            Log.err("Viola: incompatible physics queues; cleanup disabled",e);
        }
    }
    private static Seq<?> queue(PhysicsProcess process,String name) throws ReflectiveOperationException {
        var field=PhysicsProcess.class.getDeclaredField(name);
        field.setAccessible(true);
        return (Seq<?>)field.get(process);
    }
}
