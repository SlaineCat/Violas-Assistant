package viola;

import arc.Core;
import arc.mock.MockSettings;
import mindustry.input.DesktopInput;
import static viola.Checks.check;

final class CameraChecks {
    static void run(){
        var settings=Core.settings;Core.settings=new MockSettings();
        try{
            var fix=new CameraFix();var input=new DesktopInput();
            fix.update(input,false,false,120);
            check(!input.panning,"normal smooth follow");
            fix.update(input,true,false,0);
            check(!input.panning,"already centered");
            fix.update(input,true,false,120);
            check(input.panning,"hold before any dialog can open");
            fix.update(input,true,true,120);
            check(input.panning,"paused WASD pans, does not move unit");
            fix.update(input,false,false,120);
            check(input.panning,"closing dialog and resuming without movement keep view");
            fix.update(input,false,true,120);
            check(!input.panning,"unit movement resumes follow");
            input.panning=true;fix.update(input,true,false,120);fix.update(null,false,false,0);
            check(input.panning,"preserve existing manual pan");input.panning=false;
            fix.update(input,true,false,120);fix.update(null,false,false,0);
            check(!input.panning,"release on control or world change");
            Core.settings.put("detach-camera",true);fix.update(input,true,false,120);
            check(!input.panning,"leave detached camera to vanilla");Core.settings.put("detach-camera",false);
            fix.update(input,true,false,120);Core.settings.put("va-camera-fix",false);
            fix.update(input,true,false,120);check(!input.panning,"release when disabled");
            fix.update(input,true,false,120);check(!input.panning,"opt out");
        }finally{Core.settings=settings;}
    }
}
