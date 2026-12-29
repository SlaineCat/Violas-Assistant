package viola;

import arc.struct.LongMap;
import java.util.*;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Groups;
import mindustry.gen.Unit;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.defense.turrets.BaseTurret.BaseTurretBuild;
import mindustry.world.blocks.defense.turrets.Turret.TurretBuild;
import static mindustry.Vars.*;
import static viola.BattleTargets.enemy;

/** Game-thread view, independent of the range overlay. Do not retain guns across updates. */
final class BattleFire {
    record Gun(Building building,float x,float y,float range,float minRange){}

    // Index the extent, not the center: a point lookup visits just one bucket. Keep unusually
    // long-range modded weapons out of the grid rather than allocating an unbounded rectangle.
    private static final int cellSize=256, padding=96;
    private static final class Index<T> {
        final LongMap<ArrayList<T>> cells=new LongMap<>();
        final ArrayList<T> wide=new ArrayList<>();
        final ArrayList<ArrayList<T>> pool=new ArrayList<>();
        int used;
        void clear(){
            for(int i=0;i<used;i++)pool.get(i).clear();
            used=0;cells.clear();wide.clear();
        }
        static int cell(float p){return (int)Math.floor(p/cellSize);}
        static long key(int i,int j){return ((long)i<<32)|(j&0xffffffffL);}
        ArrayList<T> at(float x,float y){return cells.get(key(cell(x),cell(y)));}
        void add(T obj,float x,float y,float range){
            if(!(range>0)||!Float.isFinite(range))return;
            float r=range+padding;
            if(r>8*cellSize){wide.add(obj);return;}
            int left=cell(x-r),right=cell(x+r),bottom=cell(y-r),top=cell(y+r);
            for(int i=left;i<=right;i++)for(int j=bottom;j<=top;j++){
                long key=key(i,j);var bucket=cells.get(key);
                if(bucket==null){
                    if(used==pool.size())pool.add(new ArrayList<>());
                    cells.put(key,bucket=pool.get(used++));
                }
                bucket.add(obj);
            }
        }
    }
    private final Index<Gun> forts=new Index<>();
    private final Index<Unit> forces=new Index<>();
    private final ArrayList<BaseTurretBuild> candidates=new ArrayList<>();
    private final ArrayList<Gun> known=new ArrayList<>();
    private final List<Gun> view=Collections.unmodifiableList(known);
    private Team own;
    private Object tiles;
    private double last,scan,move;
    private int buildings,units,pausedFrames;
    private int revision;
    int revision(){return revision;}

    void reset(){
        revision++;
        localGuns.clear();own=null;tiles=null;last=scan=move=Double.NEGATIVE_INFINITY;buildings=units=-1;pausedFrames=0;
        known.clear();candidates.clear();forts.clear();forces.clear();
    }
    void update(Team team,double tick){
        if(team==null||state==null||state.rules==null||world==null||world.tiles==null||!Double.isFinite(tick)){
            reset();return;
        }
        if(team!=own||tiles!=world.tiles||tick<last)reset();
        // Same-count replacements can arrive while ticks are frozen.
        if(tick!=last)pausedFrames=0;
        else if(++pausedFrames>=30){scan=move=tick;pausedFrames=0;}
        own=team;tiles=world.tiles;last=tick;
        int count=Groups.build==null?0:Groups.build.size();
        if(buildings!=count||tick>=scan){
            buildings=count;scan=tick+30;candidates.clear();
            for(int i=0;i<count;i++)if(Groups.build.index(i) instanceof BaseTurretBuild b)candidates.add(b);
        }
        // Recheck ownership, replacement and ammo range even on a paused tick.
        int n=0;boolean changed=false;
        for(int i=0;i<candidates.size();i++){
            var b=candidates.get(i);
            if(!enemy(b,own)||!(b.block instanceof Turret||b.block instanceof TractorBeamTurret))continue;
            float range=((BaseTurret)b.block).range,min=0;
            if(b instanceof TurretBuild tb && b.block instanceof Turret t){
                var p=BattleFireDamage.ammo(tb,t);
                range+=p==null?0:p.rangeChange;min=Math.max(0,t.minRange+(p==null?0:p.minRangeChange));
            }
            if(!(range>0)||!Float.isFinite(range))continue;
            Gun g=n<known.size()?known.get(n):null;
            if(g==null||g.building!=b||g.x!=b.x||g.y!=b.y||g.range!=range||g.minRange!=min){
                var fresh=new Gun(b,b.x,b.y,range,min);
                if(g==null)known.add(fresh);else known.set(n,fresh);
                changed=true;
            }
            n++;
        }
        if(n<known.size()){known.subList(n,known.size()).clear();changed=true;}
        if(changed){
            revision++;
            forts.clear();
            for(int i=0;i<n;i++){var g=known.get(i);forts.add(g,g.x,g.y,g.range);}
        }
        int moving=Groups.unit==null?0:Groups.unit.size();
        if(units!=moving||tick>=move){
            units=moving;move=tick+4;forces.clear();
            for(int i=0;i<moving;i++){
                var u=Groups.unit.index(i);
                if(enemy(u,own))forces.add(u,u.x,u.y,BattleFireDamage.reach(u,false));
            }
        }
    }
    List<Gun> guns(){return view;}
    boolean covers(Gun gun,Unit u){
        if(gun==null||!BattleTargets.live(u)||u.team!=own||!enemy(gun.building,own)||!u.targetable(gun.building.team))return false;
        if(gun.building.block instanceof TractorBeamTurret t)return t.damage>0&&u.checkTarget(t.targetAir,t.targetGround);
        return gun.building.block instanceof Turret t&&u.checkTarget(t.targetAir,t.targetGround)
            &&(t.unitFilter==null||t.unitFilter.get(u));
    }
    boolean targets(Gun gun,Unit u){return dps(gun,u)>0;}
    float dps(Gun gun,Unit target){return covers(gun,target)?BattleFireDamage.turret((BaseTurretBuild)gun.building,target):0;}

    void nearby(float x,float y,float margin,List<Gun> out){
        out.clear();
        if(margin>padding)collect(known,x,y,margin,out);
        else{collect(forts.at(x,y),x,y,margin,out);collect(forts.wide,x,y,margin,out);}
    }
    private void collect(List<Gun> list,float x,float y,float margin,List<Gun> out){
        if(list==null)return;
        for(int i=0;i<list.size();i++){
            var g=list.get(i);float r=g.range+margin;
            if(r>=0&&distance2(g.x-x,g.y-y)<=r*r&&enemy(g.building,own))out.add(g);
        }
    }
    private static float distance2(float dx,float dy){return dx*dx+dy*dy;}
    private final ArrayList<Gun> localGuns=new ArrayList<>();
    // Optional manoeuvres need a clear circle even for an empty or unpowered turret.
    float clearanceRisk(Unit u,float x,float y){
        float margin=u.hitSize*.5f+1.5f;
        nearby(x,y,margin,localGuns);
        for(int i=0;i<localGuns.size();i++){
            Gun g=localGuns.get(i);
            float outer=g.range+margin,inner=g.minRange-margin,d=distance2(x-g.x,y-g.y);
            if(d<=outer*outer&&(inner<=0||d>=inner*inner)&&covers(g,u))return Float.POSITIVE_INFINITY;
        }
        return danger(u,x,y);
    }
    float danger(Unit u,float x,float y){
        if(!BattleTargets.live(u)||own==null||u.team!=own)return 0;
        float radius=Math.max(0,u.hitSize/2);
        return fixed(forts.at(x,y),u,x,y,radius)+fixed(forts.wide,u,x,y,radius)
            +mobile(forces.at(x,y),u,x,y,radius)+mobile(forces.wide,u,x,y,radius);
    }
    private float fixed(List<Gun> list,Unit u,float x,float y,float radius){
        if(list==null)return 0;
        float sum=0;
        for(int i=0;i<list.size();i++){
            var g=list.get(i);float r=g.range+radius,d2=distance2(g.x-x,g.y-y);
            if(d2<=r*r&&d2>=g.minRange*g.minRange)sum+=dps(g,u);
        }
        return sum;
    }
    private float mobile(List<Unit> list,Unit target,float x,float y,float radius){
        if(list==null)return 0;
        float sum=0;
        for(int i=0;i<list.size();i++){
            var u=list.get(i);
            if(enemy(u,own))sum+=BattleFireDamage.weapons(u,target,null,distance2(u.x-x,u.y-y),radius);
        }
        return sum;
    }
    // Static methods take sampled combatants. No global player/team lookup in a forecast.
    static float unitDps(Unit attacker,Unit target){return target==null?0:BattleFireDamage.weapons(attacker,target,null,0,0);}
    static float buildingDps(Unit attacker,Building target){return target==null?0:BattleFireDamage.weapons(attacker,null,target,0,0);}
    static float buildingRange(Unit attacker){return BattleFireDamage.reach(attacker,true);}
}
