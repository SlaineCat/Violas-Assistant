package viola;

import java.io.*;
import java.lang.reflect.InvocationTargetException;
import java.net.*;
import java.nio.file.Path;
import mindustry.core.Version;
import java.util.concurrent.*;
import mindustry.Vars;
import mindustry.content.Planets;
import mindustry.type.Sector;

/** Even a map-only preview changes game statics; world generation also fires events and changes sector.info. */
final class ChallengeMaps implements AutoCloseable {
    private static final String generator="viola.ChallengeGenerator";
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{
        Thread t=new Thread(r,"Viola-sector");t.setDaemon(true);return t;
    });
    private URLClassLoader loader;
    private Object instance;
    private Throwable initFailure;
    private void init() throws Exception{
        if(instance!=null)return;
        if(initFailure!=null)throw new IllegalStateException(Lang.t("区块生成器初始化失败","Could not initialize sector generator"),initFailure);
        URL game=Vars.class.getProtectionDomain().getCodeSource().getLocation();
        loader=new URLClassLoader(new URL[]{game},ClassLoader.getPlatformClassLoader()){
            @Override protected Class<?> findClass(String name)throws ClassNotFoundException{
                if(!name.equals(generator))return super.findClass(name);
                try(var in=ChallengeMaps.class.getResourceAsStream("ChallengeGenerator.class")){
                    if(in==null)throw new ClassNotFoundException(name);
                    byte[] code=in.readAllBytes();return defineClass(name,code,0,code.length);
                }catch(IOException e){throw new ClassNotFoundException(name,e);}
            }
        };
        var thread=Thread.currentThread();var previous=thread.getContextClassLoader();
        try{
            thread.setContextClassLoader(loader);
            instance=loader.loadClass(generator).getConstructor().newInstance();
        }catch(Exception|LinkageError failure){
            initFailure=failure;thread.setContextClassLoader(previous);
            try{loader.close();}catch(IOException close){failure.addSuppressed(close);}
            loader=null;throw failure;
        }
    }
    private final Path root;
    private final String version;
    ChallengeMaps(){
        this(Vars.dataDirectory.file().toPath(),(Version.build+"."+Version.revision+"-"+Version.modifier+"-"+Version.commitHash)
            .replaceAll("[^A-Za-z0-9._-]","_"));
    }
    ChallengeMaps(Path root,String version){this.root=root;this.version=version;}
    CompletableFuture<byte[]> fresh(Sector s){
        boolean e=s.planet==Planets.erekir;int id=s.id;
        return CompletableFuture.supplyAsync(()->(byte[])generate("worldBytes",e,id),worker);
    }
    // Worker only. Reuse the last native raster even when the cache directory is read-only.
    private Path lastFile;
    private ChallengePreview lastImage;
    private ChallengePreview.Stamp lastStamp;
    private boolean persisted;
    // Worker counters, sampled after completion by headless regression checks.
    int cardHits,nativeReads,downscales,rasters;
    CompletableFuture<int[]> preview(Sector s,int size){return image(s,size).thenApply(ChallengePreview::pixels);}
    CompletableFuture<ChallengePreview> image(Sector s,int size){
        if(size<1||size>ChallengePreview.maxSide)throw new IllegalArgumentException("Preview size: "+size);
        boolean e=s.planet==Planets.erekir;int id=s.id;
        Path file=ChallengePreview.path(root,version,e,id);
        return CompletableFuture.supplyAsync(()->{
            boolean card=size==ChallengePreview.cardSide;
            var stamp=ChallengePreview.Stamp.read(file);
            if(card&&stamp!=null){
                var cached=ChallengePreview.load(ChallengePreview.cardPath(file),stamp);
                if(cached!=null){cardHits++;return cached;}
            }
            if(!file.equals(lastFile)||!java.util.Objects.equals(stamp,lastStamp)){
                nativeReads++;
                var source=ChallengePreview.load(file);
                if(source==null){
                    rasters++;
                    var data=(Object[])generate("raster",e,id);
                    source=new ChallengePreview((int)data[0],(int)data[1],(int[])data[2]);
                    persisted=source.save(file);
                    if(persisted)stamp=ChallengePreview.Stamp.read(file);
                }else persisted=true;
                lastFile=file;lastImage=source;lastStamp=stamp;
            }
            var result=lastImage.fit(size);
            if(result!=lastImage){
                downscales++;
                if(card&&persisted&&lastStamp!=null)result.save(ChallengePreview.cardPath(file),lastStamp);
            }
            return result;
        },worker);
    }
    private Object generate(String method,boolean e,int id){
        try{
            init();var c=instance.getClass();
            return c.getMethod(method,boolean.class,int.class).invoke(instance,e,id);
        }catch(InvocationTargetException ex){throw new CompletionException(ex.getCause());}
        catch(Exception ex){throw new CompletionException(ex);}
    }
    public void close(){
        worker.execute(()->{
            instance=null;
            try{if(loader!=null)loader.close();}catch(IOException ignored){}
            loader=null;
        });
        worker.shutdown();
    }
}
