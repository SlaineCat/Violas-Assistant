package viola;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.struct.FloatSeq;
import java.util.*;
import static mindustry.Vars.tilesize;

/** Map-aligned intensity grids. The kernel is normalized separately at each edge. */
final class FieldMap {
    int w,h,step;
    float[] plus,minus,scratch;
    final FloatSeq green=new FloatSeq(),red=new FloatSeq();
    private Pixmap pixels;
    private Texture texture;
    private TextureRegion region;
    private float cx,cy,ww,hh;
    private boolean upload;
    void rebuild(FieldState s,List<FieldState.Point> points,int width,int height){
        step=Math.max(s.radius==0?1:Math.min(4,Math.max(1,s.radius/4)),(Math.max(width,height)+1023)/1024);
        w=(width+step-1)/step;h=(height+step-1)/step;
        ww=w*step*tilesize;hh=h*step*tilesize;cx=(ww-tilesize)/2;cy=(hh-tilesize)/2;
        if(plus==null||plus.length!=w*h){plus=new float[w*h];minus=new float[w*h];scratch=new float[w*h];}
        else{Arrays.fill(plus,0);Arrays.fill(minus,0);}
        for(var p:points){
            int size=p.size(),left=Math.round(p.x()-(size-1)*.5f),bottom=Math.round(p.y()-(size-1)*.5f);
            float a=p.produced()/(size*size),b=p.consumed()/(size*size);
            for(int y=bottom;y<bottom+size;y++)for(int x=left;x<left+size;x++)if(x>=0&&y>=0&&x<width&&y<height){
                int j=(y/step)*w+x/step;plus[j]+=a;minus[j]+=b;
            }
        }
        if(s.radius>0){
            int r=(s.radius+step-1)/step;float[] weights=new float[r+1];
            double sigma=Math.max(.6,s.radius/(2.3*step));
            for(int i=0;i<=r;i++)weights[i]=(float)Math.exp(-i*i/(2*sigma*sigma));
            blur(plus,scratch,w,h,1,w,weights);blur(scratch,plus,h,w,w,1,weights);
            blur(minus,scratch,w,h,1,w,weights);blur(scratch,minus,h,w,w,1,weights);
        }
        float peak=0;
        for(int i=0;i<plus.length;i++){
            if(s.mode==1)minus[i]=0;
            if(s.mode==2)plus[i]=0;
            if(s.mode==3){float d=plus[i]-minus[i];plus[i]=Math.max(0,d);minus[i]=Math.max(0,-d);}
            peak=Math.max(peak,Math.max(plus[i],minus[i]));
        }
        s.peak=peak/(step*step);green.clear();red.clear();
        if(s.contours&&peak>0)for(float fraction:new float[]{.04f,.16f,.36f,.64f}){
            if(s.mode!=2)trace(plus,peak*fraction,green);
            if(s.mode!=1)trace(minus,peak*fraction,red);
        }
        upload=true;
    }
    static void blur(float[] src,float[] dst,int n,int rows,int stride,int pitch,float[] weights){
        Arrays.fill(dst,0);int r=weights.length-1;
        for(int x=0;x<n;x++){
            int lo=Math.max(0,x-r),hi=Math.min(n-1,x+r);float sum=0;
            for(int u=lo;u<=hi;u++)sum+=weights[Math.abs(u-x)];
            for(int row=0,base=0;row<rows;row++,base+=pitch){
                float v=src[base+x*stride];if(v==0)continue;v/=sum;
                for(int u=lo;u<=hi;u++)dst[base+u*stride]+=v*weights[Math.abs(u-x)];
            }
        }
    }
    private static float cut(float a,float b,float t){return a==b?.5f:(t-a)/(b-a);}
    // Edge order: bottom, right, top, left. Disambiguate saddles by the centre value.
    private void trace(float[] g,float t,FloatSeq lines){
        float d=step*tilesize;float[] xs=new float[4],ys=new float[4];
        for(int y=0;y<h-1;y++)for(int x=0;x<w-1;x++){
            int i=y*w+x;float a=g[i],b=g[i+1],c=g[i+1+w],e=g[i+w];
            int m=(a>=t?1:0)|(b>=t?2:0)|(c>=t?4:0)|(e>=t?8:0);
            if(m==0||m==15)continue;
            float X=(x+.5f)*d-tilesize*.5f,Y=(y+.5f)*d-tilesize*.5f;
            xs[0]=X+d*cut(a,b,t);ys[0]=Y;xs[1]=X+d;ys[1]=Y+d*cut(b,c,t);
            xs[2]=X+d*cut(e,c,t);ys[2]=Y+d;xs[3]=X;ys[3]=Y+d*cut(a,e,t);
            int edges=switch(m){case 1,14->0x30;case 2,13->0x01;case 3,12->0x31;case 4,11->0x12;case 6,9->0x02;case 7,8->0x23;
                default->((a+b+c+e>=4*t)==(m==5))?0x2301:0x1230;};
            do{int u=(edges>>4)&3,v=edges&3;lines.add(xs[u],ys[u],xs[v],ys[v]);edges>>>=8;}while(edges!=0);
        }
    }
    private void texture(FieldState s){
        if(pixels==null||pixels.width!=w||pixels.height!=h){
            dispose();pixels=new Pixmap(w,h);texture=new Texture(w,h);region=new TextureRegion(texture);
        }
        texture.setFilter(s.radius==0?Texture.TextureFilter.nearest:Texture.TextureFilter.linear);
        float max=s.peak*step*step;
        for(int i=0;i<w*h;i++){
            float k=(float)Math.sqrt(Math.max(plus[i],minus[i])/max);
            Color color=plus[i]>=minus[i]?s.positive:s.negative;
            float white=Math.max(0,k-.75f)*1.6f;
            pixels.setRaw(i%w,h-1-i/w,Color.rgba8888(color.r*(1-white)+white,color.g*(1-white)+white,color.b*(1-white)+white,Math.min(1,k*1.4f)));
        }
        texture.draw(pixels);upload=false;
    }
    private void strokes(FloatSeq lines,Color color){
        Draw.color(color,.94f);float[] p=lines.items;
        for(int i=0;i<lines.size;i+=4)Lines.line(p[i],p[i+1],p[i+2],p[i+3],false);
    }
    void draw(FieldState s){
        float z=Draw.z(),stroke=Lines.getStroke();Color saved=new Color(Draw.getColor());
        try{
            Draw.z(InfoLayer.field());Draw.color(Color.black,s.shade*.01f);Fill.rect(cx,cy,ww,hh);
            if(s.peak<=0)return;
            if(s.fill){if(upload)texture(s);Draw.color(Color.white,s.opacity*.01f);Draw.rect(region,cx,cy,ww,hh);}
            if(s.contours){Lines.stroke(.45f*step);strokes(green,s.positive);strokes(red,s.negative);}
        }finally{Draw.color(saved);Lines.stroke(stroke);Draw.z(z);}
    }
    void dispose(){if(texture!=null)texture.dispose();if(pixels!=null)pixels.dispose();texture=null;pixels=null;region=null;upload=true;}
}
