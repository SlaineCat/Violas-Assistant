package viola;

import arc.Core;
import arc.Events;
import arc.func.Cons;
import arc.graphics.*;
import arc.graphics.g2d.TextureRegion;
import arc.math.geom.Vec2;
import arc.scene.style.Drawable;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.*;
import mindustry.content.Planets;
import mindustry.game.EventType.*;
import mindustry.gen.Icon;
import mindustry.graphics.Pal;
import mindustry.type.*;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.BaseDialog;
import static mindustry.Vars.*;
import static viola.Lang.t;

/** A menu-only browser. Never use campaign names, saves or exploration for these cards. */
final class ChallengeBrowser {
    // Render-thread only. Keep no dialog, world generator or worker alive between visits.
    private static final TextureCache cards=new TextureCache(64),details=new TextureCache(4);
    private static ChallengeBrowser current;
    private static Cons<Sector> installedChoice;
    static void open(){
        if(current!=null||installedChoice==null)return;
        current=new ChallengeBrowser(installedChoice);
        current.dialog.show();
    }
    static void install(Cons<Sector> choose){
        installedChoice=choose;
        // MapListDialog replaces its buttons on both show and resize.
        Runnable attach=()->{
            Table buttons=ui.custom.buttons;
            if(buttons.find("va-challenge")!=null)return;
            buttons.button(t("区块挑战","Sector Challenge"),Icon.map,ChallengeBrowser::open).size(Lang.en()?254:210,64).name("va-challenge");
        };
        ui.custom.shown(attach);
        Events.on(ResizeEvent.class,e->{if(ui.custom.isShown())attach.run();});
        Events.on(DisposeEvent.class,e->{
            if(current!=null)current.close();
            cards.trim(0);details.trim(0);
        });
    }
    static void hide(){if(current!=null)current.dialog.hide();}
    static CompletableFuture<byte[]> fresh(Sector s){
        if(current==null)return CompletableFuture.failedFuture(new IllegalStateException(t("请重新选择区块","Select a sector again")));
        return current.maps.fresh(s);
    }
    static boolean numbered(Sector s){return s.preset==null||!s.preset.requireUnlock;}
    static String threat(Sector s){return ChallengeSort.initial(s).displayThreat();}
    static Image largePreview(Sector s){
        return current==null?new Image((Drawable)null).setScaling(Scaling.fit):current.preview(s,true);
    }
    static final class Filter {
        Planet planet=Planets.serpulo;
        String search="",threat;
        Boolean attack;
        boolean expanded;
        final Set<String> resources=new HashSet<>();
        void reset(){threat=null;attack=null;resources.clear();}
        boolean active(){return attack!=null||threat!=null||!resources.isEmpty();}
        boolean showNumbers(){return planet==Planets.serpulo&&(expanded||!search.isBlank());}
        boolean accepts(Sector s){
            if(s.planet!=planet||planet==Planets.erekir&&numbered(s))return false;
            if(attack!=null&&attack!=ChallengeIndex.attack(s))return false;
            if(threat!=null&&!threat.equals(Strings.stripColors(threat(s))))return false;
            if(!ChallengeIndex.resources(s).containsAll(resources))return false;
            String q=search.strip().toLowerCase(Locale.ROOT);
            if(q.isEmpty()||String.valueOf(s.id).contains(q))return true;
            return !numbered(s)&&(s.preset.name.toLowerCase(Locale.ROOT).contains(q)||
                Strings.stripColors(s.preset.localizedName).toLowerCase(Locale.ROOT).contains(q));
        }
    }

    static final class TextureCache {
        private final LinkedHashMap<Sector,TextureRegion> regions=new LinkedHashMap<>(16,.75f,true);
        private final int capacity;
        TextureCache(int capacity){this.capacity=capacity;}
        TextureRegion get(Sector s){return regions.get(s);}
        void put(Sector s,ChallengePreview image){
            var old=regions.put(s,upload(image));
            if(old!=null)old.texture.dispose();
        }
        void trim(int limit){
            if(regions.size()<=limit)return;
            var it=regions.values().iterator();
            while(regions.size()>limit){it.next().texture.dispose();it.remove();}
        }
    }
    // Rendering offers only visible cards; a busy worker never receives a backlog.
    static final class Previews {
        private final Function<Sector,CompletableFuture<ChallengePreview>> load;
        private final TextureCache cache;
        private final Set<Sector> failed=new HashSet<>();
        private int visible;
        private CompletableFuture<ChallengePreview> pending;
        private Sector target;
        private boolean closed;
        Previews(TextureCache cache,Function<Sector,CompletableFuture<ChallengePreview>> load){
            this.cache=cache;this.load=load;
        }
        TextureRegion request(Sector s,boolean settled){
            if(closed)return null;
            visible++;
            var region=cache.get(s);
            if(region==null&&settled&&pending==null&&!failed.contains(s)){
                target=s;pending=load.apply(s);
            }
            return region;
        }
        void poll(){
            if(closed)return;
            if(pending!=null&&pending.isDone()){
                try{cache.put(target,pending.join());}
                catch(RuntimeException|LinkageError e){
                    failed.add(target);
                    Log.warn("Viola: preview unavailable for @ #@: @",target.planet.name,target.id,e);
                }finally{pending=null;target=null;}
            }
            // A very large viewport must not evict and re-request its own first row every frame.
            cache.trim(Math.max(cache.capacity,visible));visible=0;
        }
        void close(){closed=true;pending=null;target=null;failed.clear();cache.trim(cache.capacity);}
    }
    private final BaseDialog dialog=new BaseDialog(t("区块挑战","Sector Challenge"));
    private final Table grid=new Table();
    private final Table header=new Table(),namedHeader=new Table(),numberHeader=new Table();
    private final ScrollPane pane=new ScrollPane(grid){
        @Override public void draw(){
            // Use this frame's laid-out row and visual offset, not the wheel's destination.
            validate();grid.validate();
            boolean sticky=pinned(inline.parent==grid,getVisualScrollY(),grid.getHeight(),inline.y,inline.getHeight());
            namedHeader.visible=inline.visible=!sticky;
            numberHeader.visible=sticky;
            settled=Core.scene.getDialog()==dialog&&Time.millis()>=settledAt;
            super.draw();
            // The fixed row draws next. Match the actual viewport, including scrollbar and skin insets.
            float right=inline.parent==grid?inline.x+inline.getWidth():grid.getWidth()-Scl.scl(8);
            float inset=getWidth()-grid.x-right;
            if(Math.abs(header.getMarginRight()-inset)>.01f){
                header.marginRight(inset/Scl.scl(1));header.invalidate();
            }
        }
    };
    private final Filter filter=new Filter();
    private final Cons<Sector> choose;
    private final ChallengeMaps maps=new ChallengeMaps();
    private final ChallengeSort namedOrder=new ChallengeSort(false),numberOrder=new ChallengeSort(true);
    private final SortBar namedBar=new SortBar(namedOrder,this::rebuild);
    private final SortBar inline=new SortBar(numberOrder,()->rebuild(true));
    private final SortBar pinnedBar=new SortBar(numberOrder,()->rebuild(true));
    private final Previews previews=new Previews(cards,s->maps.image(s,ChallengePreview.cardSide));
    private final Previews large=new Previews(details,s->maps.image(s,ChallengePreview.maxSide));
    private float lastScroll;
    private long settledAt;
    private boolean settled;
    private final Vec2 position=new Vec2();
    private int columns;

    private ChallengeBrowser(Cons<Sector> choose){
        this.choose=choose;
        dialog.setFillParent(true);dialog.addCloseButton();
        dialog.cont.table(t->{
            for(Planet p:List.of(Planets.serpulo,Planets.erekir)){
                t.button(p.localizedName,Styles.flatTogglet,()->{
                    if(filter.planet==p)return;
                    filter.planet=p;filter.reset();filter.expanded=false;rebuild();
                }).checked(b->filter.planet==p).width(132).height(46);
            }
            t.image(Icon.zoom).padLeft(12).padRight(6);
            t.field("",q->{filter.search=q;rebuild();}).maxTextLength(50).growX().get()
                .setMessageText(Brief.text(t("编号或名称","ID or name"),t("按区块编号或名称搜索","Search by ID or name")));
            t.button(t("筛选","Filter"),Icon.filter,this::filters).height(46).width(Lang.en()?154:136).padLeft(8)
                .update(b->b.setText(filter.active()?t("[accent]已筛选[]","[accent]Filtered[]"):t("筛选","Filter")));
        }).growX().pad(8).row();
        fixedRow(namedHeader,namedBar);fixedRow(numberHeader,pinnedBar);
        numberHeader.visible=false;
        header.stack(namedHeader,numberHeader).growX();
        dialog.cont.add(header).growX().padLeft(12).padRight(12).row();
        pane.setFadeScrollBars(false);pane.setScrollingDisabledX(true);
        dialog.cont.add(pane).grow().padLeft(12).padRight(12);
        header.toFront();
        dialog.hidden(this::close);
        dialog.update(()->{
            if(current!=this)return;
            int count=Math.max(1,(int)((pane.getWidth()-pane.getScrollBarWidth())/Scl.scl(216)));
            if(columns!=count){columns=count;rebuild(true);}
            float scroll=pane.getVisualScrollY();
            if(Math.abs(lastScroll-scroll)>1f){lastScroll=scroll;settledAt=Time.millis()+90;}
            previews.poll();large.poll();
        });
    }
    private void close(){
        if(current!=this)return;
        current=null;previews.close();large.close();maps.close();grid.clearChildren();
    }
    private static TextureRegion upload(ChallengePreview image){
        Pixmap data=new Pixmap(image.width(),image.height());
        try{
            data.getPixels().asIntBuffer().put(image.pixels());
            Texture texture=new Texture(data);
            try{
                texture.setFilter(Texture.TextureFilter.linear);
                return new TextureRegion(texture);
            }catch(RuntimeException|LinkageError failure){texture.dispose();throw failure;}
        }finally{data.dispose();}
    }
    static boolean inView(float x,float y,float w,float h,float width,float height){
        return x<width&&y<height&&x+w>0&&y+h>0;
    }
    private Image preview(Sector s,boolean big){
        return new Image((Drawable)null){
            private TextureRegion shown;
            @Override public void draw(){
                if(current!=ChallengeBrowser.this)return;
                if(!big){
                    localToAscendantCoordinates(pane,position.setZero());
                    if(!inView(position.x,position.y,getWidth(),getHeight(),pane.getWidth(),pane.getHeight()))return;
                }
                TextureRegion region=big?large.request(s,true):previews.request(s,settled);
                if(big&&region==null)region=cards.get(s);
                if(region!=null){
                    if(shown!=region)setDrawable(shown=region);
                    super.draw();
                }
            }
        }.setScaling(Scaling.fit);
    }
    private void card(Sector s){
        var b=grid.button("",Styles.grayt,()->choose.get(s)).width(200).pad(8).get();
        b.clearChildren();b.margin(9);
        String title="#"+s.id+(numbered(s)?"":"  "+Strings.stripColors(s.preset.localizedName).replace("[","[["));
        b.add(title).width(182).ellipsis(true).row();
        b.image().growX().pad(4).color(Pal.gray).row();
        var placeholder=new Table();placeholder.image(Icon.terrain).color(Pal.gray).size(36);
        b.stack(placeholder,preview(s,false)).size(176).row();
        String mode=ChallengeIndex.attack(s)?t("进攻","Attack"):t("防守","Defense");
        b.add(mode+(Lang.en()?"\n":"  ·  ")+threat(s)+"[]").width(182).labelAlign(Align.center).ellipsis(true).padTop(4).row();
        b.table(row->{
            for(var r:ChallengeSort.resources(ChallengeIndex.resources(s)))
                row.image(r.uiIcon).size(15).pad(0.5f).tooltip(r.localizedName);
        }).height(22).padTop(3);
    }
    static boolean pinned(boolean attached,float scroll,float height,float y,float rowHeight){
        return attached&&scroll>=height-y-rowHeight;
    }
    static String groupTitle(boolean numbers){return numbers?t("数字区块","Numbered Sectors"):t("战役主线","Campaign");}
    static void fixedRow(Table t,SortBar bar){
        t.right();
        t.add(groupTitle(bar.order.numbers)).color(Pal.accent).padRight(10);
        t.add(bar);
    }
    static final class SortBar extends Table {
        final ChallengeSort order;
        final TextButton primary,id,direction;
        SortBar(ChallengeSort order,Runnable refresh){
            this.order=order;
            right();
            primary=add(new TextButton(order.numbers?t("威胁","Threat"):t("科技树","Tech Tree"),Styles.flatTogglet)).size(Lang.en()?110:92,42).get();
            id=add(new TextButton(t("编号","ID"),Styles.flatTogglet)).size(76,42).get();
            direction=add(new TextButton("",Styles.grayt)).size(80,42).padLeft(6).get();
            // Only actual clicks change the model. The inline and pinned views merely reflect it.
            primary.clicked(()->{if(active()){order.byId=false;refresh.run();}});
            id.clicked(()->{if(active()){order.byId=true;refresh.run();}});
            direction.clicked(()->{if(active()){order.descending=!order.descending;refresh.run();}});
            sync();
        }
        // A drag can replace the header between pointer-down and pointer-up.
        private boolean active(){return visible&&!isDescendantOf(e->!e.visible);}
        void sync(){
            primary.setChecked(!order.byId);id.setChecked(order.byId);
            direction.setChecked(false);direction.setText(order.descending?t("降序","Desc."):t("升序","Asc."));
        }
    }
    private void rebuild(){rebuild(false);}
    private void rebuild(boolean preserve){
        if(columns==0)return;
        namedBar.sync();inline.sync();pinnedBar.sync();
        float scroll=preserve?pane.getVisualScrollY():0;
        grid.clearChildren();grid.top();
        int shown=0;var numbers=new ArrayList<Sector>();var named=new ArrayList<Sector>();
        for(Sector s:filter.planet.sectors)if(filter.accepts(s))(numbered(s)?numbers:named).add(s);
        namedOrder.sort(filter.planet,named);
        for(Sector s:named){
            if(shown++%columns==0)grid.row();
            card(s);
        }
        if(!numbers.isEmpty()){
            grid.row();String title=groupTitle(true)+"  ("+numbers.size()+")";
            if(filter.search.isBlank())grid.button(title,filter.expanded?Icon.upOpen:Icon.downOpen,()->{
                filter.expanded=!filter.expanded;rebuild(true);
            }).colspan(columns).height(44).growX().pad(8);
            else grid.add(title).colspan(columns).color(Pal.accent).pad(8);
            if(filter.showNumbers()){
                grid.row();grid.add(inline).colspan(columns).expandX().right().padRight(8);
                numberOrder.sort(filter.planet,numbers);
                int i=0;for(Sector s:numbers){if(i++%columns==0)grid.row();card(s);}
            }
        }else if(shown==0)grid.add(t("未找到区块","No sectors found")).pad(24);
        grid.invalidateHierarchy();pane.validate();
        pane.setVelocityY(0);
        pane.setScrollYForce(Math.max(0,Math.min(scroll,pane.getMaxY())));
    }
    static void filterHeading(Table table,String title){
        table.add(title).colspan(3).growX().labelAlign(Align.center).color(Pal.accent).row();
    }
    private void filters(){
        var d=new BaseDialog(t("筛选区块","Filter Sectors"));d.addCloseButton();
        var tiers=new LinkedHashMap<String,String>();var resources=new HashSet<String>();
        var sectors=new ArrayList<Sector>();
        for(Sector s:filter.planet.sectors)if(filter.planet==Planets.serpulo||!numbered(s)){
            resources.addAll(ChallengeIndex.resources(s));
            if(!ChallengeSort.secret(s))sectors.add(ChallengeSort.initial(s));
        }
        sectors.sort(Comparator.comparingDouble(s->s.threat));
        for(Sector s:sectors){
            String label=s.displayThreat();tiers.putIfAbsent(Strings.stripColors(label),label+"[]");
        }
        d.cont.pane(t->{
            t.defaults().pad(4).height(44).width(Lang.en()?178:148);
            filterHeading(t,t("攻防","Game Mode"));
            for(boolean attack:new boolean[]{true,false})t.button(attack?t("进攻","Attack"):t("防守","Defense"),Styles.flatTogglet,
                ()->filter.attack=Objects.equals(filter.attack,attack)?null:attack).checked(b->Objects.equals(filter.attack,attack));
            t.row();filterHeading(t,t("威胁","Threat"));
            int i=0;
            for(var tier:tiers.entrySet()){
                if(i>0&&i%3==0)t.row();
                i++;
                String key=tier.getKey();
                t.button(tier.getValue(),Styles.flatTogglet,()->filter.threat=key.equals(filter.threat)?null:key)
                    .checked(b->key.equals(filter.threat));
            }
            t.row();filterHeading(t,t("资源","Resources"));i=0;
            for(var r:ChallengeSort.resources(resources)){
                String name=r.name;
                if(i>0&&i%3==0)t.row();
                i++;
                t.button(r.localizedName,new arc.scene.style.TextureRegionDrawable(r.uiIcon),Styles.flatTogglet,22,()->{
                    if(!filter.resources.add(name))filter.resources.remove(name);
                }).checked(b->filter.resources.contains(name)).tooltip(r.localizedName).get().getLabel().setEllipsis(true);
            }
        }).scrollX(false).get().setScrollbarsOnTop(true);
        d.buttons.button(t("重置","Reset"),Icon.refresh,filter::reset).size(180,64);
        d.hidden(this::rebuild);d.show();
    }
}
