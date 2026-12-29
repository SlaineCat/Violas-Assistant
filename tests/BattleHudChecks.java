package viola;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.*;
import arc.math.geom.Rect;
import arc.mock.*;
import arc.scene.event.Touchable;
import arc.scene.style.BaseDrawable;
import arc.struct.Seq;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.game.Team;
import mindustry.gen.*;
import mindustry.ui.Fonts;
import static mindustry.Vars.*;

/** Exercise the real HUD geometry, font layout and drawing calls in an atlas-free Arc batch. */
public final class BattleHudChecks {
    private static void layout(){
        float[] hp={.01f,.011f,.3f,.301f,.3012f,.4999f};
        assert BattleHud.next(hp,0,300,1)==2;
        assert BattleHud.next(hp,2,300,1)==5;
        assert BattleHud.next(hp,5,300,1)==6;
        var anchor=new Rect(960,0,320,320);var out=new Rect();
        BattleHud.place(anchor,1280,720,135,1,out);
        assert out.x==960&&out.y>=320&&out.width==320&&out.height==135;
        anchor.set(470,0,330,430);BattleHud.place(anchor,800,450,168,1,out);
        assert out.x>=0&&out.y>=0&&out.x+out.width<=800&&out.y+out.height<=450&&!anchor.overlaps(out);
        assert BattleHud.percent(61600,88000).equals("70%")&&BattleHud.percent(0,0).equals("0%");
        assert !BattleHud.percent(9999,10000).equals("100%");
        Core.settings.put(BattleSettings.wall,false);Core.settings.put(BattleSettings.cores,0);BattleSettings.defaults();
        assert BattleSettings.on(BattleSettings.wall)&&BattleSettings.style(BattleSettings.cores)==1;
    }
    private static void render(){
        Fonts.loadContentIconsHeadless();
        int water=Liquids.water.emojiChar(),metal=Items.beryllium.emojiChar();
        assert water>0&&metal>0;
        var drawnIcons=new java.util.ArrayList<Integer>();
        Core.atlas=new TextureAtlas(){{white=new AtlasRegion();}};
        Core.batch=new SpriteBatch(0);Draw.sort(true);
        var ids=new StringBuilder();var data=new Font.FontData();
        data.markupEnabled=true;data.lineHeight=10;data.capHeight=8;data.spaceXadvance=4;
        Fonts.outline=new Font(data,new TextureRegion(),false){
            @Override public void draw(GlyphLayout layout,float x,float y){
                super.draw(layout,x,y);
                var glyphs=layout.runs.first().glyphs;
                if(glyphs.any()&&(glyphs.first().id==water||glyphs.first().id==metal))drawnIcons.add(glyphs.first().id);
                if(glyphs.size>=2&&glyphs.first().id=='#'){
                    ids.append('#').append((char)glyphs.get(1).id);
                    if(glyphs.size==2)assert Draw.z()>mindustry.graphics.Layer.fogOfWar;
                }
            }
        };
        for(char c=32;c<127;c++){
            var glyph=new Font.Glyph();glyph.width=glyph.xadvance=6;glyph.height=8;glyph.id=c;data.setGlyph(c,glyph);
        }
        for(int icon:new int[]{water,metal}){
            var glyph=new Font.Glyph();glyph.width=glyph.height=glyph.xadvance=8;glyph.id=icon;data.setGlyph(icon,glyph);
        }
        data.missingGlyph=data.getGlyph('M');var font=Fonts.outline;
        var old=Color.valueOf("53b698");font.setColor(old);font.getData().setScale(1.5f);
        Lines.stroke(7);Draw.color(Color.green);float color=Draw.getColorPacked();
        var tracks=new java.util.ArrayList<Rect>();
        Tex.bar=new BaseDrawable(){
            @Override public void draw(float x,float y,float width,float height){
                tracks.add(new Rect(x,y,width,height));
            }
        };
        var fills=new java.util.ArrayList<Color>();
        Tex.barTop=new BaseDrawable(){
            @Override public void draw(float x,float y,float width,float height){fills.add(Draw.getColor().cpy());}
        };
        var hud=new BattleHud(new BattleTargets());assert hud.touchable==Touchable.disabled;
        var v=new BattleStats.View(8,61600,88000,2,26400,142000,2400,19000,new float[]{.01f,.3f,.3f,.48f},false,true);
        var b=Blocks.coreShard.newBuilding();b.create(Blocks.coreShard,Team.crux);b.tile=world.tile(4,5);b.tile.build=b;
        var bar=new BattleTargets.Bar(b,900,1000,970);var heal=new BattleTargets.Bar(b,960,1000,900);
        var units=new Seq<Unit>();hud.sample(v,units,15,null);
        state.rules.fog=true;fogControl=null;
        float z=Draw.z();
        for(int style=1;style<=2;style++){
            var both=java.util.List.of(bar,heal);var single=java.util.List.of(heal);
            ids.setLength(0);
            hud.paint(1280,720,1,new Rect(968,0,312,270),0,bar,both,style);
            assert ids.toString().equals("#1#2"):ids;
            ids.setLength(0);hud.paintMarkers(both,style,1);
            assert ids.toString().equals("#1#2"):ids;
            ids.setLength(0);
            hud.paint(640,360,1,new Rect(360,0,280,315),0,heal,single,style);
            hud.paintMarkers(single,style,.5f);
            assert ids.isEmpty()&&Draw.z()==z:ids;
            assert font.getScaleX()==1.5f&&font.getColor().equals(old)&&Lines.getStroke()==7;
            assert Float.floatToRawIntBits(Draw.getColorPacked())==Float.floatToRawIntBits(color);
        }
        for(var block:new mindustry.world.Block[]{Blocks.breach,Blocks.wave,Blocks.lancer,Blocks.copperWall}){
            var target=block.newBuilding().create(block,Team.crux);
            target.tile=world.tile(6,7);target.tile.build=target;
            if(block==Blocks.breach)target.handleItem(target,Items.beryllium);
            if(block==Blocks.wave)target.liquids.add(Liquids.water,block.liquidCapacity*.5f);
            var hover=new BattleTargets.Bar(target,80,100,80);
            for(boolean squad:new boolean[]{false,true})for(float scale:new float[]{1f,1.5f}){
                hud.sample(squad?v:null,units,16,null);tracks.clear();drawnIcons.clear();fills.clear();
                var panel=new Rect(1600-300*scale,0,300*scale,270*scale);
                hud.paint(1600,900,scale,panel,0,hover,java.util.List.of(),0);
                boolean turret=block!=Blocks.copperWall;
                if(block==Blocks.wave){
                    assert drawnIcons.equals(java.util.List.of(water));
                    assert fills.get(0).toFloatBits()==Liquids.water.barColor().toFloatBits();
                }else if(block==Blocks.breach)assert drawnIcons.equals(java.util.List.of(metal));
                else assert drawnIcons.isEmpty();
                assert tracks.size()==(turret?2:1)+(squad?1:0):tracks;
                Rect hp=tracks.get(turret?1:0);
                assert hp.x==panel.x+11*scale&&hp.width==panel.width-22*scale;
                if(turret){
                    Rect ammo=tracks.get(0);
                    assert ammo.x==hp.x&&ammo.width==hp.width&&ammo.height==hp.height;
                    assert ammo.y+ammo.height+4*scale==hp.y&&ammo.y>panel.height;
                }
                if(squad)assert tracks.get(tracks.size()-1).y>hp.y+hp.height;
            }
        }
    }
    public static void main(String[] args){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();Core.files=new MockFiles();Core.graphics=new MockGraphics();
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();world.resize(40,40).fill();
        layout();render();System.out.println("PASS: combat HUD layout, ticks, stacked boss bars, healing and draw state");
    }
}
