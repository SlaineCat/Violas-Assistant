package viola;

import arc.scene.ui.layout.Table;
import mindustry.content.*;
import mindustry.game.Rules;
import mindustry.type.Item;
import mindustry.world.blocks.ItemSelection;
import mindustry.world.blocks.campaign.*;
import static mindustry.Vars.*;

/** The vanilla custom-game pad is an infinite source. Meter its native landings in challenge worlds only. */
final class ChallengeImports {
    static final int maxRate=2_000_000;
    static boolean claim(Rules rules,Item item,double tick,int amount){
        // Only 0.6.0 saves carry the unsuffixed, shared rate key.
        String suffix=rules.tags.containsKey(ChallengePlan.rateKey)?"":"."+item.name;
        int perMinute=rules.tags.getInt(ChallengePlan.rateKey+suffix,0);
        if(perMinute<=0||amount<=0)return false;
        String key=ChallengePlan.key+"last"+suffix;
        double last;
        try{last=Double.parseDouble(rules.tags.get(key,"0"));}
        catch(NumberFormatException badTime){last=Double.NaN;}
        if(!Double.isFinite(last)||last<0||last>tick){
            rules.tags.put(key,Double.toString(tick));return false;
        }
        double period=amount*3600d/perMinute;
        if(tick-last<period)return false;
        // No stockpile while the receiver is idle. Pads receiving the same item share one schedule.
        rules.tags.put(key,Double.toString(tick));return true;
    }
    static void install(){
        var pad=(LandingPad)Blocks.landingPad;var original=pad.buildType;
        pad.buildType=()->state!=null&&state.rules.planet==Planets.serpulo&&ChallengePlan.sector(state.rules)!=null?
            new Receiver(pad):original.get();
    }
    private static final class Receiver extends LandingPad.LandingPadBuild {
        Receiver(LandingPad pad){pad.super();}
        private boolean ours(){return team==state.rules.defaultTeam&&ChallengePlan.sector(state.rules)!=null;}
        @Override public boolean accessible(){return ours()||super.accessible();}
        @Override public void buildConfiguration(Table t){
            if(!ours()){super.buildConfiguration(t);return;}
            ItemSelection.buildTable(block,t,content.items().select(i->ChallengePlan.known(state.rules,i)),()->config,this::configure);
        }
        @Override public void updateTile(){
            if(ours()&&config!=null&&arriving==null&&cooldown<=delta()/((LandingPad)block).cooldownTime){
                // Do not let the native fake-pad path dispatch a landing before the next allowance.
                if(net.client()||efficiency<=0||items.total()!=0||!ChallengePlan.known(state.rules,config)||
                    !claim(state.rules,config,state.tick,block.itemCapacity))cooldown=delta()/((LandingPad)block).cooldownTime+.001f;
            }
            super.updateTile();
        }
    }
}
