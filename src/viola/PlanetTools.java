package viola;

import arc.Core;
import arc.Events;
import arc.graphics.Color;
import arc.graphics.g2d.GlyphLayout;
import arc.input.KeyCode;
import arc.math.geom.Rect;
import arc.math.geom.Vec3;
import arc.scene.Element;
import arc.scene.event.Touchable;
import arc.scene.ui.TextField;
import arc.scene.ui.layout.Scl;
import arc.scene.ui.layout.Stack;
import arc.scene.ui.layout.Table;
import arc.util.Align;
import arc.util.Strings;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import mindustry.game.EventType.Trigger;
import mindustry.gen.Icon;
import mindustry.graphics.g3d.PlanetRenderer;
import mindustry.type.Planet;
import mindustry.type.Sector;
import mindustry.ui.Fonts;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.BaseDialog;
import mindustry.ui.dialogs.PlanetDialog;
import static mindustry.Vars.ui;

final class PlanetTools {
    private static final String setting="va-sector-labels";
    private final Labels labels=new Labels();
    private final Table bar=new Table();
    private final TextField field=new TextField();
    private PlanetDialog dialog;
    private Planet current;

    record Result(Sector direct,List<Sector> choices){}

    static Result search(Planet planet,String query){
        String key=query.strip().toLowerCase(Locale.ROOT);
        if(key.isEmpty())return new Result(null,List.of());
        if(key.chars().allMatch(Character::isDigit)){
            int id;
            try{id=Integer.parseInt(key);}catch(NumberFormatException invalid){return new Result(null,List.of());}
            return new Result(planet.sectors.find(s->s.id==id),List.of());
        }
        List<Sector> choices=new ArrayList<>();
        for(Sector s:planet.sectors){
            if(matches(s.name(),key) || (s.preset!=null && matches(s.preset.localizedName,key)))choices.add(s);
        }
        return new Result(null,choices);
    }

    private static boolean matches(String text,String key){
        return text!=null && Strings.stripColors(text).toLowerCase(Locale.ROOT).contains(key);
    }

    static String label(Sector s){
        String id=Integer.toString(s.id);
        String raw=s.info.name==null && s.preset!=null?s.preset.localizedName:s.name();
        String name=raw==null?"":Strings.stripColors(raw).strip();
        return name.isEmpty() || name.equals(id)?id:id+" "+name;
    }

    void install(){
        dialog=ui.planet;
        field.setMessageText(Lang.t("全区块：编号或名称","Sector ID or name"));
        field.keyDown(KeyCode.enter,this::submit);
        field.keyDown(KeyCode.escape,dialog::requestKeyboard);
        bar.touchable=Touchable.childrenOnly;
        bar.top().marginTop(66f).add(field).size(190f,42f);
        bar.button(Icon.zoom,this::submit).size(42f).row();
        // Hover is resolved by the native ray cast even when the native tooltip hides the name.
        bar.label(()->labels.visible && dialog.hovered!=null && dialog.hovered.planet==current
            ?label(dialog.hovered):"").style(Styles.outlineLabel).colspan(2).width(232f).wrap()
            .labelAlign(Align.center).touchable(Touchable.disabled);
        labels.touchable=Touchable.disabled;
        Events.run(Trigger.update,this::update);
    }

    private boolean active(){
        return dialog.isShown() && !dialog.launching && dialog.newPresets.isEmpty()
            && dialog.state.planet!=null && dialog.state.planet.hasGrid();
    }

    private void update(){
        if(!dialog.isShown())return;
        // PlanetDialog.setup rebuilds the stack on open/resize. Keep native controls above our layers.
        if(dialog.buttons.parent instanceof Stack stack && bar.parent!=stack){
            stack.addChildAt(1,labels);
            stack.addChildAt(2,bar);
            field.clearText();
        }
        if(current!=dialog.state.planet){
            current=dialog.state.planet;
            field.clearText();
        }
        bar.visible=active();
        // The collapsed list button ends at 60; the expanded list is wider in X.
        float right=dialog.sectorsShown?dialog.expandTable.getPrefWidth():0f;
        float width=dialog.getWidth(),free=width-Scl.scl(232f);
        float shift=Math.max(0f,Math.min(right*2f-free,free-2f*Scl.scl(214f)));
        if(Math.abs(bar.getMarginRight()-shift)>.5f){
            bar.marginRight(shift/Scl.scl()).invalidate();
        }
        if(!bar.visible && field.hasKeyboard())dialog.requestKeyboard();
        if(bar.visible && Core.scene.getDialog()==dialog && !Core.scene.hasField()
            && !Viola.sectorKey.isUnset() && Core.input.keyTap(Viola.sectorKey)){
            Core.settings.put(setting,!Core.settings.getBool(setting,false));
        }
        labels.visible=bar.visible && Core.settings.getBool(setting,false);
    }

    private void submit(){
        if(!active() || field.getText().isBlank())return;
        dialog.requestKeyboard();
        Result result=search(dialog.state.planet,field.getText());
        if(result.direct()!=null){
            dialog.lookAt(result.direct());
        }else if(result.choices().isEmpty()){
            ui.showInfoFade(Brief.text(Lang.t("未找到区块","No sectors found"),Lang.t("当前行星没有匹配的区块","No matching sectors on this planet")));
        }else{
            BaseDialog popup=new BaseDialog(Brief.text(Lang.t("选择区块","Choose sector"),Lang.t("选择要定位的区块","Choose a sector to locate")));
            popup.cont.pane(list->{
                for(Sector s:result.choices()){
                    list.button(label(s),()->{
                        popup.hide();
                        if(active() && dialog.state.planet==s.planet)dialog.lookAt(s);
                    }).size(340f,48f).ellipsis(true).row();
                }
            }).maxHeight(360f);
            popup.addCloseButton();
            popup.show();
        }
    }

    // Surface normal dotted with the vector from the surface to the eye, not just to the planet center.
    static boolean front(Vec3 normal,Vec3 eye,float radius){
        return normal.dot(eye)>PlanetRenderer.outlineRad*radius;
    }

    private final class Labels extends Element {
        private final Vec3 eye=new Vec3(),point=new Vec3();
        private final GlyphLayout text=new GlyphLayout();
        private final List<Rect> occupied=new ArrayList<>();
        private int used;

        @Override public void draw(){
            var state=dialog.state;
            if(!state.drawUi || state.uiAlpha<.1f || state.planet!=current)return;
            var cam=dialog.planets.cam;
            eye.set(cam.position).sub(current.position);
            used=0;
            var font=Fonts.outline;
            float sx=font.getScaleX(),sy=font.getScaleY();
            font.getData().setScale(sx*.78f,sy*.78f);
            try{
                for(Sector s:current.sectors){
                    if(!front(current.lookAt(s,point),eye,current.radius))continue;
                    current.project(s,cam,point);
                    float px=point.x,py=point.y-Scl.scl(14f);
                    if(px<0 || py<0 || px>width || py>height)continue;
                    String caption=label(s);
                    if(!place(caption,px,py) && caption.indexOf(' ')>=0)place(Integer.toString(s.id),px,py);
                }
            }finally{
                font.getData().setScale(sx,sy);
            }
        }

        private boolean place(String caption,float px,float py){
            text.setText(Fonts.outline,caption,Color.white,0f,Align.left,false);
            if(text.width>Scl.scl(150f))return false;
            if(used==occupied.size())occupied.add(new Rect());
            Rect r=occupied.get(used).setCentered(px,py,text.width+4f,text.height+3f);
            for(int i=0;i<used;i++)if(r.overlaps(occupied.get(i)))return false;
            used++;
            Fonts.outline.draw(text,px-text.width/2f,py+text.height/2f);
            return true;
        }
    }
}
