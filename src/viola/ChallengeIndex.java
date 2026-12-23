package viola;

import java.util.*;
import mindustry.type.Sector;
import mindustry.content.Planets;

/** Vanilla 160.8 terrain survey (ChallengeIndexChecks all), not campaign discovery data. */
final class ChallengeIndex {
    private record Entry(boolean attack,Set<String> resources){}
    private static final Map<Integer,Entry> sectors=new HashMap<>();
    private static void add(int offset,boolean attack,String names,int... ids){
        var entry=new Entry(attack,Set.of(names.split(",")));
        for(int id:ids)sectors.put(offset+id,entry);
    }
    private static Entry entry(Sector s){return sectors.get((s.planet==Planets.erekir?1000:0)+s.id);}
    static boolean attack(Sector s){return entry(s)!=null&&entry(s).attack;}
    static Set<String> resources(Sector s){var e=entry(s);return e==null?Set.of():e.resources;}
    static {
        add(1000,false,"arkycite,beryllium,graphite,slag,thorium,tungsten",3,5);
        add(1000,true,"beryllium,graphite",10);
        add(1000,true,"arkycite,beryllium,graphite,slag,thorium,tungsten",12,37,58);
        add(1000,true,"beryllium,graphite,slag,tungsten",14,19);
        add(1000,true,"arkycite,beryllium,graphite,thorium,tungsten",18);
        add(1000,true,"arkycite,beryllium,graphite,tungsten",25);
        add(1000,true,"arkycite,beryllium,graphite,slag,tungsten",29,30,43);
        add(1000,false,"arkycite,beryllium,graphite,slag,tungsten",36,39);
        add(1000,true,"beryllium,graphite,slag",41);
        add(1000,true,"beryllium,graphite,tungsten",88);
        add(0,true,"coal,copper,lead,oil,sand,scrap,thorium,titanium,water",0,6,13,19,47,66,67,76,111,127,133,142,143,162,204,217,247,254,264,265);
        add(0,false,"copper,lead,sand,water",1,48,93,101,157);
        add(0,false,"copper,lead,sand",2);
        add(0,false,"copper,lead,sand,scrap,water",3,12,37,45,100,103,154,174,183);
        add(0,false,"coal,copper,lead,thorium,titanium,water",4,120);
        add(0,false,"coal,copper,lead,thorium,titanium",5,7);
        add(0,false,"coal,copper,lead,oil,sand,scrap,titanium,water",8,18,52,56,59,72,83,84,91,132,134,138,139,150,159,167,175,177,179,186,187,188,193,195,253,268,270);
        add(0,false,"coal,copper,lead,scrap,titanium,water",9,63,198,206,250);
        add(0,false,"coal,copper,lead,sand,scrap,titanium,water",10,14,21,31,44,65,97,144,146,149,199,220,223,238,267);
        add(0,false,"coal,copper,lead,scrap,thorium,titanium",11,28);
        add(0,false,"coal,copper,lead,oil,sand,scrap,water",15,34,36,38,49,78,136,155,178,212);
        add(0,true,"coal,copper,lead,sand,scrap,thorium,titanium,water",16,55,161,192,197,207,225,240,248);
        add(0,false,"coal,copper,lead,oil,sand,water",17,135,137,216,252);
        add(0,true,"coal,copper,lead,oil,sand,thorium,titanium,water",20,30,69,75,92,116,165,180,185,191,213,230,259);
        add(0,false,"coal,copper,lead,sand,scrap,water",22,23,32,33,39,41,50,51,74,81,82,102,104,105,106,107,108,109,152,160,190,201,203,205,219,237,251);
        add(0,true,"coal,copper,lead,sand,thorium,titanium,water",24,54,176);
        add(0,false,"coal,copper,lead,oil,sand,scrap,thorium,titanium,water",25,57,60,73,80,87,88,95,99,113,114,122,124,125,131,163,166,181,224,229,231,233,234,235,257,258,261,262,263);
        add(0,false,"coal,copper,lead,sand,titanium,water",26,46,89,151,239);
        add(0,true,"coal,copper,cryofluid,lead,oil,sand,thorium,titanium,water",27,242,244,245);
        add(0,false,"coal,copper,lead,oil,sand,thorium,titanium,water",29,58,61,70,117,123,126,129,130,140,148,158,173,226,256);
        add(0,false,"copper,lead,oil,sand,water",35);
        add(0,false,"coal,copper,lead,sand,water",40,42,43,77,90,96,110,153,156,172,184,215);
        add(0,false,"coal,copper,lead,scrap,thorium,titanium,water",53,232,266);
        add(0,false,"coal,copper,lead,sand,scrap,thorium,titanium,water",62,68,79,119,121,128,147,228,249,255,271);
        add(0,false,"coal,copper,lead",64);
        add(0,false,"coal,copper,lead,oil,sand,titanium,water",71,141,145,168,189,194,196,208,209,210,218,222,241,269);
        add(0,true,"coal,copper,lead,sand,scrap,titanium,water",85,200,214);
        add(0,true,"coal,copper,lead,sand,titanium,water",86);
        add(0,true,"coal,copper,lead,oil,sand,scrap,titanium",94);
        add(0,true,"coal,copper,lead,sand,scrap,titanium",98);
        add(0,false,"coal,copper,lead,sand,thorium,titanium,water",112,115,164,227);
        add(0,false,"coal,copper,lead,sand,scrap,thorium,titanium",118,260);
        add(0,false,"coal,copper,lead,oil,sand,scrap,thorium,titanium",169);
        add(0,false,"copper,lead,scrap,water",170);
        add(0,false,"coal,copper,lead,water",171,182);
        add(0,false,"coal,copper,lead,sand,scrap,titanium",202);
        add(0,false,"coal,copper,lead,titanium,water",211);
        add(0,true,"coal,copper,lead,sand,water",221);
        add(0,false,"coal,copper,lead,scrap,water",236);
        add(0,true,"coal,copper,cryofluid,lead,oil,sand,scrap,thorium,titanium,water",243,246);
    }
}
