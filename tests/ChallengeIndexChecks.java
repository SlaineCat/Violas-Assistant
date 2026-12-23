package viola;

import java.util.*;
import mindustry.content.Planets;
import static mindustry.Vars.*;

/** Build-time optional full survey of vanilla terrain; no game profile, no sector slots. */
public final class ChallengeIndexChecks {
    public static void main(String[] args){
        var gen=new ChallengeGenerator();
        for(var p:List.of(Planets.erekir,Planets.serpulo))for(var s:p.sectors){
            if(p==Planets.erekir&&s.preset==null)continue;
            if(args.length==0&&s.preset==null&&s.id>1)continue;
            gen.generate(p==Planets.erekir,s.id);
            if(state.isCampaign()||s.save!=null||state.rules.planet!=p)throw new AssertionError(s.id);
            var names=new TreeSet<String>();
            for(var r:s.info.resources)names.add(r.name);
            System.out.println(p.name+":"+s.id+" "+(s.preset==null?"-":s.preset.name)+" "+(state.rules.attackMode?"A":"D")+" "+String.join(",",names));
        }
    }
}
