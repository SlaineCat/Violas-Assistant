package viola;

import java.util.*;
import mindustry.ctype.UnlockableContent;
import mindustry.gen.Building;
import mindustry.world.Block;

/** Rates are per game second. Providers must not change the world. */
public final class Flow {
    private Flow(){}
    public interface Provider {
        boolean supports(Block block);
        void sample(Site site, List<Line> out);
    }
    public static final class Site {
        public final int x,y,rotation;
        public final Block block;
        public final Building live;
        public float boost=1;
        public float powerIn,powerOut,actualPowerIn,actualPowerOut,heat,actualHeat,work=-1;
        public boolean factory,electricOnly;
        boolean ghost; // Both construction and virtual plans have live == null.
        public float terrain=-1;
        public Object config;
        public final List<Line> lines=new ArrayList<>();
        public Site(int x,int y,int rotation,Block block,Building live){
            this.x=x; this.y=y; this.rotation=rotation; this.block=block; this.live=live;
        }
        public int key(){return arc.math.geom.Point2.pack(x,y);}
        public int left(){return x-(block.size-1)/2;}
        public int bottom(){return y-(block.size-1)/2;}
    }
    public static final class Line {
        public final UnlockableContent resource;
        public final boolean input,supplied;
        public final float normal,accelerated,actual;
        public Line(UnlockableContent resource,boolean input,float normal,float accelerated,float actual,boolean supplied){
            this.resource=Objects.requireNonNull(resource); this.input=input; this.normal=normal;
            this.accelerated=accelerated; this.actual=actual; this.supplied=supplied;
        }
        float measured=-1,capacity;
        public float efficiency(){return measured>=0?measured:normal>0?actual/normal:0;}
    }
    public static final class Panel {
        public Block block;
        public final List<Line> lines=new ArrayList<>();
        public float heat,actualHeat,efficiency,terrain;
        public int terrainSites;
        public boolean built,planned;
        int completed;
    }
    public static final class Cluster {
        public final List<Panel> panels=new ArrayList<>();
        public float powerIn,powerOut,actualPowerIn,actualPowerOut;
        public boolean built;
        public final List<Site> sites=new ArrayList<>();
        public final List<Line> totals=new ArrayList<>();
        public boolean hidden;
        boolean hasGhost;
        float panelAlpha(float nearby){return hasGhost?1f:nearby;}
    }
}
