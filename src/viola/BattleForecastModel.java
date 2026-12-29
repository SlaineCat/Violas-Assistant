package viola;

/** Independent of game state. Distances in world units, time in seconds. The core is at (0,0). */
final class BattleForecastModel {
    static final int limit=180;
    enum Mode {
        rush(.70f),clear(.86f),edge(.97f);
        final float spacing;
        Mode(float spacing){this.spacing=spacing;}
    }
    record Squad(int count,float hp,float x,float y,float speed,float range,float dps,float radius,float[] fraction){
        Squad(int count,float hp,float x,float y,float speed,float range,float dps){
            this(count,hp,x,y,speed,range,dps,4,new float[]{1,1,1});
        }
    }
    record Gun(float x,float y,float range,float min,float hp,float[] incoming,float[] outgoing){}
    record Arrival(float after,float[] incoming){}
    record Result(boolean taken,int seconds,float loss){}

    record Field(Squad[] squads,Gun[] guns,Arrival[] arrivals,float health,float shield,float repair,float maxHealth){
        Field(Squad[] squads,Gun[] guns,Arrival[] arrivals,float health,float shield,float repair){
            this(squads,guns,arrivals,health,shield,repair,health);
        }
        int count(){int n=0;for(var s:squads)n+=s.count;return n;}
        int ceiling(){return Math.max(64,count()*4);}
        // Probe equivalent formations, not a prescription to build fractional units of each type.
        int need(Mode mode,float reserve){
            int lo=1,hi=ceiling(),best=0;
            while(lo<=hi){
                int n=(lo+hi)>>>1;
                var r=fight(mode,n);
                if(r.taken&&r.loss<=1-reserve){best=n;hi=n-1;}else lo=n+1;
            }
            return best;
        }
        Result fight(Mode mode,int n){
            int size=squads.length;
            float[] x=new float[size],y=new float[size],hp=new float[size],hits=new float[size];
            float[] left=new float[guns.length];
            float scale=(float)n/count(),total=0,remaining=0,core=health,barrier=shield;
            for(int i=0;i<size;i++){
                var s=squads[i];x[i]=s.x;y[i]=s.y;total+=hp[i]=s.hp*s.count*scale;
            }
            for(int g=0;g<guns.length;g++)left[g]=guns[g].hp;
            int target=mode==Mode.rush?guns.length:0;
            for(int tick=1;tick<=limit;tick++){
                while(target<guns.length&&left[target]<=0)target++;
                Gun aim=target==guns.length?null:guns[target];
                float damage=0;
                for(int i=0;i<size;i++){
                    if(hp[i]<=0)continue;
                    var s=squads[i];
                    float dx=(aim==null?0:aim.x)-x[i],dy=(aim==null?0:aim.y)-y[i];
                    float dist=(float)Math.sqrt(dx*dx+dy*dy);
                    float stop=s.range*mode.spacing;
                    float step=Math.min(Math.max(mode==Mode.edge?-s.speed:0,dist-stop),s.speed);
                    if(dist>0){x[i]+=dx*step/dist;y[i]+=dy*step/dist;}
                    if(dist-step<=s.range){
                        // One damaged survivor still shoots. Larger groups lose fire as bodies drop.
                        float shooters=Math.min(s.count*scale,(float)Math.ceil(hp[i]/s.hp));
                        damage+=shooters*(aim==null?s.dps:aim.outgoing[i])*s.fraction[mode.ordinal()]*(mode==Mode.edge?.72f:1);
                    }
                    hits[i]=0;
                }
                // Resolve both volleys before removing a gun or a squad. A gun only fires once.
                for(int g=0;g<guns.length;g++)if(left[g]>0){
                    var gun=guns[g];float nearest=Float.MAX_VALUE,power=0;int victim=-1;
                    for(int i=0;i<size;i++)if(hp[i]>0&&gun.incoming[i]>0){
                        float dx=x[i]-gun.x,dy=y[i]-gun.y,d2=dx*dx+dy*dy;
                        if(d2>=nearest||d2<gun.min*gun.min)continue;
                        // Small margin for imperfect spacing and splash around the firing line.
                        float reach=gun.range+squads[i].radius,margin=reach+16;
                        if(d2>margin*margin)continue;
                        nearest=d2;victim=i;
                        power=gun.incoming[i]*(d2>reach*reach?.15f:mode==Mode.edge?.8f:1);
                    }
                    if(victim>=0)hits[victim]+=power;
                }
                for(var a:arrivals)if(tick>=a.after){
                    for(int i=0;i<size;i++)if(hp[i]>0&&a.incoming[i]>0){hits[i]+=a.incoming[i];break;}
                }
                remaining=0;
                for(int i=0;i<size;i++)remaining+=hp[i]=Math.max(0,hp[i]-hits[i]);
                if(aim!=null)left[target]-=damage;
                else{
                    float absorbed=Math.min(barrier,damage);barrier-=absorbed;
                    core-=damage-absorbed;
                }
                if(core>0)core=Math.min(maxHealth,core+repair);
                if(core<=0||remaining<=0||tick==limit)return new Result(core<=0,tick,1-remaining/total);
            }
            throw new AssertionError();
        }
    }
}
