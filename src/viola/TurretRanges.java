package viola;

import arc.graphics.Color;
import arc.math.geom.Rect;
import arc.struct.Seq;
import java.util.*;
import mindustry.ai.UnitCommand;
import mindustry.ai.types.CommandAI;
import mindustry.game.Team;
import mindustry.gen.BlockUnitc;
import mindustry.gen.Building;
import mindustry.gen.Teamc;
import mindustry.gen.Unit;
import mindustry.world.Block;
import mindustry.world.blocks.defense.turrets.BaseTurret.BaseTurretBuild;
import viola.DangerMap.Zone;
import static mindustry.Vars.tilesize;
import static viola.TurretPanel.Filter;

/** Show nearby relevant threats, never the whole enemy grid just because Shift is held. */
final class TurretRanges {
    private static final float warning=20*tilesize;
    private static final double retreat=3*60;
    private record Group(Team team,TurretKind type){}
    private static final class Band {
        Color color;
        final ArrayList<Zone> current=new ArrayList<>();
        List<Zone> drawn=List.of();
        TurretLayer layer;
        void prepare(){
            if(current.equals(drawn))return;
            drawn=List.copyOf(current);layer=new TurretLayer(drawn);
        }
    }
    private static final class Member {
        final Unit u;
        final int id;
        long seen;
        double last=Double.NEGATIVE_INFINITY;
        Member(Unit u){this.u=u;id=u.id;}
        boolean valid(Team own){return u.id==id&&u.team==own&&u.isValid();}
    }
    private final Map<Zone,TurretReady> sources=new LinkedHashMap<>();
    private final Building preview=Building.create();
    private final Set<TurretKind> types=new LinkedHashSet<>();
    private final Set<BaseTurretBuild> displayed=Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<Group,Band> bands=new LinkedHashMap<>();
    private final IdentityHashMap<Unit,Member> followers=new IdentityHashMap<>();
    private final Seq<Zone> near=new Seq<>(Zone.class);
    private final Seq<TurretReady> candidates=new Seq<>(false,16,TurretReady.class);
    private float centerX,centerY,reach;
    private final Seq<Unit> selected=new Seq<>(Unit.class);
    private boolean commanding;
    private double lastTick;
    private int generation;
    private Filter lastFilter;
    private boolean lastManual;
    private long signature;
    private long batch;
    private long refresh;
    private boolean dirty;

    void reset(){
        beginScan();bands.clear();displayed.clear();followers.clear();selected.clear();near.clear();
        commanding=false;lastTick=0;signature=0;lastFilter=null;preview.tile=null;
    }
    void beginScan(){sources.clear();types.clear();candidates.clear();reach=0;}
    void add(BaseTurretBuild b,Zone z,Team own){
        if(z==null||b.team==own||b.team==Team.derelict)return;
        sources.put(z,new TurretReady(b,z));
    }
    // Keep the last commanded roster after Shift, not every formation ever selected. A new
    // selection immediately replaces it, even while paused or when viewing another front.
    boolean observe(Seq<Unit> selection,boolean commandMode,Team own,double tick){
        if(tick<lastTick){followers.clear();signature=0;}
        lastTick=tick;
        long next=commandMode?1:0;
        selected.clear();
        if(selection!=null)for(int i=0;i<selection.size;i++){
            Unit u=selection.get(i);
            if(u==null||u.team!=own||!u.isValid())continue;
            selected.add(u);next=31*next+u.id*3L+(u.isGrounded()?0:u.isFlying()?2:1)+System.identityHashCode(u);
        }
        boolean changed=signature!=next;
        if(commandMode&&changed){
            batch++;
            for(int i=0;i<selected.size;i++){
                Unit u=selected.get(i);Member m=followers.get(u);
                if(m==null||m.id!=u.id)followers.put(u,m=new Member(u));
                m.seen=batch;
            }
            followers.values().removeIf(m->m.seen!=batch);
        }
        commanding=commandMode;signature=next;
        followers.values().removeIf(m->!m.valid(own));
        return changed;
    }
    boolean stale(TurretPanel p,boolean manual){return lastManual!=manual||lastFilter!=p.mode||generation!=p.revision;}
    void refresh(TurretPanel panel,boolean manual,DangerMap map,double tick){
        refresh++;dirty=true;displayed.clear();candidates.clear();reach=0;
        for(Band band:bands.values())band.current.clear();
        if(manual){
            // Ammunition can change between world scans, even on a temporarily idle gun.
            types.clear();
            for(var s:sources.values()){
                s.updateKind();
                if(s.kind!=null)types.add(s.kind);
            }
            panel.catalog(types,!selected.isEmpty());
            for(var s:sources.values()){
                if(s.kind==null||!panel.enabled(s.kind)||!s.available(refresh))continue;
                boolean include=switch(panel.mode){
                    case GROUND -> s.ground;
                    case AIR -> s.air;
                    case ALL -> true;
                    case FOLLOW -> selected.isEmpty()||selected.contains(s::hits);
                };
                if(include)addToBand(s,panel);
            }
        }else if(!followers.isEmpty()){
            for(var it=followers.values().iterator();it.hasNext();){
                Member m=it.next();Unit u=m.u;
                CommandAI ai=u.controller() instanceof CommandAI c?c:null;
                boolean ordered=ai!=null&&(ai.targetPos!=null||ai.attackTarget!=null);
                boolean busy=u.activelyBuilding()||u.mining()||ai!=null&&ai.currentCommand()!=UnitCommand.moveCommand;
                boolean fighting=u.hitTime>0||!busy&&(u.isShooting||u.hasTarget);
                boolean recent=tick-m.last<retreat;
                if(!commanding&&!ordered&&!fighting&&!recent){it.remove();continue;}
                float hull=u.hitSize*.5f;
                map.query(u.x,u.y,warning+hull+.01f,near);
                for(int i=0;i<near.size;i++){
                    var s=sources.get(near.get(i));
                    if(s==null||!s.available(refresh))continue;
                    Zone z=s.zone;float dx=z.x()-u.x,dy=z.y()-u.y;
                    float d2=dx*dx+dy*dy,r=z.radius()+hull;
                    if(d2>(r+warning)*(r+warning)||d2<z.min()*z.min()||!s.hits(u))continue;
                    boolean inside=d2<=r*r;
                    boolean closing=!busy&&u.vel.dot(dx,dy)>.01f;
                    if(ordered&&!busy){
                        var dest=ai.attackTarget!=null?ai.attackTarget:ai.targetPos;
                        float travelX=dest.getX()-u.x,travelY=dest.getY()-u.y;
                        float along=travelX*dx+travelY*dy;
                        // A distant attack order is useful before the first movement tick.
                        // A one-tile shuffle at the edge of a factory is not an approach.
                        if(along>0){
                            float step=Math.min(1,along/Math.max(.001f,travelX*travelX+travelY*travelY));
                            float ax=dx-step*travelX,ay=dy-step*travelY;
                            closing|=ax*ax+ay*ay<=r*r||ai.attackTarget==s.build;
                        }
                    }
                    if(inside||fighting||closing){m.last=tick;addToBand(s,null);}
                    else if(recent)addToBand(s,null);
                }
            }
        }
        lastManual=manual;lastFilter=panel.mode;generation=panel.revision;
    }
    void controlled(DangerMap map,Team own,Unit u,boolean placing){
        // Active placement takes precedence over the builder's own flight layer.
        if(placing||u==null||u.team!=own||!u.isValid())return;
        if(u instanceof BlockUnitc proxy){
            var b=proxy.tile();
            if(b!=null&&b.team==own&&b.block.targetable&&!b.block.privileged)
                nearby(map,b,b.block.size*tilesize*.5f);
        }else nearby(map,u,u.hitSize*.5f);
    }
    void placement(DangerMap map,Team own,int x,int y,Block block){
        if(!block.targetable||block.privileged)return;
        // A single detached target supplies the native filter with the planned block and position.
        preview.team=own;preview.block=block;preview.tile=mindustry.Vars.world.tile(x,y);
        preview.set(x*tilesize+block.offset,y*tilesize+block.offset);
        nearby(map,preview,block.size*tilesize*.5f);
    }
    private void nearby(DangerMap map,Teamc target,float hull){
        float x=target.x(),y=target.y();
        float margin=warning+hull;
        // Adjacent blueprint cells share a broad query. Refill whenever the next
        // footprint plus warning margin would extend outside that query.
        if(Math.abs(x-centerX)+margin>reach||Math.abs(y-centerY)+margin>reach){
            centerX=x;centerY=y;reach=margin+(target==preview?8*tilesize:0);
            map.query(x,y,reach+.01f,near);
            candidates.clear();
            for(int i=0;i<near.size;i++){
                var s=sources.get(near.get(i));
                if(s!=null&&!displayed.contains(s.build)&&s.available(refresh))candidates.add(s);
            }
        }
        for(int i=candidates.size-1;i>=0;i--){
            var s=candidates.get(i);
            Zone z=s.zone;float dx=z.x()-x,dy=z.y()-y,d2=dx*dx+dy*dy,r=z.radius()+margin;
            if(d2>r*r||d2<z.min()*z.min())continue;
            if(target instanceof Unit u?s.hits(u):s.hits((Building)target)){
                addToBand(s,null);candidates.remove(i);
            }
        }
    }
    private void addToBand(TurretReady s,TurretPanel manual){
        if(!displayed.add(s.build))return;
        var g=new Group(s.zone.team(),manual!=null?s.kind:null);
        var band=bands.computeIfAbsent(g,key->new Band());
        band.color=manual==null?g.team.color:manual.color(s.kind);
        band.current.add(s.zone);
    }
    void draw(Rect view,double scale,float opacity){
        if(dirty){
            bands.values().removeIf(b->b.current.isEmpty());
            for(var band:bands.values())band.prepare();
            dirty=false;
        }
        if(opacity>0)for(var b:bands.values())b.layer.drawFill(view,scale,b.color,opacity);
        for(var b:bands.values())b.layer.drawEdges(view,scale,b.color);
    }
    int count(){return displayed.size();}
    int layerCount(){return (int)bands.values().stream().filter(b->!b.current.isEmpty()).count();}
    boolean includes(BaseTurretBuild b){return displayed.contains(b);}
}
