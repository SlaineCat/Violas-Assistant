package viola;

import arc.Core;
import mindustry.content.*;
import mindustry.gen.Building;
import mindustry.type.Item;
import mindustry.world.Block;
import mindustry.world.blocks.defense.*;
import mindustry.world.consumers.ConsumeItems;

/** Explicit opt-in by recipe, not by storage capacity (e.g. a vault is never a destination). */
final class CourierGoods {
    private CourierGoods(){}
    static String key(Block b){
        if(b==Blocks.overdriveDome)return "va-courier-dome";
        if(b==Blocks.overdriveProjector)return "va-courier-speed";
        if(b==Blocks.mender)return "va-courier-mender";
        if(b==Blocks.mendProjector)return "va-courier-mend";
        if(b==Blocks.forceProjector)return "va-courier-force";
        return null;
    }
    static boolean supports(Block b){return b!=null&&key(b)!=null;}
    static boolean supports(Block b,Item item){
        return supports(b)&&(item==Items.silicon?(b==Blocks.overdriveDome||b==Blocks.mender):item==Items.phaseFabric&&b!=Blocks.mender);
    }
    static boolean enabled(Building b,Item item){
        return b!=null&&b.isValid()&&b.enabled&&b.items!=null&&b.allowDeposit()&&supports(b.block,item)
            &&Core.settings.getBool(key(b.block),true)&&b.block.consumesItem(item);
    }
    static float period(Building b,Item item){
        float ticks=b.block instanceof OverdriveProjector o?o.useTime:b.block instanceof MendProjector m?m.useTime:
            b.block instanceof ForceProjector f?f.phaseUseTime:0;
        for(var c:b.block.consumers)if(c instanceof ConsumeItems items){
            for(var stack:items.items)if(stack.item==item&&stack.amount>0)
                return ticks/(Math.max(.01f,b.timeScale())*stack.amount);
        }
        return 0;
    }
}
