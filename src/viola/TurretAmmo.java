package viola;

import arc.graphics.Color;
import arc.math.Mathf;
import mindustry.ctype.UnlockableContent;
import mindustry.entities.bullet.BulletType;
import mindustry.entities.pattern.*;
import mindustry.gen.Building;
import mindustry.graphics.Pal;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.defense.turrets.Turret.TurretBuild;

/** Read-only ammunition snapshot for the hovered building in BattleHud. */
final class TurretAmmo {
    private final StringBuilder label=new StringBuilder(32);
    Color color=Pal.ammo;
    private boolean percentage;
    float fraction;
    int rounds,capacity;
    UnlockableContent ammo;

    boolean read(Building b){
        ammo=null;percentage=false;
        rounds=capacity=0;
        if(b instanceof TurretBuild gun&&b.block instanceof ItemTurret t){
            if(t.ammoPerShot<=0||t.maxAmmo<=0)return false;
            items(gun,t);
            color=Pal.ammo;
            fraction=ratio(gun.totalAmmo,t.maxAmmo);
        }else if(b instanceof PayloadAmmoTurret.PayloadTurretBuild gun&&b.block instanceof PayloadAmmoTurret t){
            if(t.maxAmmo<=0)return false;
            ammo=gun.currentAmmo();
            int count=gun.payloads.total(),cost=uses(t,ammo==null?null:t.ammoTypes.get(ammo));
            rounds=count/cost;capacity=t.maxAmmo/cost;
            color=Pal.ammo;
            fraction=ratio(count,t.maxAmmo);
        }else if(b.block instanceof LiquidTurret||b.block instanceof ContinuousLiquidTurret){
            if(b.liquids==null||!(b.block.liquidCapacity>0))return false;
            var liquid=b.liquids.current();
            boolean valid=liquid!=null&&(b.block instanceof LiquidTurret t?t.ammoTypes.containsKey(liquid)
                :((ContinuousLiquidTurret)b.block).ammoTypes.containsKey(liquid));
            fraction=valid?ratio(b.liquids.currentAmount(),b.block.liquidCapacity):0;
            if(valid&&fraction>0)ammo=liquid;
            color=valid?liquid.barColor():Pal.ammo;
            percentage=true;
        }else if(b.power!=null&&(b.block instanceof PowerTurret||b.block instanceof ContinuousTurret
            ||b.block instanceof PointDefenseTurret||b.block instanceof TractorBeamTurret)){
            fraction=ratio(b.power.status,1);
            color=Pal.powerBar;
            percentage=true;
        }else return false;
        return true;
    }

    // Each use must come from one entry. A per-bullet burst may cross entries. Native useAmmo
    // pops an exhausted top, but a remainder makes hasAmmo scan from the bottom on every swap.
    private void items(TurretBuild gun,ItemTurret t){
        int low=0,high=gun.ammo.size-1,needed=0,firstCost=0;
        boolean fromBottom=false;
        while(low<=high){
            var entry=gun.ammo.get(fromBottom?low++:high--);
            int available=entry.amount/t.ammoPerShot;
            if(entry.amount<=0||entry.amount%t.ammoPerShot!=0)fromBottom=true;
            if(available<=0)continue;
            if(needed>0){
                int paid=Math.min(needed,available);
                needed-=paid;available-=paid;
                if(needed==0)rounds++;
                if(available==0)continue;
            }
            int cost=uses(t,entry.type());
            if(firstCost==0){
                firstCost=cost;
                if(entry instanceof ItemTurret.ItemEntry item)ammo=item.item;
            }
            rounds+=available/cost;
            if(available%cost!=0)needed=cost-available%cost;
        }
        if(firstCost==0){
            var topEntry=gun.ammo.isEmpty()?null:gun.ammo.peek();
            if(topEntry instanceof ItemTurret.ItemEntry item)ammo=item.item;
            firstCost=uses(t,topEntry==null?null:topEntry.type());
        }
        capacity=t.maxAmmo/t.ammoPerShot/firstCost;
    }

    private static int uses(Turret t,BulletType bullet){
        if(t.consumeAmmoOnce)return 1;
        return Math.max(1,shots(bullet!=null&&bullet.shootPattern!=null?bullet.shootPattern:t.shoot,0));
    }

    // Count native pattern callbacks without firing them.
    private static int shots(ShootPattern pattern,int depth){
        if(pattern==null||depth>8)return 0;
        if(pattern instanceof ShootMulti multi){
            int count=0;
            for(var part:multi.dest)count+=shots(part,depth+1);
            return shots(multi.source,depth+1)*count;
        }
        return pattern instanceof ShootHelix?2*pattern.shots:pattern.shots;
    }

    private static float ratio(float value,float max){
        return Float.isFinite(value)&&max>0?Mathf.clamp(value/max):0;
    }

    CharSequence format(boolean english){
        label.setLength(0);
        int icon=ammo==null?0:ammo.emojiChar();
        if(icon>0)label.appendCodePoint(icon).append(' ');
        if(percentage)return label.append(BattleHud.percent(fraction,1));
        if(english)return label.append(rounds).append('/').append(capacity).append(capacity==1?" volley":" volleys");
        return label.append(rounds).append("发/").append(capacity).append('发');
    }

}
