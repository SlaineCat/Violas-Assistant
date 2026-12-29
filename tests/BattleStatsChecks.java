package viola;

import arc.Events;
import arc.struct.Seq;
import mindustry.Vars;
import mindustry.ai.types.CommandAI;
import mindustry.core.*;
import mindustry.game.EventType.*;
import mindustry.game.Team;
import mindustry.game.FogControl;
import mindustry.gen.*;
import mindustry.world.blocks.storage.CoreBlock;

final class BattleStatsChecks {
    private static final Team own=Team.sharded;
    private static CoreBlock block;
    private static final class Ally extends UnitEntity {
        boolean added=true,hidden;
        CommandAI ai;
        Ally(float hp,float x){this.health=hp;maxHealth=100;this.x=x;team=own;}
        @Override public boolean isAdded(){return added;}
        @Override public boolean inFogTo(Team team){return hidden;}
        @Override public CommandAI controller(){return ai;}
    }
    private static final class Shot extends Bullet {
        Shot(Unit unit,float damage){owner=unit;team=unit.team;this.damage=damage;}
    }
    private static final class Target extends Building {
        Target(){attach(this,1);}
        @Override public boolean inFogTo(Team team){return Vars.state.rules.fog;}
    }
    private static Building attach(Building b,int x){
        b.team=Team.crux;b.health=b.maxHealth=100;b.block=block;
        b.tile=new mindustry.world.Tile(x,0);b.tile.build=b;return b;
    }
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void eq(float value,float expected){
        check(Math.abs(value-expected)<.0001f,value+" != "+expected);
    }
    private static BattleStats.View frame(BattleStats stats,double tick,Unit... units){
        stats.update(Seq.with(units),own,tick,true);
        return stats.view();
    }
    private static void hit(Unit victim,Bullet shot){Events.fire(new UnitDamageEvent().set(victim,shot));}

    private static void roster(BattleStats s){
        Ally a=new Ally(50,0),b=new Ally(20,8),c=new Ally(15,16),enemy=new Ally(20,0);
        enemy.team=Team.crux;
        var first=frame(s,0,a,b,a,enemy,c);
        check(first.count()==3&&first.low().length==2,"own, distinct and strictly under half");
        eq(first.low()[0],.15f);eq(first.low()[1],.2f);
        eq(first.hp(),85);eq(first.max(),300);eq(first.taken(),0);
        Unit[] large=new Unit[160];
        for(int i=0;i<large.length;i++)large[i]=new Ally(49-i%48,32);
        var many=frame(s,1,large);
        check(many.low().length==160,"no truncation");
        for(int i=1;i<160;i++)check(many.low()[i]>=many.low()[i-1],"sorted");
        eq(first.low()[0],.15f);
        s.reset();check(s.view()==null,"reset hides view");
    }

    private static void history(BattleStats s){
        Ally a=new Ally(100,0),b=new Ally(100,32),c=new Ally(60,56),far=new Ally(100,3000);
        frame(s,0,a,b);
        a.health=70;b.health=88;
        var v=frame(s,1,a,b,c);
        eq(v.taken(),42);eq(v.incomingDps(),14);eq(v.hp(),218);
        a.health=95;
        v=frame(s,1,a);
        eq(v.taken(),42);eq(v.incomingDps(),10);
        b.health=79;
        s.update(null,own,20,false);
        check(s.view()==null,"outside command");
        check(frame(s,21)==null,"deselected is not wiped");
        v=frame(s,21,c);eq(v.taken(),51);eq(v.incomingDps(),0);
        v=frame(s,22,far);eq(v.taken(),0);
        far.health=60;
        v=frame(s,23,b,far);eq(v.taken(),91);eq(v.incomingDps(),61/3f);
        v=frame(s,181,b);eq(v.taken(),51);eq(v.incomingDps(),3);
        v=frame(s,200,b);eq(v.incomingDps(),0);
        eq(frame(s,3619,a).taken(),51);
        eq(frame(s,3620,a).taken(),0);
        a.health-=5;eq(frame(s,3621,a).taken(),5);
        a.health-=6;eq(frame(s,7221,a).taken(),6);
        s.reset();
    }

    private static void deaths(BattleStats s){
        Ally a=new Ally(60,0),b=new Ally(100,8),cargo=new Ally(100,20);
        frame(s,0,a,b,cargo);
        cargo.added=false;
        var v=frame(s,1,a,b);
        eq(v.deaths(),0);eq(v.taken(),0);
        a.dead=true;a.health=-300;
        Events.fire(new UnitDestroyEvent(a));Events.fire(new UnitDestroyEvent(a));
        v=frame(s,2,b);eq(v.deaths(),1);eq(v.taken(),60);eq(v.incomingDps(),0);
        b.health=0;b.dead=true;
        v=frame(s,3);
        check(v.wiped()&&v.count()==0&&v.deaths()==2,"dead flag without destroy event");
        eq(v.taken(),160);
        s.update(null,own,4,false);check(s.view()==null,"hidden wipe");
        check(frame(s,302.9).wiped()&&frame(s,303)==null,"five seconds");
        cargo.added=true;frame(s,310,cargo);cargo.added=false;
        check(frame(s,311)==null,"pickup is not death");
        s.reset();
    }

    private static void objectives(BattleStats s){
        Ally a=new Ally(100,0),b=new Ally(100,32),reinforcement=new Ally(100,32);
        a.ai=new CommandAI();b.ai=new CommandAI();
        a.ai.attackTarget=attach(block.new CoreBuild(),2);b.ai.attackTarget=attach(block.new CoreBuild(),3);
        reinforcement.ai=a.ai;
        frame(s,0,a,b);
        a.health=85;b.health=70;
        eq(frame(s,1,a,b).taken(),45);
        eq(frame(s,2,reinforcement).taken(),15);
        eq(frame(s,3,b).taken(),30);
        s.reset();
    }

    // Exercise the real optional event class without introducing a compile dependency on X.
    private static boolean change(Healthc victim,Entityc source,float amount,boolean splash){
        try{
            var type=Class.forName("mindustryX.events.HealthChangedEvent");
            Object event=type.getConstructor().newInstance();
            type.getField("entity").set(event,victim);
            type.getField("source").set(event,source);
            type.getField("isSplash").setBoolean(event,splash);
            type.getField("amount").setFloat(event,amount);
            Events.fire(event);
            return true;
        }catch(ClassNotFoundException e){return false;}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static void events(BattleStats s){
        Ally a=new Ally(100,0),b=new Ally(100,20),enemy=new Ally(100,24);
        enemy.team=Team.crux;
        Shot shot=new Shot(a,40),hostile=new Shot(enemy,40);
        frame(s,0,a,b);
        a.health=80;
        boolean x=change(a,hostile,20,false);
        hit(a,hostile);hit(a,hostile);
        a.health=95;change(a,null,-15,false);
        enemy.health=75;
        change(enemy,enemy,25,false);hit(enemy,shot);hit(enemy,shot);
        enemy.health=55;shot.damage=20;
        change(enemy,shot,20,true);hit(enemy,shot);
        Target tower=new Target();tower.health=80;
        change(tower,shot,20,false);Events.fire(new BuildDamageEvent().set(tower,shot));
        var v=frame(s,1,a,b);
        eq(v.taken(),20);eq(v.dealt(),65);eq(v.outgoingDps(),65/3f);
        check(v.estimated()!=x,"X exact / vanilla estimated");
        eq(frame(s,1,b).outgoingDps(),0);
        enemy.hidden=true;enemy.health=45;shot.damage=10;
        change(enemy,shot,10,true);hit(enemy,shot);
        tower.tile.build=null;tower.health=70;Events.fire(new BuildDamageEvent().set(tower,shot));
        enemy.added=false;enemy.health=40;hit(enemy,shot);enemy.added=true;enemy.health=45;
        eq(frame(s,2,a).dealt(),75);
        enemy.dead=true;enemy.health=-55;shot.damage=100;
        change(enemy,enemy,100,false);hit(enemy,shot);
        v=frame(s,3,a);eq(v.dealt(),120);eq(v.outgoingDps(),120/3f);
        v=frame(s,181,a);eq(v.outgoingDps(),55/3f);
        v=frame(s,183,a);eq(v.outgoingDps(),0);
        v=frame(s,0,a);eq(v.dealt(),0);eq(v.taken(),0);
        s.update(Seq.with((Unit)a),Team.crux,1,true);check(s.view()==null,"team change");
        System.out.println("BattleStats checks passed, X health events: "+x);
    }
    static void run(){
        BattleStats s=new BattleStats();
        s.install();s.install();
        try{
            roster(s);history(s);deaths(s);objectives(s);events(s);
            Vars.state.rules.fog=true;
            for(var control:new FogControl[]{null,new FogControl()}){
                Vars.fogControl=control;s.reset();objectives(s);events(s);
            }
        }finally{s.reset();}
    }
    public static void main(String[] args){
        Vars.headless=true;
        Vars.content=new ContentLoader();Vars.state=new GameState();
        block=new CoreBlock("battle-stats-check");
        run();
    }
}
