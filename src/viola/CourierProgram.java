package viola;

import java.util.*;
import mindustry.content.Items;
import mindustry.world.Block;
import static mindustry.Vars.*;

/** Pure delivery loops: validate all effects, including instructions skipped by a jump.
 * Unknown command, overwritten endpoint or ambiguous coordinate = leave the program alone. */
final class CourierProgram {
    private final Map<String,Block> targets;
    private final Set<String> cores=new HashSet<>(),indexed=new HashSet<>(),served=new HashSet<>(),returns=new HashSet<>();
    private final Map<String,Set<String>> coordinates=new HashMap<>();
    private final Map<String,Set<String>> writes=new HashMap<>(),choices=new HashMap<>();
    private final Set<String> goods=new LinkedHashSet<>();
    private final List<String[]> controls=new ArrayList<>();
    private boolean bound,source,destination,advanced;
    private CourierProgram(Map<String,Block> targets){this.targets=targets;}
    static String delivery(List<String> lines,Map<String,Block> targets){
        var program=new CourierProgram(targets);
        for(String line:lines)if(!program.read(line.split(" "),lines.size()))return null;
        if(!program.bound||program.cores.isEmpty()||!program.returns.containsAll(program.returnVariables))return null;
        for(var op:program.controls)if(!program.control(op))return null;
        if(!program.advanced||!program.source||!program.destination||program.goods.isEmpty()||!program.served.containsAll(targets.keySet()))return null;
        return String.join(", ",program.goods);
    }
    private final Set<String> returnVariables=new HashSet<>();
    private boolean write(String name,String role){
        if(name.startsWith("@")||name.equals("sorter2")||name.equals("message1")||targets.containsKey(name)||name.equals("null")||name.equals("true")||name.equals("false"))return false;
        var set=writes.computeIfAbsent(name,k->new HashSet<>());set.add(role);
        return set.size()==1||set.stream().allMatch(s->s.equals("value")||s.equals("choice"));
    }
    private boolean axis(String name,String origin,String axis){
        coordinates.computeIfAbsent(name,k->new HashSet<>()).add(origin);return write(name,axis);
    }
    private boolean read(String[] a,int size){
        switch(a[0]){
            case "ubind" -> {
                if(a.length!=2)return false;
                if(a[1].startsWith("@")){
                    var u=content.unit(a[1].substring(1));
                    if(u==null||!u.logicControllable||u.itemCapacity<=0)return false;
                    bound=true;
                }
            }
            case "ulocate" -> {
                if(a.length!=9||!a[1].equals("building")||!a[2].equals("core")||!(a[3].equals("false")||a[3].equals("0")))return false;
                cores.add(a[8]);
                return write(a[8],"core")&&axis(a[5],a[8],"@x")&&axis(a[6],a[8],"@y")&&write(a[7],"value");
            }
            case "getlink" -> {
                if(a.length!=3)return false;
                advanced=true;indexed.add(a[1]);return write(a[1],"link");
            }
            case "sensor" -> {
                if(a.length!=4)return false;
                if(a[3].equals("@x")||a[3].equals("@y"))return axis(a[1],a[2],a[3]);
                return write(a[1],"value");
            }
            case "set" -> {
                if(a.length!=3)return false;
                if(a[1].equals("@counter")){returnVariables.add(a[2]);return true;}
                if(a[2].startsWith("@")&&content.item(a[2].substring(1))!=null){
                    choices.computeIfAbsent(a[1],k->new HashSet<>()).add(a[2]);return write(a[1],"choice");
                }
                return write(a[1],"value");
            }
            case "op" -> {
                if(a.length!=5)return false;
                if(a[1].equals("add")&&a[3].equals("@counter")&&a[4].equals("1")){
                    returns.add(a[2]);return write(a[2],"return");
                }
                return write(a[2],"value");
            }
            case "jump" -> {
                if(a.length!=5||!a[1].matches("-?\\d{1,5}"))return false;
                int to=Integer.parseInt(a[1]);return to>=-1&&to<size;
            }
            case "print" -> {return true;}
            case "printflush" -> {return a.length==2&&a[1].equals("message1")&&!targets.containsKey(a[1]);} // absent status display only
            case "end" -> {return a.length==1;}
            case "control" -> {
                // An optional sorter indicator without a real link is inert. A live sorter is never eligible.
                return a.length==7&&a[1].equals("config")&&a[2].equals("sorter2")&&!targets.containsKey(a[2]);
            }
            case "ucontrol" -> {if(a.length!=7)return false;controls.add(a);}
            default -> {return false;}
        }
        return true;
    }
    private boolean routePoint(String x,String y){
        if(x.equals("@thisx")&&y.equals("@thisy"))return true;
        var origins=coordinates.get(x);
        if(origins==null||!origins.equals(coordinates.get(y))||!writes.get(x).contains("@x")||!writes.get(y).contains("@y"))return false;
        for(var origin:origins){
            if(cores.contains(origin))source=true;
            else if(indexed.contains(origin)||targets.containsKey(origin))destination=true;
            else return false;
        }
        return true;
    }
    private boolean control(String[] a){
        switch(a[1]){
            case "move","approach" -> {return routePoint(a[2],a[3]);}
            case "within" -> {return write(a[5],"value");}
            case "flag","boost","unbind" -> {advanced=true;return true;}
            case "itemTake" -> {
                if(!cores.contains(a[2])||a[4].equals("0"))return false;
                if(!a[3].startsWith("@"))advanced=true;
                Set<String> options=a[3].startsWith("@")?Set.of(a[3]):choices.get(a[3]);
                if(options==null)return false;
                boolean ok=false;
                for(String option:options){
                    var item=content.item(option.substring(1));
                    if((item==Items.phaseFabric||item==Items.silicon)&&targets.values().stream().anyMatch(b->CourierGoods.supports(b,item))){
                        goods.add(item.localizedName);ok=true;
                    }else if(indexed.isEmpty())return false;
                }
                return ok;
            }
            case "itemDrop" -> {
                if(a[3].equals("0"))return false;
                if(cores.contains(a[2]))return true;
                if(indexed.contains(a[2]))served.addAll(targets.keySet());
                else if(targets.containsKey(a[2]))served.add(a[2]);else return false;
                return true;
            }
            default -> {return false;}
        }
    }
}
