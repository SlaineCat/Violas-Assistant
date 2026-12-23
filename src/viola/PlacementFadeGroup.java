package viola;

import arc.func.Boolf;
import arc.func.Cons;
import arc.math.geom.QuadTree;
import arc.struct.Seq;
import java.util.Comparator;
import java.util.Iterator;
import mindustry.entities.EntityGroup;
import mindustry.gen.Drawc;
import mindustry.gen.Groups;

/** One-shot view between drawOver and Renderer.draw's entity pass. Block drawing and other
 * listeners run in this gap: forward ALL operations, including generated add/removeIndex.
 * Never mirror an array, index, or entity membership. */
final class PlacementFadeGroup extends EntityGroup<Drawc> {
    final EntityGroup<Drawc> source;
    private final PlacementFade fade;
    final Class<?> renderer;
    private final Cons<Drawc> filtered=d->apply(d);
    private Cons<Drawc> callback;

    PlacementFadeGroup(EntityGroup<Drawc> source,PlacementFade fade,Class<?> renderer){
        super(Drawc.class,false,false);
        this.source=source;this.fade=fade;this.renderer=renderer;
    }
    private void apply(Drawc d){fade.draw(d,callback);}
    @Override public void draw(Cons<Drawc> draw){
        // Both desktop renderers use a method reference at this call site. Leave other mods' passes alone.
        if(Groups.draw!=this || draw.getClass().getNestHost()!=renderer || callback!=null){source.draw(draw);return;}
        fade.restore(); // before culling, callbacks, or any possible exception inside the entity pass
        callback=draw;
        try{source.draw(filtered);}finally{callback=null;}
    }
    @Override public Seq<Drawc> checkIDCollisions(){return source.checkIDCollisions();}
    @Override public void sort(Comparator<? super Drawc> c){source.sort(c);}
    @Override public void collide(){source.collide();}
    @Override public void updatePhysics(){source.updatePhysics();}
    @Override public void update(){source.update();}
    @Override public void update(Boolf<Drawc> f){source.update(f);}
    @Override public void fixedUpdate(int a){source.fixedUpdate(a);}
    @Override public void fixedUpdate(int a,int b){source.fixedUpdate(a,b);}
    @Override public Seq<Drawc> copy(){return source.copy();}
    @Override public Seq<Drawc> copy(Seq<Drawc> out){return source.copy(out);}
    @Override public void each(Cons<Drawc> c){source.each(c);}
    @Override public void each(Boolf<Drawc> f,Cons<Drawc> c){source.each(f,c);}
    @Override public boolean useTree(){return source.useTree();}
    @Override public boolean mappingEnabled(){return source.mappingEnabled();}
    @Override public Drawc getByID(int id){return source.getByID(id);}
    @Override public void removeByID(int id){source.removeByID(id);}
    @Override public void intersect(float x,float y,float w,float h,Cons<? super Drawc> c){source.intersect(x,y,w,h,c);}
    @Override public boolean intersect(float x,float y,float w,float h,Boolf<? super Drawc> f){return source.intersect(x,y,w,h,f);}
    @Override public Seq<Drawc> intersect(float x,float y,float w,float h){return source.intersect(x,y,w,h);}
    @Override public QuadTree<?> tree(){return source.tree();}
    @Override public Seq<Drawc> rawSeq(){return source.rawSeq();}
    @Override public void resize(float x,float y,float w,float h){source.resize(x,y,w,h);}
    @Override public boolean isEmpty(){return source.isEmpty();}
    @Override public Drawc index(int i){return source.index(i);}
    @Override public int size(){return source.size();}
    @Override public boolean contains(Boolf<Drawc> f){return source.contains(f);}
    @Override public int count(Boolf<Drawc> f){return source.count(f);}
    @Override public void add(Drawc d){source.add(d);}
    @Override public int addIndex(Drawc d){return source.addIndex(d);}
    @Override public void remove(Drawc d){source.remove(d);}
    @Override public void removeIndex(Drawc d,int i){source.removeIndex(d,i);}
    @Override public void clear(){source.clear();}
    @Override public Drawc find(Boolf<Drawc> f){return source.find(f);}
    @Override public Drawc first(){return source.first();}
    @Override public Iterator<Drawc> iterator(){return source.iterator();}
    @Override public String toString(){return source.toString();}
}
