package viola;

import arc.Core;
import arc.util.io.PropertiesUtils;
import java.io.*;
import java.util.Locale;
import static mindustry.Vars.*;

/** The vanilla English bundle has a ROOT locale. Install our English fallback before adding keybinds. */
final class Lang {
    private Lang(){}
    static boolean en(){
        if(Core.bundle==null)return false;
        var locale=Core.bundle.getLocale();
        if(locale==null||locale.getLanguage().isEmpty()){
            if(headless||Core.app==null)return false;
            locale=Locale.getDefault();
        }
        return !"zh".equals(locale.getLanguage());
    }
    static String t(String zh,String english){return en()?english:zh;}
    static void install(){
        if(!en())return;
        var mod=mods.getMod(Viola.class);
        try(var input=mod.root.child("bundles").child("bundle_en.properties").reader("UTF-8")){
            PropertiesUtils.load(Core.bundle.getProperties(),input);
        }catch(IOException|RuntimeException e){arc.util.Log.err("Viola: English settings unavailable",e);}
    }
}
