package viola;

import java.util.*;
import java.util.zip.CRC32;
import mindustry.logic.*;
import mindustry.type.Item;
import mindustry.world.Block;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;
import static java.nio.charset.StandardCharsets.UTF_8;
import static mindustry.Vars.*;

/** A portable inert program, plus a deliberately small grammar (not a heuristic mlog scan). */
final class CourierLogic {
    static final String header="stop\nset violaCourierV1 \"";
    private static final String chunk="set violaBackup \"";
    private static final int width=160, limit=102400;
    private static final Map<String,Boolean> checked=new WeakHashMap<>();

    // Stop precedes all payload statements. Formatting in the native editor keeps both opcodes.
    static String mark(String code){
        if(code.length()>limit)return null;
        byte[] bytes=code.getBytes(UTF_8);
        if(bytes.length>limit||!new String(bytes,UTF_8).equals(code))return null;
        var crc=new CRC32();crc.update(bytes);
        var data=Base64.getEncoder().encodeToString(bytes);
        if(2+(data.length()+width-1)/width>LExecutor.maxInstructions)return null;
        var result=new StringBuilder(header).append(crc.getValue()).append("\"\n");
        for(int i=0;i<data.length();i+=width)result.append(chunk).append(data,i,Math.min(i+width,data.length())).append("\"\n");
        return result.length()<=limit?result.toString():null;
    }

    static String restore(String code){
        if(code.length()>limit||!code.startsWith(header))return null;
        var data=new StringBuilder();
        int start=code.indexOf('\n',header.length())+1;
        if(start==0)return null;
        while(start<code.length()){
            int end=code.indexOf('\n',start);
            if(!code.startsWith(chunk,start)||end<=start+chunk.length()||code.charAt(end-1)!='"')return null;
            data.append(code,start+chunk.length(),end-1);start=end+1;
        }
        try{
            String original=new String(Base64.getDecoder().decode(data.toString()),UTF_8);
            return code.equals(mark(original))?original:null;
        }catch(IllegalArgumentException invalid){return null;}
    }

    static boolean marked(String code){
        return code.startsWith(header)&&checked.computeIfAbsent(code,s->restore(s)!=null);
    }

    private final List<String> lines=new ArrayList<>();
    private final Map<String,Block> targets=new HashMap<>();
    private final Set<String> served=new HashSet<>();
    private final Set<String> variables=new HashSet<>();
    private final Set<String> goods=new LinkedHashSet<>();
    private int pos;

    // Raw source must match the grammar too: LAssembler alone silently drops unknown statements.
    static String delivery(LogicBuild p){
        if(p.code.isBlank()||p.code.length()>limit||p.links.isEmpty()||marked(p.code))return null;
        Map<String,Block> links=new LinkedHashMap<>();
        for(var link:p.links){
            var target=CourierProcessors.linked(p,link);
            boolean empty=target==null&&world.tile(link.x,link.y)!=null&&world.tile(link.x,link.y).block()==mindustry.content.Blocks.air;
            if(!empty&&target==null||links.put(link.name,empty?mindustry.content.Blocks.air:target.block)!=null)return null;
        }
        return delivery(p.code,links);
    }
    static String delivery(String code,Map<String,Block> links){
        if(code==null||code.isBlank()||code.length()>limit||links.isEmpty()||code.startsWith(header))return null;
        var parser=new CourierLogic();
        for(var link:links.entrySet()){
            if(!identifier(link.getKey()))return null;
            if(link.getValue()==mindustry.content.Blocks.air&&link.getKey().matches("sorter[12]"))continue;
            if(!CourierGoods.supports(link.getValue()))return null;
            parser.targets.put(link.getKey(),link.getValue());
        }
        if(parser.targets.isEmpty())return null;
        for(String raw:code.split("\r?\n")){
            for(int i=0;i<raw.length();i++)if(raw.charAt(i)<' '&&raw.charAt(i)!='\t')return null;
            String line=raw.trim().replaceAll("[ \\t]+"," ");
            if(line.isEmpty()||line.startsWith("#"))continue;
            if(line.contains(";")||parser.lines.size()>=LExecutor.maxInstructions)return null;
            parser.lines.add(line);
        }
        // Parse instructions only. Never assemble or execute an untrusted schematic.
        try{
            String canonical=LAssembler.write(LAssembler.read(code,false));
            if(!canonical.equals(String.join("\n",parser.lines)+"\n"))return null;
        }catch(RuntimeException invalid){return null;}
        if(parser.simple())return String.join(", ",parser.goods);
        return CourierProgram.delivery(parser.lines,parser.targets);
    }
    private boolean simple(){
        while(at("ubind"))if(!route())return false;
        if(line().equals("end")||line().equals("jump 0 always 0 0"))pos++;
        return pos==lines.size()&&served.size()==targets.size();
    }
    private String line(){return pos<lines.size()?lines.get(pos):"";}
    private boolean at(String op){return line().equals(op)||line().startsWith(op+" ");}
    private String[] next(){String s=line();pos++;return s.split(" ");}
    private static boolean identifier(String name){
        return name!=null&&name.matches("[a-zA-Z_][a-zA-Z_0-9-]*")&&logicVars.get(name)==null;
    }
    private boolean variable(String name){return identifier(name)&&!targets.containsKey(name)&&variables.add(name);}
    private static boolean amount(String n){return n.matches("[1-9][0-9]{0,8}");}
    private static boolean movement(String[] cmd,String x,String y){
        return cmd.length==7&&cmd[0].equals("ucontrol")&&cmd[2].equals(x)&&cmd[3].equals(y)
            &&cmd[5].equals("0")&&cmd[6].equals("0")&&((cmd[1].equals("move")&&cmd[4].equals("0"))
            ||(cmd[1].equals("approach")&&amount(cmd[4])));
    }

    // A complete route is bind, friendly core, optional loaded/empty branch, pickup, delivery.
    // Coordinates may only drive movement to that exact source/destination. No arbitrary jumps.
    private boolean route(){
        variables.clear();
        String[] bind=next();
        if(bind.length!=2||!bind[1].startsWith("@"))return false;
        var unit=content.unit(bind[1].substring(1));
        if(unit==null||!unit.logicControllable||unit.itemCapacity<=0||logicVars.get(bind[1])==null||logicVars.get(bind[1]).objval!=unit)return false;
        if(!at("ulocate building core false @copper"))return false;
        String[] core=next();
        if(core.length!=9)return false;
        for(int i=5;i<9;i++)if(!variable(core[i]))return false;
        String branch=null,count=null;
        if(at("sensor")){
            String[] sense=next();
            if(sense.length!=4||!variable(sense[1])||!sense[2].equals("@unit")||!sense[3].equals("@totalItems"))return false;
            count=sense[1];branch=line();pos++;
        }
        if((at("ucontrol move")||at("ucontrol approach"))&&!movement(next(),core[5],core[6]))return false;
        if(!at("ucontrol itemTake"))return false;
        String[] take=next();
        if(take.length!=7||!take[2].equals(core[8])||!take[3].startsWith("@")||!amount(take[4])||!take[5].equals("0")||!take[6].equals("0"))return false;
        Item item=content.item(take[3].substring(1));
        if(item==null||logicVars.get(take[3])==null||logicVars.get(take[3]).objval!=item)return false;
        if(branch!=null){
            if(!line().equals("jump 0 always 0 0"))return false;
            pos++;
            if(!branch.equals("jump "+pos+" greaterThan "+count+" 0"))return false;
        }
        String destination=null;
        if(at("sensor")){
            String[] x=next(),y=next();
            if(x.length!=4||y.length!=4||!y[0].equals("sensor")||!variable(x[1])||!variable(y[1])||!x[2].equals(y[2])
                ||!x[3].equals("@x")||!y[3].equals("@y")||!movement(next(),x[1],y[1]))return false;
            destination=x[2];
        }
        if(!at("ucontrol itemDrop"))return false;
        String[] drop=next();
        if(drop.length!=7||!amount(drop[3])||!drop[4].equals("0")||!drop[5].equals("0")||!drop[6].equals("0"))return false;
        Block block=targets.get(drop[2]);
        if(block==null||(destination!=null&&!destination.equals(drop[2]))||!CourierGoods.supports(block,item))return false;
        served.add(drop[2]);goods.add(item.localizedName);
        return true;
    }
}
