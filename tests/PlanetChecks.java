package viola;

import arc.math.geom.Vec3;
import mindustry.content.Planets;
import mindustry.content.SectorPresets;
import mindustry.graphics.g3d.PlanetRenderer;
import mindustry.type.Sector;
import static viola.Checks.check;

final class PlanetChecks {
    static void run(){
        var planet=Planets.serpulo;
        Sector target=SectorPresets.facility32m.sector;
        Sector other=planet.sectors.find(s->s.preset==null && s.id!=0 && !s.hasBase());
        String old=target.info.name,second=other.info.name,original=target.preset.localizedName;
        boolean unlocked=target.preset.unlocked();
        try{
            check(!unlocked && !target.hasBase(),"fixture: locked sector without base");
            target.preset.localizedName="工业区 32M";
            target.info.name=null;
            check(PlanetTools.label(target).equals(target.id+" 工业区 32M"),"locked preset label");
            target.info.name="长区块名称".repeat(10);
            check(PlanetTools.label(target).equals(target.id+" "+target.info.name),"full hover caption, no truncation");
            target.info.name="[red]铜矿 East[]";
            other.info.name="铜矿 West";
            String id=String.valueOf(target.id);
            check(PlanetTools.label(target).equals(id+" 铜矿 East"),"label retains ID and strips color");
            check(PlanetTools.search(planet," 00"+id+" ").direct()==target,"original ID after rename");
            check(PlanetTools.search(planet,"0").direct()==planet.sectors.get(0),"sector zero");
            check(PlanetTools.search(planet,"9999999999999999").direct()==null,"overflow is not a sector");
            check(PlanetTools.search(planet," ").choices().isEmpty(),"empty query");
            var matches=PlanetTools.search(planet,"铜矿");
            check(matches.direct()==null && matches.choices().containsAll(java.util.List.of(target,other)),"choose between matching sectors");
            var one=PlanetTools.search(planet,"eAsT");
            check(one.direct()==null && one.choices().contains(target),"even one text result requires selection");
            check(PlanetTools.search(planet,"32m").choices().contains(target),"localized alias after rename");
            check(PlanetTools.search(Planets.erekir,"铜矿").choices().isEmpty(),"only current planet");
            other.info.name=id;
            check(PlanetTools.search(planet,id).direct()==target,"numeric nickname never shadows ID");
            other.info.name=null;
            check(PlanetTools.label(other).equals(String.valueOf(other.id)),"no duplicate ID");
            check(target.preset.unlocked()==unlocked && !target.hasBase(),"search does not unlock or create bases");
            var normal=target.tile.v;
            var eye=normal.cpy().scl(PlanetRenderer.camLength*planet.radius);
            check(PlanetTools.front(normal,eye,planet.radius),"facing camera after lookAt");
            check(!PlanetTools.front(normal,eye.scl(-1f),planet.radius),"far side hidden");
            check(!PlanetTools.front(Vec3.Y,new Vec3(4f,.5f,0f),1f),"perspective horizon");
        }finally{
            target.info.name=old;other.info.name=second;target.preset.localizedName=original;
        }
    }
}
