package viola;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.Fill;
import arc.math.Mathf;
import arc.math.geom.Rect;
import static mindustry.Vars.tilesize;

/** Mindustry tile coordinates are centers. Grid lines lie half a tile away. */
final class PanelGrid {
    static boolean enabled(){return Core.settings.getInt("va-panel-grid",0)==1;}
    static float snapPixels(){return Mathf.clamp(Core.settings.getInt("va-panel-snap",35),0,120)*.5f;}
    static float edge(float v){return (float)Math.floor(v/tilesize)*tilesize+tilesize*.5f;}
    static float size(float v){return (float)Math.ceil(v/tilesize)*tilesize;}

    /** Pick each axis independently from the raw pointer, never the previous snapped box. */
    static final class Snap {
        private float x,y,w,h,dx,dy,range,extension;
        void start(Rect box,float x,float y,float range){
            this.x=x;this.y=y;w=box.width;h=box.height;this.range=range;
            extension=Math.min(2*tilesize,range*2);dx=dy=Float.POSITIVE_INFINITY;
        }
        private static float nearer(float a,float b){return Math.abs(a)<=Math.abs(b)?a:b;}
        void consider(Rect b){
            float left=b.x-x-w,right=b.x+b.width-x,below=b.y-y-h,above=b.y+b.height-y;
            float gapX=Math.max(left,-right),gapY=Math.max(below,-above);
            if(gapY<=extension){
                float d=nearer(left,right);
                if(Math.abs(d)<=Math.min(range,(w+b.width)*.25f))dx=nearer(dx,d);
                float align=nearer(b.x-x,right-w);
                if(Math.abs(align)<=Math.min(range,Math.min(w,b.width)*.4f))dx=nearer(dx,align);
            }
            if(gapX<=extension){
                float d=nearer(below,above);
                if(Math.abs(d)<=Math.min(range,(h+b.height)*.25f))dy=nearer(dy,d);
                float align=nearer(b.y-y,above-h);
                if(Math.abs(align)<=Math.min(range,Math.min(h,b.height)*.4f))dy=nearer(dy,align);
            }
        }
        void apply(Rect box){box.setPosition(Float.isFinite(dx)?x+dx:x,Float.isFinite(dy)?y+dy:y);}
    }

    private float alpha;
    private final Rect area=new Rect();
    void reset(){alpha=0;}
    static Rect bounds(Rect box,int tiles,Rect out){
        float margin=tilesize*Mathf.clamp(tiles,1,32);
        return out.set(box.x-margin,box.y-margin,box.width+2*margin,box.height+2*margin);
    }
    // Each line intersects the rectangular panel dilated by a disk, not a larger square.
    static float reach(float offset,float radius){return Mathf.sqrt(Math.max(0,radius*radius-offset*offset));}
    static float weight(float distance,float radius){
        return Mathf.clamp((radius-distance)/Math.min(3*tilesize,radius*.45f));
    }
    private final Rect box=new Rect();
    private float radius,half;
    void draw(Rect moving){
        if(!enabled()){reset();return;}
        alpha=Mathf.approach(alpha,moving!=null?1:0,Core.graphics.getDeltaTime()*7);
        if(alpha<=0)return;
        if(moving!=null){
            box.set(moving);bounds(box,Core.settings.getInt("va-panel-radius",8),area);
            radius=box.x-area.x;
        }
        half=Mathf.clamp(Core.camera.width/Core.graphics.getWidth(),.12f,.8f);
        for(float x=area.x;x<=area.x+area.width;x+=tilesize)stripe(true,x,box.x,box.width,box.y,box.height);
        for(float y=area.y;y<=area.y+area.height;y+=tilesize)stripe(false,y,box.y,box.height,box.x,box.width);
    }
    private void stripe(boolean vertical,float at,float start,float width,float lo,float length){
        float d=Math.max(0,Math.max(start-at,at-start-width));
        if(d>=radius)return;
        float end=reach(d,radius),solid=reach(d,Math.max(radius-3*tilesize,radius*.55f));
        float color=Color.toFloatBits(.88f,.9f,.92f,.46f*alpha*weight(d,radius));
        float clear=Color.toFloatBits(.88f,.9f,.92f,0f),hi=lo+length;
        strip(vertical,at,lo-end,lo-solid,clear,color);
        strip(vertical,at,lo-solid,hi+solid,color,color);
        strip(vertical,at,hi+solid,hi+end,color,clear);
    }
    private void strip(boolean vertical,float at,float a,float b,float ca,float cb){
        float l=at-half,r=at+half;
        if(vertical)Fill.quad(l,a,ca,l,b,cb,r,b,cb,r,a,ca);
        else Fill.quad(a,l,ca,a,r,ca,b,r,cb,b,l,cb);
    }
}
