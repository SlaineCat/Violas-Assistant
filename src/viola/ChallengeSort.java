package viola;

import java.util.*;
import mindustry.content.Planets;
import mindustry.content.TechTree.TechNode;
import mindustry.ctype.UnlockableContent;
import mindustry.type.*;
import static mindustry.Vars.content;

/** Named order is shared between tabs; numbers have their own controls. */
final class ChallengeSort {
    final boolean numbers;
    boolean byId,descending;
    ChallengeSort(boolean numbers){this.numbers=numbers;descending=numbers;}

    static boolean secret(Sector s){return s.planet==Planets.serpulo&&s.id==27;}

    void sort(Planet planet,List<Sector> list){
        Comparator<Sector> byNumber=Comparator.comparingInt(s->s.id);
        Comparator<Sector> order;
        if(byId)order=byNumber;
        else if(numbers){
            // Sector.displayThreat() selects a label by quarter steps, not by its rounded color.
            var tiers=new HashMap<Sector,Integer>();
            for(var s:list)tiers.put(s,Math.min(4,(int)(initialThreat(s)/.25f)));
            order=Comparator.comparingInt(tiers::get);
        }else{
            var ranks=new HashMap<Sector,Integer>();
            var queue=new ArrayDeque<TechNode>();
            queue.add(planet.techTree);
            while(!queue.isEmpty()){
                var node=queue.remove();
                if(node.content instanceof SectorPreset preset)ranks.putIfAbsent(preset.sector,ranks.size());
                for(var child:node.children)queue.add(child);
            }
            order=Comparator.comparingInt(s->ranks.getOrDefault(s,Integer.MAX_VALUE));
        }
        if(descending)order=order.reversed();
        list.sort(Comparator.comparing(ChallengeSort::secret).thenComparing(order).thenComparing(byNumber));
    }

    // Planet.updateBaseCoverage includes captured bases. Recreate only the initial threat.
    static Sector initial(Sector s){
        if(!ChallengeBrowser.numbered(s)||s.preset!=null&&s.preset.difficulty!=0f)return s;
        var fresh=new Sector(s.planet,s.tile);fresh.preset=s.preset;fresh.generateEnemyBase=s.generateEnemyBase;
        float sum=1f;
        for(var tile:s.tile.tiles)if(s.planet.getSector(tile).generateEnemyBase)sum+=.9f;
        if(fresh.hasEnemyBase())sum+=.88f;
        fresh.threat=Math.max(.3f,Math.min(1.2f,sum/5f));
        return fresh;
    }
    static float initialThreat(Sector s){return initial(s).threat;}

    static List<UnlockableContent> resources(Set<String> names){
        var result=new ArrayList<UnlockableContent>();
        for(var item:content.items())if(names.contains(item.name))result.add(item);
        for(var liquid:content.liquids())if(names.contains(liquid.name))result.add(liquid);
        return result;
    }
}
