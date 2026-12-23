package viola;

import java.util.*;
import java.io.*;
import static viola.Flow.*;
import static mindustry.content.Blocks.*;

/** Optional computation-only microbenchmark; excludes scanning and drawing. */
public final class Bench {
    public static void main(String[] args)throws Exception{
        FactoryChecks.main(args);
        int n=1000;
        var buildings=new mindustry.gen.Building[n];
        for(int i=0;i<n;i++){
            var b=FactoryChecks.building(multiPress);buildings[i]=b;b.efficiency=.5f;b.power.status=.5f;b.shouldConsumePower=true;
        }
        var g=new Groups();var h=new History();
        for(int interval:new int[]{10,60}){
            long[] measured=new long[200];long sum=0;int consumed=0;
            for(int i=-150;i<measured.length;i++){
                long start=System.nanoTime();List<Site> sites=new ArrayList<>(n);
                for(int j=0;j<n;j++){
                    var site=new Site(4+(j%40)*4,4+(j/40)*4,0,multiPress,buildings[j]);
                    FactoryChecks.factories.sample(site,site.lines);Factories.utilities(site);sites.add(site);
                }
                h.record(sites,1,interval*5);h.apply(sites,interval*5);
                var clusters=g.group(sites,3);consumed+=clusters.get(0).panels.size();
                if(i>=0){measured[i]=System.nanoTime()-start;sum+=measured[i];}
            }
            Arrays.sort(measured);var bytes=new ByteArrayOutputStream();h.write(new DataOutputStream(bytes));
            System.out.printf(Locale.ROOT,"%d presses, %ds: per sample median %.3f ms, average %.3f ms, p95 %.3f ms; snapshot %d bytes, check %d%n",n,interval,measured[100]/1e6,sum/2e8,measured[189]/1e6,bytes.size(),consumed);
        }
    }
}
