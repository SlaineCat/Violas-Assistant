package viola;

import arc.Core;
import arc.Events;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.input.*;
import arc.math.geom.*;
import arc.util.Log;
import java.util.*;
import mindustry.core.World;
import mindustry.entities.units.BuildPlan;
import mindustry.game.EventType.*;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.input.InputHandler;
import mindustry.world.Block;
import mindustry.world.blocks.ConstructBlock.ConstructBuild;
import mindustry.world.blocks.defense.turrets.BaseTurret.BaseTurretBuild;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.world.blocks.defense.turrets.Turret.TurretBuild;
import static mindustry.Vars.*;
import static viola.DangerMap.*;

/** HUD only. Sample actual sources periodically; never promote planned turrets to live threats. */
final class Threats {
    static final String key="va-threats";
    private KeyBind bind;
    private DangerMap map;
    final TurretRanges ranges=new TurretRanges();
    private final ArrayList<Zone> zones=new ArrayList<>();
    private final ArrayList<ConstructBuild> construction=new ArrayList<>();
    private final Rect view=new Rect();
    private final Color saved=new Color();
    private long next,nextRanges;
    private int frame;
    private Team own;
    private boolean failed,placing;
    // Revisit in current plan order, even when a moving blueprint overlaps its old position.
    final Map<Integer,Alert> alerts=new LinkedHashMap<>(16,.75f,true);
    static final class Alert {
        final Flow.Site site;
        int flags,seen;
        WarningGroups.Group group;
        boolean covered;
        Alert(int x,int y,Block b){site=new Flow.Site(x,y,0,b,null);}
    }
    void install(){
        bind=KeyBind.add(key,KeyCode.unset,"viola");
        Events.on(WorldLoadBeginEvent.class,e->reset());
        Events.on(ResetEvent.class,e->reset());
    }
    void reset(){map=null;own=null;zones.clear();construction.clear();alerts.clear();ranges.reset();next=nextRanges=0;failed=false;}
    void input(){
        if(bind!=null&&!bind.isUnset()&&Core.input.keyTap(bind)&&!ui.consolefrag.shown()){
            boolean on=!Core.settings.getBool(key,true);Core.settings.put(key,on);
            ui.showInfoFade(Brief.text(
                on?Lang.t("自动射程与预警：开","Auto ranges and alerts: on"):Lang.t("自动射程与预警：关","Auto ranges and alerts: off"),
                on?Lang.t("临战射程与建造预警已开启","Combat ranges and building alerts enabled"):Lang.t("临战射程与建造预警已关闭","Combat ranges and building alerts disabled")),1.5f);
        }
    }
    void draw(Coverage coverage){
        boolean automatic=Core.settings.getBool(key,true),manual=coverage.turretsShown();
        if(!automatic&&!manual){if(map!=null)reset();return;}
        if(failed)return;
        try{
            update(control.input,coverage.turrets,automatic,manual,System.nanoTime()/1_000_000L);
            Core.camera.bounds(view);
            drawEdges(automatic,manual?coverage.turrets.opacity():0);
        }catch(RuntimeException|LinkageError e){
            reset();failed=true;Log.err("Viola: range HUD suspended until next map",e);
        }
    }
    void update(InputHandler in,TurretPanel panel,boolean automatic,boolean manual,long now){
        if(own!=player.team()){reset();own=player.team();}
        if(now>=next||map==null){
            scan();next=now+250;nextRanges=0;
        }
        boolean changed=ranges.observe(in.selectedUnits,in.commandMode,own,state.tick);
        boolean active=!manual&&!in.isBreaking()&&(in.isPlacing()||in.isUsingSchematic()||in.linePlans.any());
        boolean refresh=changed||placing!=active||now>=nextRanges||ranges.stale(panel,manual);
        if(refresh){
            placing=active;
            ranges.refresh(panel,manual,map,state.tick);nextRanges=now+100;
            if(!manual)ranges.controlled(map,own,player.unit(),placing);
        }
        if(automatic&&!map.zones.isEmpty())collect(in,refresh&&!manual);else alerts.clear();
    }
    private void scan(){
        zones.clear();construction.clear();ranges.beginScan();
        var builds=mindustry.gen.Groups.build;
        for(int i=0;i<builds.size();i++){
            Building b=builds.index(i);
            if(b instanceof ConstructBuild c && b.team==own){construction.add(c);continue;}
            if(b instanceof BaseTurretBuild t&&t.team!=own&&t.isValid()){
                Zone zone=zone(t);
                if(zone!=null){zones.add(zone);ranges.add(t,zone,own);}
            }
        }
        var rules=state.rules;
        // WaveSpawner only clears real spawn tiles, not additional wave-team core spawns.
        if(spawner!=null && !rules.hideSpawns && state.hasSpawns() && rules.waveTeam!=own
            && rules.dropZoneRadius>0 && Float.isFinite(rules.dropZoneRadius)){
            for(var tile:spawner.getSpawns())zones.add(new Zone(rules.waveTeam,tile.worldx(),tile.worldy(),rules.dropZoneRadius,true,false,false,0));
        }
        if(map==null||!map.zones.equals(zones))map=new DangerMap(zones,false);
    }
    static Zone zone(BaseTurretBuild b){
        if(b.team==null||b.team==Team.derelict)return null;
        float radius;
        boolean ground=false,under=false;float min=0;
        if(b instanceof TurretBuild gun && b.block instanceof Turret turret){
            var ammo=TurretReady.ammo(gun,turret);
            // Potential placement risk survives supply outages, including an incomplete stack.
            if(ammo==null)ammo=gun.peekAmmo();
            ground=attacks(turret,ammo);under=turret.targetUnderBlocks;
            radius=turret.range+(ammo==null?0:ammo.rangeChange);
            min=Math.max(0,turret.minRange+(ammo==null?0:ammo.minRangeChange));
        }else radius=b.range();
        if(!(radius>0&&Float.isFinite(radius)))return null;
        return new Zone(b.team,b.x,b.y,radius,false,ground,under,min);
    }
    private void drawEdges(boolean automatic,float fill){
        float z=Draw.z();saved.set(Draw.getColor());
        try{
            Draw.z(InfoLayer.base()+.14f);
            double scale=Core.graphics.getWidth()/(double)view.width;
            ranges.draw(view,scale,fill);
            if(!automatic)return;
            for(var arc:map.arcs){
                Zone s=arc.zone();float r=s.radius();
                if(!view.overlaps(s.x()-r-1,s.y()-r-1,2*r+2,2*r+2))continue;
                float dx=Math.max(Math.abs(view.x-s.x()),Math.abs(view.x+view.width-s.x()));
                float dy=Math.max(Math.abs(view.y-s.y()),Math.abs(view.y+view.height-s.y()));
                if(r>2&&dx*dx+dy*dy<(r-2)*(r-2))continue;
                Draw.color(s.team().color,.98f);
                drawArc(arc,scale);
            }
        }finally{Draw.color(saved);Draw.z(z);}
    }
    // Lines.arc feeds two-point fragments to polyline, which can reuse an unrelated join.
    // Give each end its own radial edge instead, even for a single segment.
    static void drawArc(Arc arc,double pixelsPerUnit){
        Zone s=arc.zone();double half=s.spawn()?.675:.41;
        double inner=Math.max(0,s.radius()-half),outer=s.radius()+half,span=arc.end()-arc.start();
        // Chord error <= outer * step² / 8. Target 1/4 pixel without relying on X's circle cap.
        double perRad=Math.max(48/(2*Math.PI),Math.sqrt(outer*Math.max(2,pixelsPerUnit)/2));
        int n=Math.max(1,(int)Math.ceil(span*Math.min(4096/(2*Math.PI),perRad)));
        float ix=0,iy=0,ox=0,oy=0;
        for(int i=0;i<=n;i++){
            double angle=i==n?arc.end():arc.start()+span*i/n;
            if(angle==2*Math.PI)angle=0;
            double c=Math.cos(angle),d=Math.sin(angle);
            float x=(float)(s.x()+inner*c),y=(float)(s.y()+inner*d);
            float u=(float)(s.x()+outer*c),v=(float)(s.y()+outer*d);
            if(i>0)Fill.quad(ix,iy,ox,oy,u,v,x,y);
            ix=x;iy=y;ox=u;oy=v;
        }
    }
    private void collect(InputHandler in,boolean showRanges){
        frame++;
        for(var c:construction)if(c.isValid()&&c.team==own&&!c.activeDeconstruct&&c.current!=null&&c.current!=c.previous)
            check(c.tileX(),c.tileY(),c.current,showRanges);
        for(var p:player.unit().plans())plan(p,showRanges);
        for(var p:in.selectPlans)plan(p,showRanges);
        for(var p:in.linePlans)plan(p,showRanges);
        Block b=in.block;
        if(b!=null&&!in.isBreaking()&&in.selectPlans.isEmpty()&&in.linePlans.isEmpty()&&!Core.scene.hasDialog()&&!Core.scene.hasMouse())
            check(World.toTile(Core.input.mouseWorldX()-b.offset),World.toTile(Core.input.mouseWorldY()-b.offset),b,showRanges);
        alerts.values().removeIf(a->a.seen!=frame);
    }
    private void plan(BuildPlan p,boolean showRanges){if(!p.breaking&&p.block!=null)check(p.x,p.y,p.block,showRanges);}
    private void check(int x,int y,Block block,boolean showRanges){
        if(world.tile(x,y)==null)return;
        if(showRanges)ranges.placement(map,own,x,y,block);
        int flags=map.risk(own,x,y,block);if(flags==0)return;
        recordAlert(x,y,block,flags);
    }
    void recordAlert(int x,int y,Block block,int flags){
        int pos=Point2.pack(x,y);Alert a=alerts.get(pos);
        // Construction, queue and cursor can describe different footprints at the same tile.
        if(a!=null&&a.seen==frame){
            flags|=a.flags;
            if(a.site.block.size>=block.size)block=a.site.block;
        }
        if(a==null||a.site.block!=block)alerts.put(pos,a=new Alert(x,y,block));
        a.flags=flags;a.seen=frame;
    }
}
