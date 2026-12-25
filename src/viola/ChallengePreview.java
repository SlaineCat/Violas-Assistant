package viola;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.zip.*;

/** Cache one checksummed, tile-resolution raster for both the card and the detail view. */
record ChallengePreview(int width,int height,int[] pixels) {
    static final int maxSide=1024,cardSide=256;
    // Derived cards follow the v2 version/planet/sector namespace, never replace the native raster.
    static Path cardPath(Path source){return source.resolveSibling("card1-"+cardSide+"-"+source.getFileName());}
    record Stamp(long bytes,long modified){
        static Stamp read(Path file){
            try{
                var a=Files.readAttributes(file,java.nio.file.attribute.BasicFileAttributes.class);
                return new Stamp(a.size(),a.lastModifiedTime().to(java.util.concurrent.TimeUnit.NANOSECONDS));
            }catch(IOException|SecurityException ignored){return null;}
        }
    }
    static Path path(Path root,String version,boolean erekir,int id){
        return root.resolve("viola-challenge-previews").resolve("v2-"+version)
            .resolve((erekir?"e":"s")+id+".gz");
    }
    // Area average instead of sampling one corner and losing thin features. Never upscale in CPU memory.
    ChallengePreview fit(int size){
        int longest=Math.max(width,height);
        if(longest<=size)return this;
        int w=Math.max(1,Math.round((float)width*size/longest));
        int h=Math.max(1,Math.round((float)height*size/longest));
        int[] out=new int[w*h];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int x0=x*width/w,x1=(x+1)*width/w,y0=y*height/h,y1=(y+1)*height/h;
            int r=0,g=0,b=0,a=0,n=(x1-x0)*(y1-y0);
            for(int j=y0;j<y1;j++)for(int i=x0;i<x1;i++){
                int c=pixels[j*width+i];
                r+=c>>>24;g+=c>>>16&255;b+=c>>>8&255;a+=c&255;
            }
            out[y*w+x]=(r/n<<24)|(g/n<<16)|(b/n<<8)|a/n;
        }
        return new ChallengePreview(w,h,out);
    }
    static ChallengePreview load(Path file){return load(file,null);}
    static ChallengePreview load(Path file,Stamp stamp){
        try(var source=Files.newInputStream(file);var in=new DataInputStream(new GZIPInputStream(source,8192))){
            if(stamp!=null&&(in.readLong()!=stamp.bytes||in.readLong()!=stamp.modified))return null;
            int w=in.readInt(),h=in.readInt();
            if(w<=0||h<=0||Math.max(w,h)>(stamp==null?maxSide:cardSide))return null;
            byte[] bytes=new byte[w*h*4];in.readFully(bytes);
            if(in.read()!=-1)return null; // Also forces gzip trailer/CRC verification.
            int[] pixels=new int[w*h];ByteBuffer.wrap(bytes).asIntBuffer().get(pixels);
            return new ChallengePreview(w,h,pixels);
        }catch(IOException|SecurityException ignored){return null;}
    }
    boolean save(Path file){return save(file,null);}
    boolean save(Path file,Stamp stamp){
        try{
            Files.createDirectories(file.getParent());
            Path temp=Files.createTempFile(file.getParent(),"preview-",".tmp");
            try{
                try(var sink=Files.newOutputStream(temp);var out=new DataOutputStream(new GZIPOutputStream(sink){
                    {def.setLevel(Deflater.BEST_SPEED);}
                })){
                    if(stamp!=null){out.writeLong(stamp.bytes);out.writeLong(stamp.modified);}
                    out.writeInt(width);out.writeInt(height);
                    byte[] bytes=new byte[pixels.length*4];ByteBuffer.wrap(bytes).asIntBuffer().put(pixels);
                    out.write(bytes);
                }
                Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);
            }finally{Files.deleteIfExists(temp);}
            return true;
        }catch(IOException|SecurityException|ReadOnlyFileSystemException ignored){return false;}
    }
}
