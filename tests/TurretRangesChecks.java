package viola;

import arc.Core;
import arc.math.geom.Vec2;
import arc.mock.*;
import arc.scene.Scene;
import arc.scene.style.BaseDrawable;
import arc.scene.ui.*;
import arc.scene.ui.layout.Table;
import arc.struct.Seq;
import java.util.List;
import mindustry.ai.types.CommandAI;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.entities.units.BuildPlan;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.logic.LAccess;
import mindustry.net.Net;
import mindustry.type.UnitType;
import mindustry.ui.Styles;
import mindustry.world.Block;
import mindustry.world.blocks.defense.turrets.*;
import mindustry.world.blocks.defense.turrets.BaseTurret.BaseTurretBuild;
import mindustry.world.blocks.defense.turrets.Turret.TurretBuild;
import static mindustry.Vars.*;
import static viola.TurretPanel.Filter.*;

/** Simulated command transitions, including selection changes while paused and after releasing Shift. */
public final class TurretRangesChecks {
    static final Team us=Team.sharded;
    static final class Ally extends UnitEntity {
        Ally(UnitType type,float x,float y){
            set(type,new CommandAI());team=us;set(x,y);elevation=type.flying?1:0;health=maxHealth=100;
        }
        @Override public boolean isAdded(){return true;}
    }
    static BaseTurretBuild gun(Block block,int x,int y){
        var b=(BaseTurretBuild)block.newBuilding().create(block,Team.crux);
        b.tile=world.tile(x,y);b.tile.build=b;b.tile.updateBlockReference(block);b.set(x*8,y*8);
        b.efficiency=b.potentialEfficiency=1;
        if(b.power!=null)b.power.status=1;
        return b;
    }
    static void load(BaseTurretBuild b,mindustry.type.Item item,int count){
        var gun=(TurretBuild)b;
        gun.handleItem(gun,item);
        assert gun.ammo.peek() instanceof ItemTurret.ItemEntry e&&e.item==item;
        gun.totalAmmo+=count-gun.ammo.peek().amount;
        gun.ammo.peek().amount=count;
    }
    private static void proximity(){
        var air=gun(Blocks.scatter,120,84);load(air,Items.lead,8);
        var ground=gun(Blocks.lancer,120,80);
        var both=(TurretBuild)gun(Blocks.duo,120,78);load(both,Items.copper,8);
        var far=gun(Blocks.arc,219,120);var tractor=gun(Blocks.parallax,120,88);
        var ranges=new TurretRanges();var panel=new TurretPanel();
        var zones=new java.util.ArrayList<DangerMap.Zone>();
        for(var b:List.of(air,ground,both,far,tractor)){
            var z=Threats.zone(b);zones.add(z);ranges.add(b,z,us);
        }
        var risk=new DangerMap(zones,false);
        var alpha=new Ally(UnitTypes.alpha,80,640);alpha.spawnedByCore=true;
        ranges.refresh(panel,false,risk,0);ranges.controlled(risk,us,alpha,false);
        assert ranges.count()==0:"home";
        alpha.set(air.x-air.range()-20*tilesize-alpha.hitSize/2,air.y);
        ranges.controlled(risk,us,alpha,false);
        assert ranges.includes(air)&&!ranges.includes(ground)&&!ranges.includes(far):"initial player, inclusive 20 tiles";
        alpha.x-=1;ranges.refresh(panel,false,risk,0);ranges.controlled(risk,us,alpha,false);
        assert !ranges.includes(air);
        alpha.set(920,640);ranges.controlled(risk,us,alpha,false);
        assert ranges.includes(both)&&ranges.includes(air)&&!ranges.includes(ground);
        var allied=gun(Blocks.duo,115,80);allied.team=us;
        var proxy=BlockUnitUnit.create();proxy.tile(allied);proxy.team(us);
        ranges.refresh(panel,false,risk,0);ranges.controlled(risk,us,proxy,false);
        assert ranges.includes(ground)&&!ranges.includes(air):"controlled block uses building targeting";
        var tank=new Ally(UnitTypes.stell,920,640);
        ranges.refresh(panel,false,risk,0);ranges.controlled(risk,us,tank,false);
        assert ranges.includes(ground)&&ranges.includes(both)&&!ranges.includes(air);
        tank.dead=true;ranges.refresh(panel,false,risk,0);ranges.controlled(risk,us,tank,false);
        assert ranges.count()==0;
        int edge=120-(int)(ground.range()/tilesize+.5f)-20;
        ranges.placement(risk,us,edge-1,80,Blocks.copperWall);
        assert !ranges.includes(ground);
        ranges.placement(risk,us,edge,80,Blocks.copperWall);
        assert ranges.includes(ground)&&!ranges.includes(air)&&!ranges.includes(far);
        assert risk.risk(us,edge,80,Blocks.copperWall)==0:"warning only in actual range";
        var duo=(ItemTurret)both.block;var p=both.peekAmmo();
        var uf=duo.unitFilter;var bf=duo.buildingFilter;
        boolean under=duo.targetUnderBlocks,blocks=p.targetBlocks,groundHit=p.collidesGround,airHit=p.collidesAir;
        float min=p.minRangeChange;
        try{
            p.targetBlocks=false;
            ranges.refresh(panel,false,risk,1);ranges.placement(risk,us,115,78,Blocks.copperWall);
            ranges.controlled(risk,us,proxy,false);
            assert !ranges.includes(both);
            ranges.controlled(risk,us,alpha,false);assert ranges.includes(both):"unit-only ammo";
            p.targetBlocks=true;p.collidesGround=false;
            ranges.refresh(panel,false,risk,2);ranges.placement(risk,us,115,78,Blocks.copperWall);
            assert !ranges.includes(both);
            panel.mode=GROUND;ranges.refresh(panel,true,risk,2);assert !ranges.includes(both);
            p.collidesGround=true;p.collidesAir=false;
            ranges.refresh(panel,false,risk,3);ranges.controlled(risk,us,alpha,false);assert !ranges.includes(both);
            p.collidesAir=true;duo.unitFilter=u->u!=alpha;
            ranges.refresh(panel,false,risk,4);ranges.controlled(risk,us,alpha,false);assert !ranges.includes(both);
            duo.unitFilter=uf;duo.targetUnderBlocks=false;
            assert Blocks.conveyor.underBullets;
            ranges.placement(risk,us,115,78,Blocks.conveyor);assert !ranges.includes(both);
            duo.buildingFilter=b->b.team==us&&b.block==Blocks.router;
            ranges.placement(risk,us,115,78,Blocks.copperWall);assert !ranges.includes(both);
            duo.targetUnderBlocks=true;
            ranges.placement(risk,us,115,78,Blocks.router);assert ranges.includes(both);
            duo.buildingFilter=bf;p.minRangeChange=64;
            ranges.refresh(panel,false,risk,5);ranges.placement(risk,us,115,78,Blocks.copperWall);
            ranges.controlled(risk,us,alpha,false);assert !ranges.includes(both):"blind center";
            ranges.placement(risk,us,112,78,Blocks.copperWall);assert ranges.includes(both);
        }finally{
            duo.unitFilter=uf;duo.buildingFilter=bf;duo.targetUnderBlocks=under;
            p.targetBlocks=blocks;p.collidesGround=groundHit;p.collidesAir=airHit;p.minRangeChange=min;
        }
        var nova=new Ally(UnitTypes.nova,920,640);
        var selection=new Seq<Unit>();selection.add(nova);panel.mode=FOLLOW;
        ranges.observe(selection,true,us,6);ranges.refresh(panel,true,risk,6);
        assert ranges.includes(ground)&&!ranges.includes(air);
        nova.elevation=.05f;
        assert !nova.isGrounded()&&!nova.isFlying()&&!nova.checkTarget(true,true);
        assert ranges.observe(selection,true,us,6):"lifting changes native target layer immediately";
        for(boolean manual:new boolean[]{true,false}){
            ranges.refresh(panel,manual,risk,6);
            assert ranges.includes(air)&&ranges.includes(both)&&!ranges.includes(ground)&&!ranges.includes(tractor)
                :"turrets acquire airborne transition, tractor waits for flight";
        }
        nova.elevation=1;assert ranges.observe(selection,true,us,6);
        ranges.refresh(panel,true,risk,6);assert ranges.includes(tractor);
        nova.elevation=.05f;assert ranges.observe(selection,true,us,6);
        ranges.refresh(panel,true,risk,6);assert ranges.includes(air)&&!ranges.includes(tractor);
        ranges.reset();ranges.add(air,Threats.zone(air),us);
        ranges.controlled(risk,us,nova,false);assert ranges.includes(air):"pilot descending";
    }
    private static void placement(){
        Core.scene=new Scene();
        Core.input=new MockInput(){
            public float mouseWorldX(){return 115*tilesize;}
            public float mouseWorldY(){return 80*tilesize;}
        };
        var alpha=new Ally(UnitTypes.alpha,920,640);alpha.spawnedByCore=true;player.unit(alpha);
        var in=new mindustry.input.DesktopInput();
        var panel=new TurretPanel();var hud=new Threats();var ranges=hud.ranges;
        var air=gun(Blocks.scatter,120,84);load(air,Items.lead,8);
        var ground=gun(Blocks.lancer,120,80);
        var builds=mindustry.gen.Groups.build;builds.add(air);builds.add(ground);
        hud.update(in,panel,true,false,0);
        assert ranges.includes(air)&&!ranges.includes(ground);
        in.block=Blocks.copperWall;hud.update(in,panel,true,false,1);
        assert ranges.includes(ground)&&!ranges.includes(air)&&hud.alerts.size()==1:"cursor overrides pilot immediately";
        in.block=null;in.linePlans.add(new BuildPlan(115,80,0,Blocks.copperWall));
        hud.update(in,panel,true,false,110);
        assert ranges.includes(ground)&&!ranges.includes(air):"line";
        in.linePlans.clear();
        for(int i=0;i<1000;i++)in.selectPlans.add(new BuildPlan(i%40,i/40,0,Blocks.copperWall));
        hud.update(in,panel,true,false,220);
        assert ranges.count()==0&&hud.alerts.isEmpty():"distant blueprint suppresses pilot";
        in.selectPlans.add(new BuildPlan(90,80,0,Blocks.copperWall));
        hud.update(in,panel,true,false,330);
        assert ranges.includes(ground)&&!ranges.includes(air)&&hud.alerts.isEmpty():"blueprint approaches before alert";
        in.selectPlans.clear();alpha.plans().addLast(new BuildPlan(115,80,0,Blocks.copperWall));
        hud.update(in,panel,true,false,331);
        assert ranges.includes(air)&&ranges.includes(ground):"background queue and pilot coexist";
        ground.power.status=0;hud.update(in,panel,true,false,440);
        assert !ranges.includes(ground)&&hud.alerts.size()==1:"power outage keeps build alert";
        ground.power.status=1;hud.update(in,panel,true,false,540);
        assert ranges.includes(ground):"power recovery";
        alpha.plans().clear();alpha.plans().addLast(new BuildPlan(115,80));
        hud.update(in,panel,true,false,650);
        assert !ranges.includes(ground)&&hud.alerts.isEmpty():"deconstruction";
    }
    private static void supply(){
        var duo=(TurretBuild)gun(Blocks.duo,100,80);
        var power=(TurretBuild)gun(Blocks.lancer,104,80);
        var hot=(TurretBuild)gun(Blocks.afflict,108,80);
        var melt=(TurretBuild)gun(Blocks.meltdown,112,80);
        var wave=gun(Blocks.wave,116,80);
        var beam=gun(Blocks.sublimate,120,80);
        var poweredItem=gun(Blocks.foreshadow,124,80);
        var guns=List.of(duo,power,hot,melt,wave,beam,poweredItem);
        var ranges=new TurretRanges();var panel=new TurretPanel();panel.mode=ALL;
        var zones=new java.util.ArrayList<DangerMap.Zone>();
        for(var b:guns){
            var z=Threats.zone(b);zones.add(z);ranges.add(b,z,us);
        }
        var risk=new DangerMap(zones,false);
        power.power.status=0;melt.reloadCounter=2;
        load(poweredItem,Items.surgeAlloy,10);poweredItem.power.status=0;
        ranges.refresh(panel,true,risk,0);assert ranges.count()==0:"dry / unpowered / cold / stalled cooling";
        assert panel.types().containsAll(List.of(new TurretKind(Blocks.foreshadow,Items.surgeAlloy),
            new TurretKind(Blocks.wave,null),new TurretKind(Blocks.sublimate,null),new TurretKind(Blocks.duo,null)));
        ranges.refresh(panel,false,risk,0);ranges.placement(risk,us,110,80,Blocks.copperWall);
        assert ranges.count()==0&&risk.risk(us,110,80,Blocks.copperWall)==DangerMap.GUN:"retain dormant risks";
        load(duo,Items.silicon,8);load(duo,Items.graphite,5);load(duo,Items.copper,0);
        var top=duo.ammo.peek();var first=duo.ammo.first();
        assert TurretReady.ammo(duo,(Turret)duo.block)==first.type():"native bottom-up fallback";
        assert Threats.zone(duo).radius()==((Turret)duo.block).range+first.type().rangeChange;
        power.power.status=.25f;power.efficiency=0;power.reloadCounter=((Turret)power.block).reload;
        hot.heatReq=1;hot.efficiency=0;
        melt.liquids.add(Liquids.water,5);wave.liquids.add(Liquids.water,5);
        var sub=(ContinuousLiquidTurret)beam.block;var fuel=sub.ammoTypes.keys().next();
        beam.liquids.add(fuel,sub.liquidConsumed*2);poweredItem.power.status=1;
        ranges.refresh(panel,true,risk,1);
        assert ranges.count()==guns.size()-1&&!ranges.includes(beam):"loaded idle, partial supply and ignition threshold";
        var water=new TurretKind(Blocks.wave,Liquids.water);
        var laser=new TurretKind(Blocks.meltdown,null);
        assert panel.types().containsAll(List.of(water,laser,new TurretKind(Blocks.sublimate,fuel)));
        panel.only(water);
        wave.liquids.clear();wave.liquids.add(Liquids.cryofluid,5);
        melt.liquids.clear();melt.liquids.add(Liquids.cryofluid,5);
        ranges.refresh(panel,true,risk,1);
        var cryo=new TurretKind(Blocks.wave,Liquids.cryofluid);
        assert ranges.count()==0&&!panel.types().contains(water)&&panel.types().containsAll(List.of(cryo,laser));
        panel.only(cryo);ranges.refresh(panel,true,risk,1);
        assert ranges.count()==1&&ranges.includes(wave):"only liquid ammunition changes kind, never laser coolant";
        panel.all(true);
        beam.liquids.add(fuel,sub.liquidConsumed*3);
        ranges.refresh(panel,false,risk,1);ranges.placement(risk,us,110,80,Blocks.copperWall);
        for(var b:guns)assert ranges.includes(b):"restored without a rescan "+b.block;
        assert duo.ammo.peek()==top&&duo.ammo.first()==first&&duo.totalAmmo==13&&first.amount==8;
        assert power.power.status==.25f&&power.efficiency==0&&power.reloadCounter==((Turret)power.block).reload;
        assert melt.liquids.currentAmount()==5&&wave.liquids.currentAmount()==5;
        duo.enabled=false;power.activationTimer=1;hot.heatReq=0;hot.efficiency=1;
        wave.liquids.clear();beam.liquids.clear();poweredItem.potentialEfficiency=poweredItem.efficiency=0;
        melt.liquids.clear();melt.reloadCounter=0;
        for(boolean manual:new boolean[]{true,false}){
            ranges.refresh(panel,manual,risk,2);
            if(!manual)ranges.placement(risk,us,110,80,Blocks.copperWall);
            assert ranges.count()==1&&ranges.includes(melt):"charged laser can fire once without cooling";
        }
        duo.enabled=true;power.activationTimer=0;power.reloadCounter=1;
        ranges.refresh(panel,true,risk,3);assert ranges.includes(duo)&&ranges.includes(power):"normal reload";
        duo.control(LAccess.shoot,110d,80d,0d,0d);
        assert duo.logicControlled()&&!duo.logicShooting;
        var timer=duo.logicControlTime;
        for(boolean manual:new boolean[]{false,true}){
            ranges.refresh(panel,manual,risk,4);
            if(!manual)ranges.placement(risk,us,110,80,Blocks.copperWall);
            assert !ranges.includes(duo)&&duo.logicControlTime==timer:"processor cease-fire, read-only";
        }
        assert panel.types().contains(new TurretKind(Blocks.duo,Items.silicon));
        duo.control(LAccess.shoot,110d,80d,1d,0d);
        ranges.refresh(panel,false,risk,5);ranges.placement(risk,us,110,80,Blocks.copperWall);
        assert ranges.includes(duo):"processor resumes shooting";
        duo.control(LAccess.shoot,110d,80d,0d,0d);
        ranges.refresh(panel,true,risk,6);assert !ranges.includes(duo);
        duo.logicControlTime=0;
        ranges.refresh(panel,true,risk,7);assert ranges.includes(duo):"expired cease-fire";
    }
    private static void ammunition(){
        var mixed=(TurretBuild)gun(Blocks.breach,80,80);
        var second=gun(Blocks.breach,84,80);var third=gun(Blocks.breach,88,80);
        mixed.liquids.add(Liquids.water,5);
        load(mixed,Items.beryllium,5);load(mixed,Items.tungsten,3);load(mixed,Items.carbide,1);
        load(second,Items.tungsten,4);load(third,Items.carbide,4);
        var before=mixed.ammo.copy();
        var be=new TurretKind(Blocks.breach,Items.beryllium);
        var w=new TurretKind(Blocks.breach,Items.tungsten);
        var carbide=new TurretKind(Blocks.breach,Items.carbide);
        var empty=new TurretKind(Blocks.breach,null);
        var ranges=new TurretRanges();var panel=new TurretPanel();panel.mode=ALL;
        var zones=new java.util.ArrayList<DangerMap.Zone>();
        for(var b:List.of(mixed,second,third)){
            var z=Threats.zone(b);zones.add(z);ranges.add(b,z,us);
        }
        var risk=new DangerMap(zones,false);
        ranges.refresh(panel,true,risk,0);
        assert panel.types().size()==3&&panel.types().containsAll(List.of(be,w,carbide));
        assert ranges.count()==3&&ranges.layerCount()==3;
        ranges.refresh(panel,false,risk,0);ranges.placement(risk,us,76,80,Blocks.copperWall);
        assert ranges.count()==3&&ranges.layerCount()==1:"automatic edges still merge by team";
        var oldBatch=Core.batch;var oldAtlas=Core.atlas;var batch=new ThreatChecks.Capture();
        try{
            Core.batch=batch;Core.atlas=new arc.graphics.g2d.TextureAtlas(){{white=new AtlasRegion();}};
            panel.only(be);ranges.refresh(panel,true,risk,1);
            assert ranges.count()==1&&ranges.includes(mixed);
            edge(batch,ranges,mixed,be);
            assert mixed.ammo.equals(before)&&mixed.totalAmmo==9&&mixed.ammo.first().amount==5
                &&mixed.ammo.get(1).amount==3&&mixed.ammo.peek().amount==1:"no native stack swap or consumption";

            mixed.ammo.peek().amount++;mixed.totalAmmo++;
            ranges.refresh(panel,true,risk,2);
            assert ranges.count()==0&&panel.types().size()==2&&!panel.types().contains(be);
            batch.quads.clear();ranges.draw(new arc.math.geom.Rect(0,0,1800,1200),2,.3f);
            assert batch.quads.isEmpty():"filtered swap left stale fill or edges";
            panel.only(carbide);ranges.refresh(panel,true,risk,3);
            assert ranges.count()==2&&ranges.layerCount()==1;
            third.enabled=false;ranges.refresh(panel,true,risk,4);
            assert ranges.count()==1&&ranges.includes(mixed);
            edge(batch,ranges,mixed,carbide);
            mixed.ammo.clear();mixed.totalAmmo=0;
            ranges.refresh(panel,true,risk,5);
            assert ranges.count()==0&&panel.types().size()==3&&panel.types().containsAll(List.of(empty,w,carbide));
            panel.all(true);ranges.refresh(panel,true,risk,6);
            assert ranges.count()==1&&ranges.includes(second):"empty and disabled variants listed without a range";
            third.team=us;second.dead=true;ranges.refresh(panel,true,risk,7);
            assert ranges.count()==0&&panel.types().equals(List.of(empty)):"remove captured and destroyed guns";
            load(mixed,Items.tungsten,1);ranges.refresh(panel,true,risk,8);
            assert ranges.count()==0&&panel.types().equals(List.of(w)):"loaded but short of a shot";
            mixed.handleItem(mixed,Items.tungsten);ranges.refresh(panel,true,risk,9);
            edge(batch,ranges,mixed,w);
            mixed.handleItem(mixed,Items.carbide);ranges.refresh(panel,true,risk,10);
            assert panel.types().equals(List.of(carbide))&&ranges.layerCount()==1;
            edge(batch,ranges,mixed,carbide);
        }finally{Core.batch=oldBatch;Core.atlas=oldAtlas;}
    }
    private static void edge(ThreatChecks.Capture batch,TurretRanges ranges,TurretBuild b,TurretKind kind){
        var t=(ItemTurret)b.block;
        float radius=t.range+t.ammoTypes.get((mindustry.type.Item)kind.ammo()).rangeChange;
        float color=TurretPanel.tint(kind).cpy().a(.9f).toFloatBits();
        batch.quads.clear();ranges.draw(new arc.math.geom.Rect(0,0,1800,1200),2,0);
        assert !batch.quads.isEmpty();
        for(var q:batch.quads){
            assert q[2]==color:"wrong ammunition tint";
            assert Math.abs(Math.hypot(q[0]-b.x,q[1]-b.y)-(radius-.41))<.001:"stale radius";
        }
    }
    private static TextButton button(Table root,String text){
        TextButton button=root.find(e->e instanceof TextButton b&&text.contentEquals(b.getText()));
        assert button!=null:text;return button;
    }
    private static void layout(arc.scene.Element e){
        e.validate();
        if(e instanceof arc.scene.Group g)for(var child:g.getChildren())layout(child);
    }
    private static void controls(){
        Core.gl=new MockGL20();Core.graphics=new MockGraphics();Core.scene=new Scene();Core.scene.resize(960,540);
        Core.atlas=new arc.graphics.g2d.TextureAtlas(){{white=new AtlasRegion();getRegionMap().put("white",white);}};
        var font=PanelChecks.font();var style=new TextButton.TextButtonStyle(null,null,null,font);
        Core.scene.addStyle(Button.ButtonStyle.class,style);
        Core.scene.addStyle(Label.LabelStyle.class,new Label.LabelStyle(font,arc.graphics.Color.white));
        Core.scene.addStyle(ScrollPane.ScrollPaneStyle.class,new ScrollPane.ScrollPaneStyle());
        var check=new CheckBox.CheckBoxStyle();check.font=font;check.checkboxOn=check.checkboxOff=new BaseDrawable();
        Core.scene.addStyle(CheckBox.CheckBoxStyle.class,check);
        var slider=new Slider.SliderStyle();slider.knob=slider.background=new BaseDrawable();
        Core.scene.addStyle(Slider.SliderStyle.class,slider);
        Styles.flatBordert=Styles.flatTogglet=style;
        var panel=new TurretPanel();var root=new Table();panel.add(root);
        Core.scene.add(root);root.setSize(325,480);
        var smite=new TurretKind(Blocks.smite,Items.surgeAlloy);
        var titan=new TurretKind(Blocks.titan,Items.thorium);
        var be=new TurretKind(Blocks.breach,Items.beryllium);
        var w=new TurretKind(Blocks.breach,Items.tungsten);
        var carbide=new TurretKind(Blocks.breach,Items.carbide);
        var empty=new TurretKind(Blocks.breach,null);
        var laser=new TurretKind(Blocks.meltdown,null);
        var oldBlock=Blocks.breach.uiIcon;var oldAmmo=Items.tungsten.uiIcon;
        Blocks.breach.uiIcon=new arc.graphics.g2d.TextureRegion();
        Items.tungsten.uiIcon=new arc.graphics.g2d.TextureRegion();
        Blocks.breach.uiIcon.width=Blocks.breach.uiIcon.height=32;
        Items.tungsten.uiIcon.width=Items.tungsten.uiIcon.height=16;
        panel.catalog(List.of(carbide,laser,titan,empty,be,smite,w),true);
        root.act(1);layout(root);root.act(.1f);layout(root);
        assert panel.types().equals(List.of(smite,titan,be,w,carbide,empty,laser)):panel.types();
        for(var variant:panel.types())assert TurretPanel.tint(variant).a==1f:"transparent row "+variant;
        assert !TurretPanel.tint(be).equals(TurretPanel.tint(w))&&!TurretPanel.tint(w).equals(TurretPanel.tint(carbide));
        String name=Blocks.breach.localizedName+"（"+Items.tungsten.localizedName+"）";
        Label nameLabel=root.find(e->e instanceof Label l&&name.contentEquals(l.getText()));
        assert nameLabel!=null&&nameLabel.getWidth()>=92&&nameLabel.getHeight()>0:"missing name or zero-width label";
        assert nameLabel.color.a==1f&&nameLabel.color.equals(panel.color(w));
        var icons=nameLabel.parent.getChildren();
        assert icons.size==4;
        assert icons.first().color.a==1f&&icons.first().color.equals(nameLabel.color);
        for(int i=0;i<3;i++)assert icons.get(i) instanceof Image img&&img.getDrawable()!=null&&img.getWidth()>0&&img.getHeight()>0;
        assert ((Image)icons.get(1)).getRegion()==Blocks.breach.uiIcon;
        assert ((Image)icons.get(2)).getRegion()==Items.tungsten.uiIcon;
        assert root.find(e->e instanceof Label l&&(Blocks.breach.localizedName+"（无弹）").contentEquals(l.getText()))!=null;
        nameLabel.parent.fireClick();root.act(.1f);
        assert !panel.enabled(w)&&panel.enabled(be);
        button(root,"对空").fireClick();assert panel.mode==AIR;
        button(root,"清空").fireClick();root.act(.1f);assert !panel.enabled(smite);
        button(root,"只看").fireClick();root.act(.1f);assert panel.enabled(smite)&&!panel.enabled(titan);
        button(root,"全选").fireClick();root.act(.1f);assert panel.enabled(laser);
        CheckBox first=root.find(e->e instanceof CheckBox b&&!"填充范围".contentEquals(b.getText()));
        assert first!=null&&first.isChecked();first.fireClick();root.act(.1f);assert !panel.enabled(smite);
        Slider value=root.find(e->e instanceof Slider);assert value.getValue()==18;value.setValue(32);assert panel.opacity()==.32f;
        button(root,"填充范围").fireClick();root.act(.1f);assert panel.opacity()==0;
        assert !Core.settings.getBool("va-coverage-fill",false)&&Core.settings.getInt("va-coverage-opacity",50)==50;
        Viola.defaults();root.act(.1f);assert panel.opacity()==.18f&&value.getValue()==18;
        panel.catalog(List.of(),false);root.act(.1f);root.validate();
        assert root.find(e->e instanceof Label l&&"没有敌方炮塔".contentEquals(l.getText()))!=null;
        var oldBundle=Core.bundle;
        Core.bundle=arc.util.I18NBundle.createBundle(new arc.files.Fi("bundles/bundle"),java.util.Locale.ENGLISH,"UTF-8");
        panel.catalog(List.of(w,laser),false);root.act(.1f);layout(root);
        String en=Blocks.breach.localizedName+" ("+Items.tungsten.localizedName+")";
        Label english=root.find(e->e instanceof Label l&&en.contentEquals(l.getText()));
        assert english!=null&&english.getWidth()>=92&&english.color.a==1;
        assert root.find(e->e instanceof Label l&&name.contentEquals(l.getText()))==null;
        var rebuilt=new Table();panel.add(rebuilt);rebuilt.setSize(325,480);
        panel.catalog(List.of(w,laser),false);rebuilt.act(.1f);layout(rebuilt);
        assert rebuilt.find(e->e instanceof Label l&&en.contentEquals(l.getText()))!=null;
        var duo=new TurretKind(Blocks.duo,Items.copper);
        var salvo=new TurretKind(Blocks.salvo,Items.thorium);
        panel.catalog(List.of(duo,salvo),false);
        var c1=panel.color(duo);var c2=panel.color(salvo);
        assert Math.abs(c1.r-c2.r)+Math.abs(c1.g-c2.g)+Math.abs(c1.b-c2.b)>.2f:"nearly identical tints";
        panel.catalog(List.of(duo,be),false);
        assert panel.color(duo).equals(c1):"unchanged turret should not change color";
        Core.bundle=oldBundle;Blocks.breach.uiIcon=oldBlock;Items.tungsten.uiIcon=oldAmmo;
    }
    public static void main(String[] args){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();Core.files=new MockFiles();
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();net=new Net(null);
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();world.resize(240,160).fill();
        player=Player.create();player.team(us);state.set(GameState.State.playing);state.rules.fog=true;fogControl=null;
        var ground=gun(Blocks.lancer,120,80);var air=gun(Blocks.scatter,120,84);
        var both=gun(Blocks.duo,120,78);var point=gun(Blocks.segment,120,81);var far=gun(Blocks.duo,219,120);
        load(air,Items.lead,8);load(both,Items.copper,8);load(far,Items.copper,8);
        var friendly=gun(Blocks.duo,119,80);friendly.team=us;
        var list=List.of(ground,air,both,point,far,friendly);
        var panel=new TurretPanel();var ranges=new TurretRanges();
        assert InfoLayer.base()+.14f>mindustry.graphics.Layer.fogOfWar&&InfoLayer.field()>mindustry.graphics.Layer.fogOfWar;
        var zones=new java.util.ArrayList<DangerMap.Zone>();
        ranges.beginScan();
        for(var b:list){var z=Threats.zone(b);zones.add(z);ranges.add(b,z,us);}
        var risk=new DangerMap(zones,false);
        var selection=new Seq<Unit>();var tank=new Ally(UnitTypes.stell,120,640);var plane=new Ally(UnitTypes.flare,920,640);
        var mega=new Ally(UnitTypes.mega,110,620);
        selection.add(mega);mega.command().commandPosition(new Vec2(200,620));mega.isShooting=true;
        ranges.observe(selection,true,us,0);ranges.refresh(panel,false,risk,0);
        assert ranges.count()==0:"working at home must not light the map";
        mega.x=air.x-air.range()-12*tilesize;mega.command().command=mindustry.ai.UnitCommand.repairCommand;
        mega.vel.x=1;ranges.observe(selection,true,us,0);ranges.refresh(panel,false,risk,0);
        assert ranges.count()==0:"repair beam near a safe home is not combat";
        selection.clear();selection.add(tank);tank.command().commandPosition(new Vec2(1200,640));
        ranges.observe(selection,true,us,1);ranges.refresh(panel,false,risk,1);
        assert ranges.count()==0:"orders alone are not combat";
        tank.x=ground.x-ground.range()-19*tilesize;tank.vel.set(1,0);
        ranges.observe(selection,true,us,2);ranges.refresh(panel,false,risk,2);
        assert ranges.includes(ground)&&!ranges.includes(air)&&!ranges.includes(point)&&!ranges.includes(far)&&!ranges.includes(friendly);
        tank.x=920;selection.add(plane);
        ranges.observe(selection,true,us,3);ranges.refresh(panel,false,risk,3);
        assert ranges.includes(air)&&ranges.includes(ground)&&ranges.includes(both)&&ranges.count()==3:"mixed air + ground";
        selection.remove(tank,true);ranges.observe(selection,true,us,3);ranges.refresh(panel,false,risk,3);
        assert !ranges.includes(ground)&&ranges.includes(air):"selection changes immediately, even paused";
        selection.clear();plane.hitTime=1;ranges.observe(selection,false,us,4);ranges.refresh(panel,false,risk,4);
        assert ranges.includes(air):"do not disappear at Shift release";
        plane.hitTime=0;plane.x=air.x-air.range()-5*tilesize;plane.vel.set(-1,0);
        ranges.observe(selection,false,us,5);ranges.refresh(panel,false,risk,5);
        assert ranges.includes(air):"retreat grace";
        ranges.observe(selection,false,us,300);ranges.refresh(panel,false,risk,300);assert ranges.count()==0:"expired";
        selection.add(tank);ranges.observe(selection,true,us,301);ranges.refresh(panel,true,risk,301);
        assert panel.mode==FOLLOW&&ranges.includes(ground)&&!ranges.includes(air)&&ranges.includes(far)&&!ranges.includes(point);
        far.team=us;ranges.refresh(panel,true,risk,301);assert !ranges.includes(far):"captured turret";far.team=Team.crux;
        assert panel.opacity()==.18f&&panel.types().size()==4;
        panel.mode=AIR;ranges.refresh(panel,true,risk,301);assert ranges.includes(air)&&!ranges.includes(ground)&&ranges.includes(both);
        panel.mode=GROUND;ranges.refresh(panel,true,risk,301);assert !ranges.includes(air)&&ranges.includes(ground);
        panel.mode=ALL;ranges.refresh(panel,true,risk,301);assert ranges.count()==5&&ranges.includes(point);
        panel.all(false);ranges.refresh(panel,true,risk,301);assert ranges.count()==0;
        var copper=new TurretKind(Blocks.duo,Items.copper);
        panel.enable(copper,true);ranges.refresh(panel,true,risk,301);assert ranges.count()==2&&ranges.layerCount()==1;
        panel.enable(new TurretKind(Blocks.lancer,null),true);ranges.refresh(panel,true,risk,301);assert ranges.count()==3&&ranges.layerCount()==2;
        panel.only(new TurretKind(Blocks.scatter,Items.lead));ranges.refresh(panel,true,risk,301);assert ranges.count()==1&&ranges.includes(air);
        ranges.refresh(panel,false,risk,301);assert ranges.includes(ground)&&!ranges.includes(air):"manual filters do not leak";
        assert risk.risk(us,120,80,Blocks.copperWall)==DangerMap.GUN:"filter never suppresses placement warnings";
        var laser=TurretPanel.tint(new TurretKind(Blocks.meltdown,null));
        assert !TurretPanel.tint(new TurretKind(Blocks.foreshadow,Items.surgeAlloy)).equals(laser);
        assert !TurretPanel.tint(new TurretKind(Blocks.spectre,Items.thorium)).equals(laser);
        ranges.reset();panel.reset();assert ranges.count()==0&&panel.mode==FOLLOW&&panel.enabled(copper);
        proximity();supply();ammunition();controls();placement();
        System.out.println("PASS: placement priority, pilot, block control, supply, live ammo, range tints, filters, blind spots, squad, retreat and fog");
    }
}
