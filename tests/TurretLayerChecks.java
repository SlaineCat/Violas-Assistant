package viola;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureAtlas;
import arc.math.geom.Rect;
import java.util.*;
import mindustry.game.Team;
import viola.DangerMap.Zone;

/** Exercise the actual Arc batch path without starting a client or requiring GL. */
final class TurretLayerChecks {
    private static final Rect view=new Rect(-100,-100,6000,6000);
    private static Zone ring(float x,float y,float r,float min){
        return new Zone(Team.crux,x,y,r,false,true,true,min);
    }
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static boolean inside(float[] q,double x,double y){
        for(int i=0;i<24;i+=6){
            int j=(i+6)%24;
            if((q[j]-q[i])*(y-q[i+1])<(q[j+1]-q[i+1])*(x-q[i]))return false;
        }
        return true;
    }
    private static double distance(Zone z,double x,double y){return Math.hypot(z.x()-x,z.y()-y);}
    private static boolean covered(Zone z,double d,double margin){return d<z.radius()-margin && (z.min()==0||d>z.min()+margin);}
    private static void outlines(ThreatChecks.Capture batch){
        var a=ring(4096,4096,240,60);
        var layer=new TurretLayer(List.of(a,a));
        layer.drawEdges(view,12,Color.red);
        double length=0;
        for(var q:batch.quads)length+=Math.hypot(q[0]+q[6]-q[12]-q[18],q[1]+q[7]-q[13]-q[19])/2;
        check(Math.abs(length-2*Math.PI*300)<.3,"missing or duplicated blind spot outline");
        batch.quads.clear();
        layer.draw(new Rect(4090,4090,12,12),12,Color.red,.3f);
        check(batch.quads.isEmpty(),"inside blind spot");
        layer.draw(new Rect(4200,4090,12,12),12,Color.red,.3f);
        check(!batch.quads.isEmpty(),"visible fill when edges are off screen");
        batch.quads.clear();
        new TurretLayer(List.of(a,ring(4336,4336,239,0),ring(4336,3856,239,0))).drawEdges(view,2,Color.red);
        int seam=0;
        for(var q:batch.quads){
            for(int i=0;i<24;i+=6){
                int j=(i+6)%24;
                check(Math.hypot(q[j]-q[i],q[j+1]-q[i+1])<17,"spike on short arc");
            }
            if(Math.abs(q[0]-4335.59)<.01&&Math.abs(q[1]-4096)<2)seam++;
        }
        check(seam==2,"missing short arc across zero degrees: "+seam);
        batch.quads.clear();
    }
    private static void verify(ThreatChecks.Capture batch,List<Zone> zones){
        var source=new ArrayList<>(zones);
        var layer=new TurretLayer(source);source.clear();
        var q=batch.quads;q.clear();
        layer.drawFill(view,12,Color.red,.35f);
        var random=new Random(720);
        for(int i=0;i<3500;i++){
            double x=random.nextDouble()*430-65,y=random.nextDouble()*430-65;
            boolean yes=false,no=true;
            for(var z:zones){
                double d=distance(z,x,y);
                yes|=covered(z,d,.04);no&=!covered(z,d,-.04);
            }
            int count=0;
            for(var v:q)if(inside(v,x,y))count++;
            check(count<=1 && (!yes||count==1) && (!no||count==0),"wrong coverage at "+x+","+y+": "+count);
        }
        for(var v:q)check(Math.abs((Float.floatToRawIntBits(v[2])>>>24)/255f-.35)<.01,"wrong fill alpha");
        q.clear();layer.draw(view,12,Color.red,0);
        check(!q.isEmpty(),"no outline");
        for(var v:q){
            check(Math.abs((Float.floatToRawIntBits(v[2])>>>24)/255f-.9)<.01,"not edge-only");
            double x=(v[0]+v[6]+v[12]+v[18])/4,y=(v[1]+v[7]+v[13]+v[19])/4;
            boolean boundary=false;
            for(var z:zones){
                double d=distance(z,x,y);
                check(!covered(z,d,.04),"internal edge");
                boundary|=Math.abs(d-z.radius())<.04 || z.min()>0&&Math.abs(d-z.min())<.04;
            }
            check(boundary,"spurious join");
        }
        q.clear();layer.draw(new Rect(-10000,-10000,2,2),12,Color.red,.5f);
        check(q.isEmpty(),"offscreen mesh");
    }
    static void run(){
        var oldBatch=Core.batch;var oldAtlas=Core.atlas;var batch=new ThreatChecks.Capture();
        try{
            Core.batch=batch;Core.atlas=new TextureAtlas(){{white=new AtlasRegion();}};
            Draw.color(Color.blue,.63f);float old=Draw.getColorPacked();
            outlines(batch);
            var a=ring(120,120,120,60);
            verify(batch,List.of(ring(120,240,80,0),ring(120,80,80,0)));
            verify(batch,List.of(a,a,ring(120,120,100,80)));
            verify(batch,List.of(a,ring(120,120,60,25),ring(120,120,12,0)));
            verify(batch,List.of(a,ring(120,120,120,0),ring(300,120,60,0)));
            verify(batch,List.of(a,ring(165,120,120,60),ring(120,195,60,40)));
            var random=new Random(720);var zones=new ArrayList<Zone>();
            for(int i=0;i<50;i++)zones.add(ring(random.nextInt(300),random.nextInt(300),28+random.nextInt(36),random.nextInt(28)));
            verify(batch,zones);
            zones.clear();
            for(int i=0;i<1600;i++)zones.add(ring(3000+i%40*8,3000+i/40*8,240,70));
            var layer=new TurretLayer(zones);
            layer.draw(view,12,Color.red,.35f);
            int size=batch.quads.size();check(size>0&&size<5000,"dense mesh not reduced: "+size);
            batch.quads.clear();layer.draw(view,12,Color.red,.35f);
            check(size==batch.quads.size(),"unstable cached geometry");
            check(Draw.getColorPacked()==old,"draw state leaked");
            System.out.println("PASS: annular union, blind spots, alpha, state, culling; 1600 dense turrets: "+size+" quads");
        }finally{Core.batch=oldBatch;Core.atlas=oldAtlas;}
    }
    public static void main(String[] args){run();}
}
