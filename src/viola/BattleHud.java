package viola;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.*;
import arc.input.KeyCode;
import arc.math.Mathf;
import arc.math.geom.*;
import arc.scene.Element;
import arc.scene.event.Touchable;
import arc.scene.ui.layout.Scl;
import arc.struct.Seq;
import arc.util.*;
import java.util.List;
import mindustry.gen.Tex;
import mindustry.gen.Unit;
import mindustry.graphics.Pal;
import mindustry.ui.Fonts;
import mindustry.ui.fragments.PlacementFragment;
import static mindustry.Vars.*;
import static viola.Lang.t;

/** A passive HUD sibling. Do not add rows to the host's frequently rebuilt command table. */
final class BattleHud extends Element {
    private static final Color gold=Color.valueOf("ffd37f"),red=Color.valueOf("ff9983"),blue=Color.valueOf("8adfff"),
        dark=Color.valueOf("16171c"),muted=Color.valueOf("b9bdc7"),edge=Color.valueOf("50515a"),heal=Color.valueOf("75ffbf");
    private static final Color[] accents={gold,blue,Color.valueOf("ff88bb"),heal,Color.valueOf("c5a5ff"),red};
    private final BattleTargets targets;
    private final TurretAmmo ammo=new TurretAmmo();
    private final BattleTargets.Trail trail=new BattleTargets.Trail();
    private final GlyphLayout layout=new GlyphLayout();
    private final Rect anchor=new Rect(),box=new Rect();
    private final Vec2 tmp=new Vec2();
    private final Color prior=new Color(),mix=new Color(),ink=new Color();
    private BattleStats.View view;
    private KeyCode key;
    private float previous;
    private long identity;
    private boolean failed,noAnchor;

    BattleHud(BattleTargets targets){
        this.targets=targets;touchable=Touchable.disabled;setFillParent(true);layout.ignoreMarkup=true;
    }
    void reset(){view=null;key=null;trail.reset();failed=false;}
    void sample(BattleStats.View current,Seq<Unit> selected,double tick,KeyCode hint){
        key=hint;view=current;
        if(current==null){trail.reset();return;}
        long group=0;
        for(int i=0;i<selected.size;i++){
            Unit u=selected.get(i);if(!BattleTargets.live(u)||u.team!=player.team())continue;
            long v=u.id*0x9e3779b97f4a7c15L;
            group+=v^(v>>>26);
        }
        // Even a same-type replacement is a new denominator. Do not flash it as damage or a heal.
        if(identity!=group)trail.reset();identity=group;
        previous=trail.sample(current.hp(),current.max(),tick);
    }
    private boolean visibleNow(){
        return !failed&&state.isGame()&&!state.isEditor()&&player!=null&&ui.hudfrag.shown()&&!Core.scene.hasDialog();
    }
    // Both 160.8 and B518 expose the fragment, but not its actual info-table rectangle.
    // Read its stage bounds, not a hard-coded y offset (X can resize and reposition it).
    private Rect nativeBox(float width,float height,float scale){
        var fragment=ui.hudfrag.blockfrag;
        if(!noAnchor&&fragment!=null)try{
            Element top=Reflect.get(PlacementFragment.class,fragment,"topTable");
            if(top==null||!top.visible||top.getHeight()<=0)top=Reflect.get(PlacementFragment.class,fragment,"mainStack");
            if(top!=null&&top.parent!=null&&top.getWidth()>0){
                top.localToStageCoordinates(tmp.set(0,0));float x=tmp.x,y=tmp.y;
                top.localToStageCoordinates(tmp.set(top.getWidth(),top.getHeight()));
                if(tmp.x>x&&tmp.y>y)return anchor.set(x,y,tmp.x-x,tmp.y-y);
            }
        }catch(RuntimeException ignored){noAnchor=true;}
        float w=Math.min(305*scale,width*.38f);
        return anchor.set(width-w-Core.scene.marginRight,Core.scene.marginBottom,w,Math.min(290*scale,height*.55f));
    }
    static void place(Rect base,float w,float h,float height,float s,Rect out){
        float width=Math.min(w,base.width),x=Mathf.clamp(base.x,0,w-width),y=base.y+base.height+2*s;
        if(y+height>h){
            if(base.x>=width+3*s)x=base.x-width-3*s;
            else if(base.x+base.width+width+3*s<=w)x=base.x+base.width+3*s;
            else if(base.y>=height)y=base.y-height;
            else height=Math.max(0,h-y);
        }
        out.set(x,Math.max(0,Math.min(h-height,y)),width,height);
    }
    @Override public void draw(){
        if(!visibleNow()||parentAlpha<=0)return;
        int style=BattleSettings.style(BattleSettings.cores);
        if(view==null&&targets.hover()==null&&key==null&&(style==0||targets.cores().isEmpty()))return;
        float w=Core.scene.getWidth(),h=Core.scene.getHeight(),s=Scl.scl();
        try{
            targets.beforeDraw(player.team());
            paint(w,h,s,nativeBox(w,h,s),Core.scene.marginBottom,targets.hover(),targets.cores(),style);
        }
        catch(RuntimeException|LinkageError ex){failed=true;Log.err("Viola: combat HUD suspended",ex);}
    }
    void paint(float w,float h,float s,Rect base,float bottom,BattleTargets.Bar hovered,List<BattleTargets.Bar> cores,int style){
        Font f=Fonts.outline;float sx=f.getScaleX(),sy=f.getScaleY(),stroke=Lines.getStroke();
        boolean ints=f.usesIntegerPositions();prior.set(Draw.getColor());mix.set(Draw.getMixColor());ink.set(f.getColor());
        try{
            Draw.mixcol();f.setUseIntegerPositions(false);
            if(view!=null||hovered!=null||key!=null){
                boolean supply=hovered!=null&&ammo.read(hovered.building());
                float buildingRows=hovered==null?0:supply?84:60;
                float rows=(view!=null?106:0)+buildingRows+(key!=null?26:0);
                float unit=Math.min(s,base.width/285f);
                place(base,w,h,rows*unit,s,box);unit=box.height/rows;
                if(unit>0){
                    float y=box.y;
                    if(hovered!=null){building(hovered,box.x,y,box.width,unit,supply);y+=buildingRows*unit;}
                    if(key!=null){
                        plate(box.x,y,box.width,25*unit,unit);
                        text(t("预估攻核兵力","Estimate assault")+"  ["+key+"]",gold,box.x+box.width/2,y+12*unit,12*unit,box.width-10*unit,.5f);
                        y+=26*unit;
                    }
                    if(view!=null)squad(box.x,y,box.width,unit);
                }
            }
            if(style!=0&&!cores.isEmpty()){
                float center=w/2,barWidth=Math.min(480*s,w*.46f);
                if(base.x>center&&base.x<center+barWidth/2+8*s)barWidth=Math.max(w*.22f,2*(base.x-center-8*s));
                float row=Math.min((style==1?48:32)*s,h*.34f/cores.size());
                for(int i=0;i<cores.size();i++)boss(cores,i,center,bottom+8*s+(cores.size()-1-i)*row,barWidth,row,style);
            }
        }finally{
            f.getData().setScale(sx,sy);f.setUseIntegerPositions(ints);f.setColor(ink);
            Lines.stroke(stroke);Draw.color(prior);Draw.mixcol(mix,mix.a);
        }
    }
    private void text(String str,Color color,float x,float mid,float cap,float maxWidth,float align){
        if(cap<=0||maxWidth<=0||str.isEmpty())return;
        Font f=Fonts.outline;
        f.getData().setScale(cap*f.getScaleY()/f.getCapHeight());
        layout.setText(f,str,color,0,Align.left,false);
        if(layout.width>maxWidth){
            f.getData().setScale(f.getScaleY()*maxWidth/layout.width);
            layout.setText(f,str,color,0,Align.left,false);
        }
        Draw.color();f.draw(layout,x-layout.width*align,mid+layout.height/2);
    }
    private static void plate(float x,float y,float w,float h,float s){
        Draw.color(edge);Fill.crect(x,y,w,h);
        Draw.color(Color.black,.94f);Fill.crect(x+2*s,y+2*s,w-4*s,h-4*s);
    }
    static String percent(float hp,float max){
        if(!(max>0)||hp<=0)return "0%";
        if(hp>=max)return "100%";
        float pct=Math.round(hp/max*1000)/10f;
        return pct==0?"<0.1%":pct==100?">99.9%":Strings.autoFixed(pct,1)+"%";
    }
    private static String amount(float v){return Long.toString(Math.round((double)v));}
    private static String hp(float h,float m){return amount(h)+" / "+amount(m);}
    private static String name(BattleTargets.Bar bar){return Strings.stripColors(bar.building().block.localizedName);}
    private void building(BattleTargets.Bar b,float x,float y,float w,float s,boolean supply){
        float extra=supply?24*s:0,barX=x+11*s,barW=w-22*s;
        plate(x,y,w,58*s+extra,s);
        if(supply){
            Draw.color(dark);Tex.bar.draw(barX,y+8*s,barW,20*s);
            part(barX,y+8*s,ammo.fraction*barW,20*s,ammo.color);
            text(ammo.format(Lang.en()).toString(),Color.white,x+w/2,y+18*s,12*s,barW-8*s,.5f);
            y+=extra;
        }
        text(name(b),gold,x+11*s,y+41*s,13*s,w*.42f,0);
        text(hp(b.hp(),b.max()),Color.white,x+w-11*s,y+41*s,13*s,w*.48f,1);
        bar(barX,y+8*s,barW,20*s,b.hp(),b.max(),b.trail());
        text(percent(b.hp(),b.max()),Color.white,x+w/2,y+18*s,12*s,w*.50f,.5f);
    }
    private void squad(float x,float y,float width,float s){
        var v=view;
        plate(x,y,width,104*s,s);
        x+=11*s;float w=width-22*s;
        String title=v.wiped()?t("全军覆没","Wiped out"):t("指挥 ×","Units ×")+v.count();
        if(v.deaths()>0)title+=t("  阵亡 ","  Lost ")+v.deaths();
        text(title,gold,x,y+86*s,13*s,w*.49f,0);
        if(!v.wiped())text(hp(v.hp(),v.max()),Color.white,x+w,y+86*s,13*s,w*.48f,1);
        bar(x,y+53*s,w,21*s,v.hp(),v.max(),previous);
        marks(v.low(),x,y+53*s,w,21*s,s);
        text(percent(v.hp(),v.max()),Color.white,x+w-10*s,y+63*s,13*s,w*.35f,1);
        damage(x,y+37*s,w,s,t("承伤","Taken"),t("受击 DPS","In DPS"),red,v.taken(),v.incomingDps());
        damage(x,y+16*s,w,s,t("输出","Dealt"),t("攻击 DPS","Out DPS"),blue,v.dealt(),v.outgoingDps());
    }
    private void damage(float x,float y,float w,float s,String title,String rate,Color color,float total,float dps){
        String approx=view.estimated()?"≈":"";
        text(title,muted,x,y,11*s,w*.16f,0);
        text(approx+amount(total),color,x+.46f*w,y,12*s,w*.28f,1);
        text(rate,muted,x+.51f*w,y,11*s,w*.23f,0);
        text(approx+amount(dps),color,x+w,y,12*s,w*.24f,1);
    }
    // Match native Bar's tinted nine-patch. Do not stretch its caps over a tiny last sliver.
    private static void part(float x,float y,float w,float h,Color c){
        if(w<=0)return;
        Draw.color(c);
        if(w<Tex.barTop.getMinWidth())Fill.crect(x,y,w,h);else Tex.barTop.draw(x,y,w,h);
    }
    private static void bar(float x,float y,float w,float h,float hp,float max,float trail){
        Draw.color(dark);Tex.bar.draw(x,y,w,h);
        if(max<=0)return;
        float current=Mathf.clamp(hp/max)*w,old=Mathf.clamp(trail/max)*w;
        part(x,y,Math.max(current,old),h,Color.white);part(x,y,Math.min(current,old),h,Pal.health);
        if(current>old+.5f){Draw.color(heal);Fill.crect(x+current-Math.min(current,h*.12f),y,Math.min(current,h*.12f),h);}
    }
    static int next(float[] low,int i,float width,float s){
        int j=i+1;while(j<low.length&&(low[j]-low[i])*width<9*s)j++;
        return j;
    }
    private void marks(float[] low,float x,float y,float w,float h,float s){
        for(int i=0;i<low.length;){
            int j=next(low,i,w,s);
            float m=x+Math.max(5*s,low[i]*w);
            for(int p=0;p<2;p++){
                float dx=(p==0?3.7f:2.2f)*s,slant=2*s;
                Draw.color(p==0?dark:gold);
                Fill.quad(m-dx-slant,y,m-dx+slant,y+h,m+dx+slant,y+h,m+dx-slant,y);
            }
            if(j-i>1){
                float room=(j==low.length?.62f:low[j])*w-(m-x)-9*s;
                if(room>9*s)text("×"+(j-i),gold,m+6*s,y+h/2,10*s,room,0);
            }
            i=j;
        }
    }
    private static String number(int i,int count){return count>1?"#"+(i+1):"";}
    private void boss(List<BattleTargets.Bar> cores,int i,float cx,float bottom,float width,float row,int style){
        var b=cores.get(i);
        Color tint=accents[i%accents.length];boolean crest=style==1;
        float s=row/(crest?48:32),x=cx-width/2,cy=bottom+row/2,h=(crest?24:18)*s;
        float pad=(crest?29:8)*s;
        plate(x,cy-h/2-4*s,width,h+8*s,s);
        if(crest){
            for(int dir:new int[]{-1,1}){
                float end=cx+dir*(width/2-10*s);
                Draw.color(dark);Fill.square(end,cy,14*s,45);
                Draw.color(tint);Lines.stroke(2*s);Lines.square(end,cy,11*s,45);
                Draw.color(tint);Fill.square(end,cy,4*s,45);
            }
        }
        float w=width-2*pad;x+=pad;
        bar(x,cy-h/2,w,h,b.hp(),b.max(),b.trail());
        String id=number(i,cores.size());
        text(id.isEmpty()?name(b):id+"  "+name(b),tint,x+7*s,cy,12*s,w*.34f,0);
        text(hp(b.hp(),b.max()),Color.white,x+w*.56f,cy,12*s,w*.38f,.5f);
        text(percent(b.hp(),b.max()),Color.white,x+w-7*s,cy,12*s,w*.21f,1);
    }
    void markers(){
        if(!visibleNow()||targets.cores().isEmpty()||BattleSettings.style(BattleSettings.cores)==0)return;
        int style=BattleSettings.style(BattleSettings.rings);if(style==0)return;
        try{
            targets.beforeDraw(player.team());
            paintMarkers(targets.cores(),style,Core.camera.width/Core.graphics.getWidth());
        }
        catch(RuntimeException|LinkageError ex){failed=true;Log.err("Viola: core marker suspended",ex);}
    }
    void paintMarkers(List<BattleTargets.Bar> cores,int style,float pixel){
        float z=Draw.z(),stroke=Lines.getStroke();
        Font f=Fonts.outline;float sx=f.getScaleX(),sy=f.getScaleY();boolean ints=f.usesIntegerPositions();
        prior.set(Draw.getColor());mix.set(Draw.getMixColor());ink.set(f.getColor());
        try{
            f.setUseIntegerPositions(false);Draw.mixcol();Draw.z(InfoLayer.base()+.19f);
            float clock=(float)(state.tick%3600);
            for(int i=0;i<cores.size();i++){
                var b=cores.get(i).building();
                float r=b.block.size*tilesize*.73f+5+pixel*3;
                Color color=accents[i%accents.length];
                for(int pass=0;pass<2;pass++){
                    Lines.stroke((pass==0?4:2)*pixel,pass==0?dark:color);
                    if(style==1)Lines.circle(b.x,b.y,r);
                    else for(int j=0;j<4;j++)Lines.arc(b.x,b.y,r,.17f,clock*.6f+j*90);
                }
                if(style==1){
                    float p=(clock%60)/60;Lines.stroke(pixel*2);Draw.color(color,1-p);Lines.circle(b.x,b.y,r+9*p);
                }
                String id=number(i,cores.size());
                if(!id.isEmpty()){
                    float y=b.y+r+15*pixel,width=(12+id.length()*13)*pixel;
                    Draw.color(dark,.94f);Fill.crect(b.x-width/2,y-11*pixel,width,22*pixel);
                    text(id,color,b.x,y,14*pixel,width-6*pixel,.5f);
                }
            }
        }finally{
            f.getData().setScale(sx,sy);f.setUseIntegerPositions(ints);f.setColor(ink);
            Draw.z(z);Lines.stroke(stroke);Draw.color(prior);Draw.mixcol(mix,mix.a);
        }
    }
}
