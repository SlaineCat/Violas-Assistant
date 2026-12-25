package viola;

import arc.Core;
import arc.Events;
import arc.func.Boolp;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.gl.Shader;
import arc.math.Mat;
import arc.util.Log;
import java.lang.reflect.*;
import mindustry.core.Renderer;
import mindustry.game.EventType.Trigger;
import mindustry.graphics.*;
import mindustry.world.Block;
import mindustry.world.blocks.defense.*;
import static mindustry.Vars.*;

/** Desktop 160.8 / X B518: drawPlace and drawSelect call Drawf directly, with no
 * cancellable event. Only observe the matching deferred Renderer callback. */
final class CoverageRings {
    private Queue queue;
    private boolean disabled;

    static void install(Boolp active,Boolp heal){
        var rings=new CoverageRings();
        Events.run(Trigger.drawOver,()->{
            if(rings.disabled || mobile || control==null || control.input==null || player==null)return;
            try{
                if(!active.get())return;
                var in=control.input;
                Block block=in.block;
                boolean place=block!=null;
                if(!place){
                    if(Core.scene.hasMouse())return;
                    var mouse=Core.input.mouseWorld(in.getMouseX(),in.getMouseY());
                    var build=world.buildWorld(mouse.x,mouse.y);
                    if(build==null || build.team!=player.team())return;
                    block=build.block;
                }
                if(!matches(block,heal.get()) || Core.batch==null)return;
                Class<?> type=Core.batch.getClass();
                if(type!=SpriteBatch.class && !type.getName().equals("arc.graphics.g2d.MySpriteBatch")
                    && !type.getName().equals("arc.graphics.g2d.MySpriteBatchBase"))return;
                if(rings.queue==null || rings.queue.type!=type)rings.queue=new Queue(type);
                rings.queue.wrap(Core.batch,Renderer.class,block,place,active,heal);
            }catch(ReflectiveOperationException | RuntimeException | LinkageError e){
                rings.disabled=true;
                Log.warn("Viola: keeping native projector ranges. @",e);
            }
        });
    }

    static boolean matches(Block b,boolean heal){
        return heal ? b instanceof MendProjector || b instanceof RegenProjector : b instanceof OverdriveProjector;
    }

    // Same queue contract as PlacementFadeRange. Leave a callback owned by another mod alone.
    static final class Queue {
        final Class<?> type;
        final Field requests,keys,count,run,sort,flushing;
        Queue(Class<?> type)throws ReflectiveOperationException{
            this.type=type;
            var base=type.getName().equals("arc.graphics.g2d.MySpriteBatch")?type.getSuperclass():type;
            requests=base.getDeclaredField("requests");keys=base.getDeclaredField("requestZ");count=base.getDeclaredField("numRequests");
            sort=base.getDeclaredField("sort");flushing=base.getDeclaredField("flushing");
            run=requests.getType().componentType().getDeclaredField("run");
            for(var f:new Field[]{requests,keys,count,run,sort,flushing})f.setAccessible(true);
        }
        void wrap(Batch batch,Class<?> renderer,Block b,boolean place,Boolp active,Boolp heal)throws IllegalAccessException{
            if(!sort.getBoolean(batch) || flushing.getBoolean(batch))return;
            Object[] entries=(Object[])requests.get(batch);
            int[] z=(int[])keys.get(batch);
            int key=Float.floatToRawIntBits((place?Layer.plans:Layer.overlayUI)+16f);
            for(int i=count.getInt(batch)-1;i>=0;i--){
                if(z[i]!=key)continue;
                Runnable original=(Runnable)run.get(entries[i]);
                if(original==null)continue;
                var host=original.getClass().getNestHost();
                // Registered after PlacementFade: its X unit-hover wrapper can cover a
                // projector under that unit. Keep that callback and its own finally intact.
                if(host!=renderer && (place || !host.getName().equals("viola.PlacementFadeRange")))continue;
                var proxy=new Filter(batch,b,place);
                run.set(entries[i],(Runnable)()->{
                    boolean enabled;
                    try{enabled=Core.batch==batch && active.get() && matches(b,heal.get());}
                    catch(RuntimeException | LinkageError unavailable){enabled=false;}
                    if(!enabled){original.run();return;}
                    // Draw.batch flushes and lacks finally. Never flush a sorting queue from inside itself.
                    Core.batch=proxy;
                    try{original.run();}
                    finally{if(Core.batch==proxy)Core.batch=batch;}
                });
                return;
            }
        }
    }

    private static final class Filter extends Batch {
        final Batch source;
        final Class<?> owner;
        final boolean place,square;
        final int optional;
        boolean skip,outline;
        int circles;
        static final StackWalker walker=StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
        Filter(Batch source,Block b,boolean place){
            this.source=source;this.place=place;square=b instanceof RegenProjector;
            owner=place ? (square?RegenProjector.class:b instanceof MendProjector?MendProjector.class:OverdriveProjector.class)
                : (square?RegenProjector.RegenProjectorBuild.class:b instanceof MendProjector?MendProjector.MendBuild.class:OverdriveProjector.OverdriveBuild.class);
            Color phase=b instanceof MendProjector m?m.phaseColor:b instanceof OverdriveProjector o && o.hasBoost?o.phaseColor:null;
            optional=place && phase!=null?rgb(phase.toFloatBits()):-1;
        }
        static int rgb(float packed){return Float.floatToRawIntBits(packed)&0xffffff;}

        // Drawf uses two strokes (gray 3, color 1) then Draw.reset. The square uses
        // dashLine -> dashRect -> dashSquare. Only inspect candidate color changes,
        // never individual vertices, and require the direct projector caller.
        boolean belongs(boolean hint){
            return walker.walk(frames->{
                var it=frames.limit(20).iterator();
                boolean found=false;
                while(it.hasNext()){
                    var frame=it.next();
                    if(frame.getDeclaringClass()==Drawf.class){
                        if(frame.getMethodName().equals(hint?"selected":square?"dashSquare":"dashCircle"))found=true;
                    }else if(found){
                        if(frame.getDeclaringClass()!=owner)return false;
                        // B518's additional phase-colored target pass; never discard base marks
                        // on color alone (vanilla MendProjector uses identical colors).
                        if(hint)return frame.getMethodName().equals(owner==MendProjector.class?"lambda$drawPlace$6":"lambda$drawPlace$1");
                        return frame.getMethodName().equals(place?"drawPlace":"drawSelect");
                    }
                }
                return false;
            });
        }
        @Override protected void setPackedColor(float value){
            int color=rgb(value);
            boolean inner=outline && Lines.getStroke()==1;
            outline=Lines.getStroke()==3 && color==rgb(Pal.gray.toFloatBits()) && belongs(false);
            if(outline && !square)circles++;
            skip=outline || inner && belongs(false) || circles==2 && color==optional && belongs(true);
            call(colorSet,value);
        }
        @Override protected void draw(Texture texture,float[] vertices,int offset,int count){
            if(!skip)call(verticesDraw,texture,vertices,offset,count);
        }
        @Override protected void draw(TextureRegion region,float x,float y,float ox,float oy,float w,float h,float rotation){
            if(!skip)call(regionDraw,region,x,y,ox,oy,w,h,rotation);
        }

        // Batch's forwarding surface is protected. Resolve all signatures before installing
        // the wrapper; retain the real batch's colors, matrices, shaders, blending and z.
        static Method method(String name,Class<?>... args){
            try{var m=Batch.class.getDeclaredMethod(name,args);m.setAccessible(true);return m;}
            catch(ReflectiveOperationException e){throw new ExceptionInInitializerError(e);}
        }
        Object call(Method m,Object... args){
            try{return m.invoke(source,args);}
            catch(InvocationTargetException e){
                if(e.getCause() instanceof RuntimeException r)throw r;
                if(e.getCause() instanceof Error error)throw error;
                throw new IllegalStateException(e.getCause());
            }catch(IllegalAccessException e){throw new IllegalStateException(e);}
        }
        static final Method colorSet=method("setPackedColor",float.class),colorGet=method("getPackedColor"),
            mixSet=method("setPackedMixColor",float.class),mixGet=method("getPackedMixColor"),
            verticesDraw=method("draw",Texture.class,float[].class,int.class,int.class),
            regionDraw=method("draw",TextureRegion.class,float.class,float.class,float.class,float.class,float.class,float.class,float.class),
            runDraw=method("draw",Runnable.class),depth=method("z",float.class),sort=method("setSort",boolean.class),
            flushBatch=method("flush"),discardBatch=method("discard"),blend=method("setBlending",Blending.class),getBlend=method("getBlending"),
            project=method("setProjection",Mat.class),getProject=method("getProjection"),transform=method("setTransform",Mat.class),getMatrix=method("getTransform"),
            use=method("setShader",Shader.class),applyShader=method("setShader",Shader.class,boolean.class),current=method("getShader");
        @Override protected float getPackedColor(){return (float)call(colorGet);}
        @Override protected void setPackedMixColor(float c){call(mixSet,c);}
        @Override protected float getPackedMixColor(){return (float)call(mixGet);}
        @Override protected void draw(Runnable r){call(runDraw,r);}
        @Override protected void z(float v){call(depth,v);}
        @Override protected void setSort(boolean v){call(sort,v);}
        @Override protected void flush(){call(flushBatch);}
        @Override protected void discard(){call(discardBatch);}
        @Override protected void setBlending(Blending b){call(blend,b);}
        @Override protected Blending getBlending(){return (Blending)call(getBlend);}
        @Override protected void setProjection(Mat m){call(project,m);}
        @Override protected Mat getProjection(){return (Mat)call(getProject);}
        @Override protected void setTransform(Mat m){call(transform,m);}
        @Override protected Mat getTransform(){return (Mat)call(getMatrix);}
        @Override protected void setShader(Shader s){call(use,s);}
        @Override protected void setShader(Shader s,boolean apply){call(applyShader,s,apply);}
        @Override protected Shader getShader(){return (Shader)call(current);}
    }
}
