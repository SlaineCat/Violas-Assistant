package viola;

import arc.Core;
import arc.mock.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Groups;
import mindustry.type.Item;
import mindustry.ui.Fonts;
import mindustry.world.*;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.defense.turrets.Turret.TurretBuild;
import static mindustry.Vars.*;

final class TurretAmmoChecks {
    public static void main(String[] args){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();
        Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();
        Core.files=new MockFiles();Fonts.loadContentIconsHeadless();
        items();payload();percentages();
        System.out.println("TurretAmmoChecks passed");
    }
    private static Building build(Block block){
        var b=block.newBuilding().create(block,Team.crux);
        b.tile=new Tile(3,3);b.tile.build=b;
        return b;
    }
    private static void load(TurretBuild b,Item item,int amount){
        b.handleItem(b,item);
        assert b.ammo.peek() instanceof ItemTurret.ItemEntry e&&e.item==item;
        b.totalAmmo+=amount-b.ammo.peek().amount;
        b.ammo.peek().amount=amount;
    }
    private static void items(){
        var hud=new TurretAmmo();
        var b=(TurretBuild)build(Blocks.breach);
        assert hud.read(b)&&hud.format(false).toString().equals("0发/15发");
        load(b,Items.beryllium,5);load(b,Items.tungsten,3);load(b,Items.carbide,1);
        var before=b.ammo.copy();
        for(int i=0;i<2;i++){
            assert hud.read(b)&&hud.ammo==Items.beryllium;
            assert hud.rounds==3&&hud.capacity==15&&hud.fraction==9f/30;
            assert Items.beryllium.hasEmoji();
            assert hud.format(false).toString().equals(Items.beryllium.emoji()+" 3发/15发");
            assert hud.format(true).toString().equals(Items.beryllium.emoji()+" 3/15 volleys");
            assert b.ammo.equals(before)&&b.totalAmmo==9;
            assert b.ammo.first().amount==5&&b.ammo.get(1).amount==3&&b.ammo.peek().amount==1;
        }
        b.ammo.peek().amount++;b.totalAmmo++;
        assert hud.read(b)&&hud.ammo==Items.carbide&&hud.rounds==4;
        var salvo=(TurretBuild)build(Blocks.salvo);
        load(salvo,Items.copper,3);load(salvo,Items.graphite,4);
        assert hud.read(salvo)&&hud.rounds==1&&hud.capacity==7&&hud.fraction==7f/30;
        salvo.ammo.peek().amount++;salvo.totalAmmo++;
        assert hud.read(salvo)&&hud.rounds==2&&hud.ammo==Items.graphite;
        var ripple=(TurretBuild)build(Blocks.ripple);
        load(ripple,Items.graphite,9);
        assert hud.read(ripple)&&hud.rounds==4&&hud.capacity==15&&hud.fraction==9f/30;
        var smite=(TurretBuild)build(Blocks.smite);
        load(smite,Items.surgeAlloy,19);
        assert hud.read(smite)&&hud.rounds==9&&hud.capacity==15&&hud.fraction==19f/30;
        var pattern=(ItemTurret)Blocks.smite;
        try{
            pattern.consumeAmmoOnce=false; // Same 5 x 2 pattern, but charge for every projectile.
            assert hud.read(smite)&&hud.rounds==0&&hud.capacity==1;
            smite.ammo.peek().amount++;smite.totalAmmo++;
            assert hud.read(smite)&&hud.rounds==1;
        }finally{pattern.consumeAmmoOnce=true;}
        var rail=(TurretBuild)build(Blocks.foreshadow);
        rail.power.status=0;load(rail,Items.surgeAlloy,13);
        assert hud.read(rail)&&hud.rounds==2&&hud.capacity==8&&hud.fraction==13f/40;
    }
    private static void payload(){
        var t=new PayloadAmmoTurret("ammo-check-payload");
        t.ammo(Blocks.copperWall,((ItemTurret)Blocks.duo).ammoTypes.get(Items.copper));
        t.init();
        var b=(PayloadAmmoTurret.PayloadTurretBuild)build(t);
        b.payloads.add(Blocks.copperWall,2);
        var hud=new TurretAmmo();
        assert hud.read(b)&&hud.ammo==Blocks.copperWall&&hud.rounds==2&&hud.capacity==3;
        assert hud.fraction==2f/3&&b.payloads.total()==2;
    }
    private static void percentages(){
        var hud=new TurretAmmo();
        for(var turret:new Block[]{Blocks.lancer,Blocks.meltdown,Blocks.lustre,Blocks.parallax,Blocks.segment}){
            var b=build(turret);
            b.power.status=.375f;b.efficiency=0;
            assert hud.read(b)&&hud.fraction==.375f&&hud.format(false).toString().equals("37.5%"):turret;
            b.power.status=Float.NaN;
            assert hud.read(b)&&hud.format(true).toString().equals("0%");
        }
        for(var turret:new Block[]{Blocks.wave,Blocks.sublimate}){
            var b=build(turret);
            assert hud.read(b)&&hud.format(true).toString().equals("0%");
            assert hud.ammo==null;
            var liquid=turret==Blocks.wave?Liquids.water:Liquids.ozone;
            b.liquids.add(liquid,turret.liquidCapacity/2);
            assert hud.read(b)&&hud.fraction==.5f&&hud.ammo==liquid&&hud.color.equals(liquid.barColor());
            assert liquid.hasEmoji()&&hud.format(false).toString().equals(liquid.emoji()+" 50%");
            assert hud.format(true).toString().equals(liquid.emoji()+" 50%");
            b.liquids.clear();assert hud.read(b)&&hud.ammo==null&&hud.format(false).toString().equals("0%");
        }
        assert !hud.read(build(Blocks.buildTower));
    }
}
