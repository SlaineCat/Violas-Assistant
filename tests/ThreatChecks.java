package viola;

import java.util.*;
import mindustry.content.Blocks;
import mindustry.game.Team;
import static viola.Checks.*;
import static viola.DangerMap.*;

final class ThreatChecks {
    static Zone gun(float x,float y,float r){return new Zone(Team.crux,x,y,r,false,true,true,0);}
    static float turns(Zone... zones){
        var map=new DangerMap(Arrays.asList(zones));float result=0;
        for(var arc:map.arcs)result+=(arc.end()-arc.start())/(2*Math.PI);
        return result;
    }
    static void verifyUnion(){
        var random=new Random(41);
        List<Zone> zones=new ArrayList<>();
        for(int i=0;i<64;i++)zones.add(gun(random.nextInt(300),random.nextInt(300),8+random.nextInt(48)));
        var map=new DangerMap(zones);
        for(var a:zones)for(int i=0;i<180;i++){
            float degrees=2*i+.373f;double angle=Math.toRadians(degrees);
            double x=a.x()+Math.cos(angle)*a.radius(),y=a.y()+Math.sin(angle)*a.radius();
            boolean expected=true,drawn=false;
            for(var b:zones)if(b!=a&&Math.hypot(x-b.x(),y-b.y())<b.radius()){expected=false;break;}
            for(var arc:map.arcs)if(arc.zone()==a&&angle>=arc.start()&&angle<arc.end()){drawn=true;break;}
            check(drawn==expected,"sampled union boundary agrees with direct point test");
        }
    }
    // Capture Arc's actual vertices without GL, including any stale joins from the preceding arc.
    static final class Capture extends arc.graphics.g2d.Batch {
        final List<float[]> quads=new ArrayList<>();
        protected void draw(arc.graphics.Texture t,float[] v,int off,int count){
            for(int i=off;i<off+count;i+=24)quads.add(Arrays.copyOfRange(v,i,i+24));
        }
        protected void draw(arc.graphics.g2d.TextureRegion r,float x,float y,float ox,float oy,float w,float h,float rot){
            throw new AssertionError("unexpected sprite");
        }
        protected void flush(){}
    }
    static void verifyMesh(){
        var oldBatch=arc.Core.batch;var oldAtlas=arc.Core.atlas;
        var batch=new Capture();
        try{
            arc.Core.batch=batch;arc.Core.atlas=new arc.graphics.g2d.TextureAtlas(){{white=new AtlasRegion();}};
            var a=gun(4096,4096,240);
            var dense=new DangerMap(List.of(a,gun(4336,4336,239),gun(4336,3856,239)));
            int seam=0;
            for(var edge:dense.arcs){
                verifyStrip(batch,edge,2);
                if(edge.zone()==a&&edge.end()-edge.start()<.005){
                    check(batch.quads.size()==1,"one segment either side of zero degrees");seam++;
                }
            }
            check(seam==2,"both short arcs bordering zero degrees");
            var crowd=new ArrayList<Zone>();var random=new Random(70);
            for(int i=0;i<320;i++)crowd.add(gun(3000+8*random.nextInt(220),3000+8*random.nextInt(220),80+8*random.nextInt(21)));
            for(var edge:new DangerMap(crowd).arcs)verifyStrip(batch,edge,12);
            verifyStrip(batch,new Arc(gun(4096,4096,1200),0,2*Math.PI),32);
            verifyStrip(batch,new Arc(new Zone(Team.crux,64,64,80,true,false,false,0),0,2*Math.PI),8);
        }finally{arc.Core.batch=oldBatch;arc.Core.atlas=oldAtlas;}
    }
    static void verifyStrip(Capture batch,Arc edge,double scale){
        batch.quads.clear();Threats.drawArc(edge,scale);
        var s=edge.zone();int n=batch.quads.size();
        check(n>0&&n<=4096,"missing or unbounded arc "+edge);
        for(int j=0;j<n;j++){
            var q=batch.quads.get(j);
            for(int i=0;i<24;i+=6){
                double angle=edge.start()+(edge.end()-edge.start())*(i<12?j:j+1)/n;
                double radius=s.radius()+(i==0||i==18?-1:1)*(s.spawn()?.675:.41);
                check(Math.hypot(q[i]-s.x()-radius*Math.cos(angle),q[i+1]-s.y()-radius*Math.sin(angle))<.001,
                    "disconnected, missing or spiking radial edge");
            }
            double dx=(q[6]+(double)q[12])/2-s.x(),dy=(q[7]+(double)q[13])/2-s.y();
            check((s.radius()+(s.spawn()?.675:.41)-Math.hypot(dx,dy))*scale<.27,"zoomed chord error");
        }
    }
    static void verifyFog(){
        var rules=mindustry.Vars.state.rules;boolean fog=rules.fog;
        try{
            rules.fog=true;
            var turret=(mindustry.world.blocks.defense.turrets.BaseTurret)Blocks.duo;
            var source=turret.new BaseTurretBuild(){
                @Override public boolean inFogTo(Team team){throw new AssertionError("fog cannot hide a known source");}
                @Override public float range(){return 240;}
            };
            source.team=Team.crux;
            var visible=Threats.zone(source);
            close(turns(visible),1,"turret range unaffected by fog");
            source.team=Team.derelict;check(Threats.zone(source)==null,"neutral excluded");
            var spawn=new Zone(Team.crux,80,0,40,true,false,false,0);
            var risk=new DangerMap(List.of(gun(0,0,40),spawn),false);
            check(risk.arcs.size()==1&&risk.arcs.get(0).zone().spawn(),"automatic filtering never hides spawns");
            check(risk.risk(Team.sharded,0,0,Blocks.copperWall)==GUN,"no line required for build alert");
        }finally{rules.fog=fog;}
    }
    static void run(){
        verifyFog();verifyMesh();
        var a=gun(0,0,8);
        close(turns(a),1,"single");close(turns(a,gun(0,0,8)),1,"duplicates");
        close(turns(a,gun(2,0,3)),1,"contained");close(turns(a,gun(16,0,8)),2,"tangent");
        close(turns(a,gun(8,0,8)),4f/3,"intersecting disks, including wrap across zero");
        var spawn=new Zone(Team.crux,0,0,8,true,false,false,0);
        var ally=new Zone(Team.sharded,0,0,8,false,true,true,0);
        close(turns(a,ally,spawn,spawn),3,"independent team and spawn boundaries");
        var map=new DangerMap(List.of(ally,spawn));
        check(map.risk(Team.sharded,1,0,Blocks.copperWall)==DROP,"spawn edge inclusive");
        check(map.risk(Team.sharded,1,1,Blocks.copperWall)==0,"outside tile circle");
        check(map.risk(Team.sharded,2,0,Blocks.largeSolarPanel)==DROP,"corner of footprint reaches wave damage");
        check(map.risk(Team.crux,0,0,Blocks.copperWall)==GUN,"own spawn safe");
        var fractional=new Zone(Team.crux,0,0,15.9f,true,false,false,0);
        close(fractional.radius(),8,"wave border follows Damage.completeDamage whole tile radius");
        close(turns(spawn,new Zone(Team.crux,8,0,8,true,false,false,0)),4f/3,"spawn overlap clips only its interior");
        verifyUnion();
        check(new DangerMap(List.of(a,spawn)).risk(Team.sharded,0,0,Blocks.copperWall)==(GUN|DROP),"both warnings");
        var air=new Zone(Team.crux,0,0,40,false,false,false,0);
        check(new DangerMap(List.of(air)).risk(Team.sharded,2,0,Blocks.copperWall)==0,"air only");
        check(new DangerMap(List.of(gun(0,0,14))).risk(Team.sharded,2,0,Blocks.copperWall)==GUN,"target radius");
        check(new DangerMap(List.of(new Zone(Team.crux,0,0,80,false,true,true,32))).risk(Team.sharded,1,0,Blocks.copperWall)==0,"inside minimum range");
        check(!DangerMap.attacks(Blocks.scatter,null)&&DangerMap.attacks(Blocks.duo,null),"native filters");
        check(!DangerMap.attacks(Blocks.parallax,null)&&!DangerMap.attacks(Blocks.segment,null),"tractor and anti-bullet");
        System.out.println("PASS: fog-independent warnings, short arcs, dense and zoomed meshes, team union, spawn footprint, turret filters, combined alerts");
    }
}
