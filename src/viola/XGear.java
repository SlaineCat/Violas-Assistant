package viola;

import arc.Core;
import arc.scene.Element;
import arc.scene.Group;
import arc.util.Log;

/** X B514: wrap only OverlayUI's own gear predicate, not its windows or its preference. */
final class XGear {
    static final String key="va-x-hide-gear";
    static boolean install(){
        try{
            var field=Class.forName("mindustryX.features.ui.OverlayUI").getDeclaredField("group");
            field.setAccessible(true);
            if(field.get(null) instanceof Group group){
                Element button=group.find("toggle");
                if(button!=null&&button.visibility!=null){wrap(button);return true;}
            }
        }catch(ClassNotFoundException vanilla){return false;}
        catch(ReflectiveOperationException|RuntimeException|LinkageError e){Log.warn("Viola: X gear unavailable: @",e);}
        return false;
    }
    static void wrap(Element button){
        var original=button.visibility;
        button.visibility=()->!Core.settings.getBool(key,false)&&original.get();
    }
}
