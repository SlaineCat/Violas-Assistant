package viola;

import arc.graphics.Color;
import arc.graphics.Colors;
import mindustry.ctype.UnlockableContent;

/** Interpret Arc color tags without letting an unbalanced map label tint another cell. */
final class MapName {
    static String raw(UnlockableContent c){return c.localizedName==null?c.name:c.localizedName;}
    static Color parse(String tag){
        if(tag.startsWith("#")){
            if(tag.length()!=7&&tag.length()!=9)return null;
            for(int i=1;i<tag.length();i++)if(Character.digit(tag.charAt(i),16)<0)return null;
            return Color.valueOf(tag.substring(1));
        }
        return Colors.get(tag);
    }
    static String format(String name,float alpha){
        if(name.indexOf('[')<0)return name;
        StringBuilder out=new StringBuilder();int depth=0;
        for(int i=0;i<name.length();i++){
            char ch=name.charAt(i);
            if(ch!='['){out.append(ch);continue;}
            if(name.startsWith("[[",i)){out.append("[[");i++;continue;}
            int end=name.indexOf(']',i+1);
            if(end>=0){
                String tag=name.substring(i+1,end);
                if(tag.isEmpty()){
                    if(depth>0){out.append("[]");depth--;}
                    i=end;continue;
                }
                Color c=parse(tag);
                if(c!=null){out.append("[#").append(new Color(c).a(c.a*alpha)).append(']');depth++;i=end;continue;}
            }
            out.append("[[");
        }
        while(depth-->0)out.append("[]");return out.toString();
    }
    static Color first(UnlockableContent c,Color fallback){
        String text=raw(c);int end=text.indexOf(']');
        if(text.startsWith("[")&&end>1){Color parsed=parse(text.substring(1,end));if(parsed!=null)return parsed;}
        return fallback;
    }
}
