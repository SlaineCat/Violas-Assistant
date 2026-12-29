package viola;

import arc.math.geom.Point2;
import arc.math.geom.Rect;
import arc.struct.IntMap;
import java.util.*;
import static mindustry.Vars.tilesize;

/** Local warning labels only. Never join production data or move a seed along a chain of plans. */
final class WarningGroups {
    private static final int radius=10,cell=7;
    private final IntMap<Group> bins=new IntMap<>();
    final List<Group> groups=new ArrayList<>();

    static final class Group {
        final Flow.Cluster outline=new Flow.Cluster();
        Flow.Site seed;
        int flags,order;
        boolean hosted;

        boolean near(Rect bounds){
            float dx=Math.abs(bounds.x+bounds.width/2-seed.x*tilesize);
            float dy=Math.abs(bounds.y+bounds.height/2-seed.y*tilesize);
            return dx*dx+dy*dy<=radius*radius*tilesize*tilesize;
        }
    }

    void clear(){bins.clear();groups.clear();}

    void collect(Collection<Threats.Alert> alerts){
        bins.clear();
        int used=0;
        for(var alert:alerts){
            var s=alert.site;
            // A cell's diagonal is shorter than the radius, so it holds at most one seed.
            // Only probe bins touched by the search square (at most 4 x 4).
            int left=Math.floorDiv(s.x-radius,cell),right=Math.floorDiv(s.x+radius,cell);
            int bottom=Math.floorDiv(s.y-radius,cell),top=Math.floorDiv(s.y+radius,cell);
            Group nearest=null;
            int best=radius*radius+1;
            for(int i=left;i<=right;i++)for(int j=bottom;j<=top;j++){
                Group g=bins.get(Point2.pack(i,j));
                if(g==null)continue;
                int dx=g.seed.x-s.x,dy=g.seed.y-s.y,d=dx*dx+dy*dy;
                // Equal distances follow plan order, independent of which bin is visited first.
                if(d<best||d==best&&nearest!=null&&g.order<nearest.order){best=d;nearest=g;}
            }
            if(nearest==null){
                if(used==groups.size())groups.add(new Group());
                nearest=groups.get(used);nearest.order=used++;
                nearest.seed=s;nearest.flags=0;nearest.hosted=false;nearest.outline.sites.clear();
                bins.put(Point2.pack(Math.floorDiv(s.x,cell),Math.floorDiv(s.y,cell)),nearest);
            }
            nearest.flags|=alert.flags;
            alert.group=nearest;alert.covered=false;
        }
        if(used<groups.size())groups.subList(used,groups.size()).clear();
    }
}
