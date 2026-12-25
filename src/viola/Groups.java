package viola;

import java.util.*;
import static viola.Flow.*;

/** A pin freezes a manual group, not every nearby automatic group. */
final class Groups {
    private static final int CELL=12;
    final Map<Integer,Integer> pins=new HashMap<>();
    final Set<Integer> hidden=new HashSet<>();
    final Paste paste=new Paste(this);
    PanelMemory memory;
    private int serial;
    int newId(){return ++serial;}
    void clear(){pins.clear();hidden.clear();paste.clear();serial=0;}
    // Saved IDs are labels, never counters: paste and later F3/F4 need fresh IDs.
    void restorePins(Map<Integer,Integer> saved){
        Map<Integer,Integer> ids=new HashMap<>();
        saved.forEach((key,id)->pins.put(key,ids.computeIfAbsent(id,k->newId())));
    }
    void restore(Cluster c){for(Site s:c.sites){pins.remove(s.key());paste.forget(s);}}
    private void pin(Site s,int id){paste.forget(s);pins.put(s.key(),id);}
    void detach(Site s){
        if(memory!=null)memory.detach(s);
        pin(s,newId());
    }
    void join(Cluster c, Site s){
        if(memory!=null)memory.join(c,s);
        int id=newId();
        for(Site a:c.sites)pin(a,id);
        pin(s,id);
        if(c.hidden)hidden.add(s.key());else hidden.remove(s.key());
    }
    void toggle(Cluster c){
        c.hidden=!c.hidden;
        for(Site s:c.sites)if(c.hidden)hidden.add(s.key());else hidden.remove(s.key());
    }
    private static int root(int[] p,int i){while(i!=p[i]){p[i]=p[p[i]];i=p[i];}return i;}
    private static void union(int[] p,int a,int b){p[root(p,a)]=root(p,b);}
    static boolean near(Site a,Site b,int gap){
        int dx=Math.max(0,Math.max(a.left()-b.left()-b.block.size,b.left()-a.left()-a.block.size));
        int dy=Math.max(0,Math.max(a.bottom()-b.bottom()-b.block.size,b.bottom()-a.bottom()-a.block.size));
        return dx*dx+dy*dy<=gap*gap;
    }
    static mindustry.world.Block displayType(mindustry.world.Block block){
        return block==mindustry.content.Blocks.largeSolarPanel?mindustry.content.Blocks.solarPanel:block;
    }
    private static boolean matches(Site a, Site b){
        if(a.factory||b.factory)return a.factory&&b.factory&&displayType(a.block)==displayType(b.block);
        // An automatic group must have the same set of products, not just a shared by-product.
        int count=0;
        for(Line l:a.lines)if(!l.input){
            count++;boolean found=false;
            for(Line r:b.lines)if(!r.input&&r.resource==l.resource){found=true;break;}
            if(!found)return false;
        }
        if(count==0)return false;
        for(Line l:b.lines)if(!l.input)count--;
        return count==0;
    }
    List<Cluster> group(List<Site> sites,int gap){
        int n=sites.size();int[] parent=new int[n],seen=new int[n];
        Map<Integer,List<Integer>> bins=new HashMap<>();Map<Integer,Integer> first=new HashMap<>();
        for(int i=0;i<n;i++){
            Site s=sites.get(i); parent[i]=i;
            Integer pin=pins.get(s.key());if(pin==null)pin=paste.pin(s);
            if(pin!=null){Integer prev=first.putIfAbsent(pin,i);if(prev!=null)union(parent,i,prev);continue;}
            int x=s.left(),y=s.bottom(),r=x+s.block.size-1,t=y+s.block.size-1,d=gap+1;
            for(int u=Math.max(0,x-d)/CELL;u<=(r+d)/CELL;u++)for(int v=Math.max(0,y-d)/CELL;v<=(t+d)/CELL;v++){
                List<Integer> bucket=bins.get((u<<16)|v);if(bucket==null)continue;
                for(int j:bucket){if(seen[j]==i+1)continue;seen[j]=i+1;
                    Site other=sites.get(j);if(near(s,other,gap)&&matches(s,other))union(parent,i,j);
                }
            }
            for(int u=x/CELL;u<=r/CELL;u++)for(int v=y/CELL;v<=t/CELL;v++)
                bins.computeIfAbsent((u<<16)|v,k->new ArrayList<>()).add(i);
        }
        Map<Integer,Cluster> result=new LinkedHashMap<>();
        for(int i=0;i<n;i++){
            Site s=sites.get(i);Cluster c=result.computeIfAbsent(root(parent,i),k->new Cluster());
            c.sites.add(s);c.hidden|=hidden.contains(s.key());
            accumulate(c,s);
        }
        for(Cluster c:result.values()){
            c.panels.sort(Comparator.comparingInt(p->p.block==null?-1:p.block.id));
            for(Panel p:c.panels){
                p.lines.sort(Comparator.comparingInt(l->l.input?1:0));
                if(p.completed>0)p.efficiency/=p.completed;
            }
        }
        if(memory!=null)memory.resolve(result.values());
        return new ArrayList<>(result.values());
    }
    private static void accumulate(Cluster c,Site s){
        var type=s.factory?s.block:null;
        Panel p=null;
        for(Panel candidate:c.panels)if(displayType(candidate.block)==displayType(type)){
            p=candidate;
            if(type==mindustry.content.Blocks.largeSolarPanel)p.block=type;
            break;
        }
        if(p==null){p=new Panel();p.block=type;c.panels.add(p);}
        if(s.terrain>=0){p.terrain+=s.terrain;p.terrainSites++;}
        boolean live=s.live!=null;
        c.hasGhost|=s.ghost;
        c.built|=live;p.built|=live;p.planned|=!live;
        c.powerIn+=s.powerIn;c.powerOut+=s.powerOut;p.heat+=s.heat;
        if(live){
            c.actualPowerIn+=s.actualPowerIn;c.actualPowerOut+=s.actualPowerOut;p.actualHeat+=s.actualHeat;
            float work=s.work;
            if(work<0)for(Line l:s.lines)if(!l.input){work=l.efficiency();break;}
            p.efficiency+=Math.min(1,Math.max(0,work));p.completed++;
        }
        for(Line l:s.lines){add(p.lines,l,live);add(c.totals,l,live);}
    }
    private static void add(List<Line> lines,Line l,boolean live){
        float normal=l.supplied?l.accelerated:l.normal;
        float capacity=live?(l.capacity>0?l.capacity:normal):0;
        int i=0;Line r=null;
        for(;i<lines.size();i++){
            Line candidate=lines.get(i);
            if(candidate.resource==l.resource&&candidate.input==l.input){r=candidate;break;}
        }
        Line sum=new Line(l.resource,l.input,(r==null?0:r.normal)+normal,(r==null?0:r.accelerated)+l.accelerated,
            (r==null?0:r.actual)+(live?l.actual:0),(r==null||r.supplied)&&l.supplied);
        sum.capacity=capacity+(r==null?0:r.capacity);
        sum.measured=sum.capacity>0?Math.min(1,sum.actual/sum.capacity):0;
        if(r==null)lines.add(sum);else lines.set(i,sum);
    }
}
