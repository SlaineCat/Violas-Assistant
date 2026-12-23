package viola;

import arc.Core;
import arc.math.geom.Point2;
import arc.util.Log;
import java.util.*;
import mindustry.core.World;
import mindustry.entities.units.BuildPlan;
import mindustry.gen.Building;
import mindustry.input.InputHandler;
import mindustry.world.Block;
import mindustry.world.Build;
import mindustry.world.blocks.ConstructBlock.ConstructBuild;
import mindustry.world.blocks.defense.OverdriveProjector;
import mindustry.world.blocks.defense.OverdriveProjector.OverdriveBuild;
import static mindustry.Vars.*;
import static viola.Flow.*;

final class Projection {
    private final Paste paste;
    Projection(){this(new Groups());}
    Projection(Groups groups){paste=groups.paste;paste.factory=b->factory(b,provider(b));}
    private static boolean factory(Block b,Provider p){return p instanceof Factories||b instanceof mindustry.world.blocks.production.GenericCrafter;}
    private final List<Provider> providers=new ArrayList<>();
    private final Map<Block,Provider> cache=new IdentityHashMap<>();
    private final Set<Block> warned=Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<Integer,Site> layout=new LinkedHashMap<>();
    private final Set<Integer> reserved=new HashSet<>();
    private final List<Building> indexed=new ArrayList<>();
    private long indexedAt;
    private List<Site> physical;
    void invalidate(){indexedAt=0;physical=null;}
    void reset(){invalidate();indexed.clear();layout.clear();reserved.clear();}
    void register(Provider p){providers.add(0,p);cache.clear();invalidate();}
    private void warn(Block b,Exception e){if(warned.add(b))Log.err("Viola: "+b.name,e);}
    private Provider provider(Block b){
        if(!cache.containsKey(b)){
            Provider match=null;
            for(Provider p:providers)try{if(p.supports(b)){match=p;break;}}catch(RuntimeException e){warn(b,e);}
            cache.put(b,match);
        }
        return cache.get(b);
    }
    private boolean relevant(Block b){return b!=null&&(b instanceof OverdriveProjector||provider(b)!=null||electrical(b));}
    static boolean electrical(Block b){return b.consPower!=null&&!b.consPower.buffered||b.outputsPower&&b.consPower==null;}
    static void extraPower(Site s){
        var c=s.block.consPower;Building b=s.live;
        if(c!=null&&!c.buffered){
            float request=b==null||b.power==null?0:Math.max(0,c.requestedPower(b));
            s.powerIn=60*s.boost*(c.usage>0?c.usage:request);
            if(b!=null&&b.enabled&&b.shouldConsumePower&&b.power!=null)s.actualPowerIn=60*request*b.power.status*b.timeScale();
        }
        if(b!=null&&b.enabled&&s.block.outputsPower){
            s.actualPowerOut=60*Math.max(0,b.getPowerProduction())*b.timeScale();s.powerOut=s.actualPowerOut;
        }
    }
    private void scan(long now){
        if(indexedAt==0||now-indexedAt>1500){
            indexed.clear();
            var buildings=player.team().data().buildings;
            for(int i=0;i<buildings.size;i++){
                Building b=buildings.get(i);
                if(b instanceof ConstructBuild||relevant(b.block))indexed.add(b);
            }
            indexedAt=now;
        }
        for(Building b:indexed){
            if(!b.isValid()||b.team!=player.team())continue;
            Block type=b.block;Building live=b;
            if(b instanceof ConstructBuild c){
                if(c.activeDeconstruct||(!c.wasConstructing&&c.previous==c.current)||!relevant(c.current))continue;
                type=c.current;live=null;
            }
            Site site=new Site(b.tileX(),b.tileY(),b.rotation,type,live);
            if(b instanceof ConstructBuild c)site.config=c.lastConfig;
            layout.put(b.pos(),site);
        }
    }
    private void plan(BuildPlan p,InputHandler in,boolean preview){
        if(p.breaking){
            Building b=world.build(p.x,p.y);layout.remove(b==null?Point2.pack(p.x,p.y):b.pos());return;
        }
        if(p.block==null)return;
        Block type=p.block;
        try{
            if(!relevant(type)&&!layout.containsKey(Point2.pack(p.x,p.y)))return;
            int key=Point2.pack(p.x,p.y);
            Site old=layout.get(key);
            if(old!=null&&old.block==type&&old.rotation==p.rotation){
                if(old.live==null&&p.config!=null)old.config=p.config;
                return;
            }
            if(in==null?!Build.validPlace(type,player.team(),p.x,p.y,p.rotation):!in.validPlace(p.x,p.y,type,p.rotation,p))return;
            Site s=new Site(p.x,p.y,p.rotation,type,null);s.config=p.config;s.ghost=true;
            int x0=s.left(),y0=s.bottom(),size=type.size;
            for(int x=x0;x<x0+size;x++)for(int y=y0;y<y0+size;y++)if(reserved.contains(Point2.pack(x,y)))return;
            for(int x=x0;x<x0+size;x++)for(int y=y0;y<y0+size;y++){
                reserved.add(Point2.pack(x,y));
                Building b=world.build(x,y);if(b!=null)layout.remove(b.pos());
            }
            if(relevant(type)){layout.put(key,s);if(preview)paste.preview(s);}
        }catch(RuntimeException e){warn(type,e);}
    }
    static float boost(Site s,List<Site> sources){
        if(!s.block.canOverdrive)return 1;
        float best=1;
        for(Site source:sources){
            OverdriveProjector p=(OverdriveProjector)source.block;
            float phase=source.live instanceof OverdriveBuild b?b.phaseHeat:0;
            float range=p.range+p.phaseRangeBoost*phase+s.block.size*tilesize/2f;
            float dx=(source.x-s.x)*tilesize+p.offset-s.block.offset;
            float dy=(source.y-s.y)*tilesize+p.offset-s.block.offset;
            if(dx*dx+dy*dy<=range*range)best=Math.max(best,p.speedBoost+p.speedBoostPhase*phase);
        }
        return best;
    }
    static long hash(long h,Iterable<BuildPlan> plans){
        for(BuildPlan p:plans){
            h=h*1000003L+Point2.pack(p.x,p.y);
            h=h*31+System.identityHashCode(p.config);
            h=h*1000003L+(p.block==null?0:p.block.id+1)*16L+p.rotation+(p.breaking?8:0);
        }
        return h*31+17;
    }
    long stamp(){
        InputHandler in=control.input;
        long h=hash(hash(hash(1,player.unit().plans()),in.selectPlans),in.linePlans);
        if(relevant(in.block)){
            h=h*1000003L+in.block.id*16L+in.rotation;
            h=h*31+(in.isBreaking()?1:0)+(Core.scene.hasDialog()||Core.scene.hasMouse()?2:0);
            h=h*1000003L+Point2.pack(World.toTile(Core.input.mouseWorldX()-in.block.offset),World.toTile(Core.input.mouseWorldY()-in.block.offset));
        }
        return h;
    }
    List<Site> sampleWorld(long now){
        var all=collect(now,List.of(),null,true);
        physical=new ArrayList<>(all);physical.removeIf(s->s.electricOnly);return all;
    }
    List<Site> fieldSites(long now,boolean planned){
        return planned?collect(now,player.unit().plans(),control.input,true):collect(now,List.of(),null,true);
    }
    List<Site> collect(long now){
        var in=control.input;
        if(physical!=null&&player.unit().plans().size==0&&in.linePlans.isEmpty()&&in.selectPlans.isEmpty()&&!relevant(in.block)){
            // The first render may take ownership of this physical snapshot after sampling.
            var result=physical;physical=null;return result;
        }
        physical=null;return collect(now,player.unit().plans(),in);
    }
    List<Site> collect(long now,Iterable<BuildPlan> queue,InputHandler in){
        return collect(now,queue,in,false);
    }
    private List<Site> collect(long now,Iterable<BuildPlan> queue,InputHandler in,boolean includePower){
        layout.clear();reserved.clear();scan(now);
        if(!includePower)paste.beginPreview();
        for(BuildPlan p:queue)plan(p,null,false);
        if(in!=null){
            for(BuildPlan p:in.selectPlans)plan(p,in,!includePower);
            for(BuildPlan p:in.linePlans)plan(p,in,false);
            Block held=in.block;
            if(!mobile&&relevant(held)&&!in.isBreaking()&&in.linePlans.isEmpty()&&in.selectPlans.isEmpty()&&!Core.scene.hasMouse()&&!Core.scene.hasDialog()){
                int x=World.toTile(Core.input.mouseWorldX()-held.offset),y=World.toTile(Core.input.mouseWorldY()-held.offset);
                plan(new BuildPlan(x,y,in.rotation,held),in,false);
            }
        }
        List<Site> sources=new ArrayList<>(),sites=new ArrayList<>();
        for(Site s:layout.values())if(s.block instanceof OverdriveProjector)sources.add(s);
        for(Site s:layout.values()){
            Provider p=provider(s.block);if(p==null&&!includePower)continue;
            try{
                s.boost=boost(s,sources);
                s.factory=factory(s.block,p);
                if(p!=null)p.sample(s,s.lines);
                if(!s.factory&&s.lines.isEmpty()){
                    if(includePower&&electrical(s.block)){
                        extraPower(s);s.electricOnly=true;
                        if(s.powerIn>0||s.powerOut>0)sites.add(s);
                    }
                    continue;
                }
                if(p instanceof Rates||p instanceof Factories)Factories.utilities(s);
                s.lines.removeIf(l->!Float.isFinite(l.normal)||!Float.isFinite(l.accelerated)||!Float.isFinite(l.actual));
                if(!s.lines.isEmpty()||s.powerOut>0||s.heat!=0||s.powerIn>0)sites.add(s);
            }catch(RuntimeException e){warn(s.block,e);}
        }
        return sites;
    }
}
