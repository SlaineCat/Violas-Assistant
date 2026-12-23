package viola;

import arc.Core;
import arc.struct.*;
import java.util.*;
import mindustry.content.*;
import mindustry.ctype.UnlockableContent;
import mindustry.game.*;
import mindustry.type.*;
import mindustry.world.blocks.storage.CoreBlock;
import mindustry.world.meta.BuildVisibility;
import static mindustry.Vars.*;

/** Local choice of research and cargo. No mutation of UnlockableContent, TechNode or Universe. */
final class ChallengePlan {
    static final String key="viola.challenge.", rateKey=key+"rate";
    final Sector sector;
    final ChallengeTech.Result tree;
    final Set<UnlockableContent> enabled=new HashSet<>();
    final ChallengeDifficulty difficulty;
    private final String pref;
    private final boolean remember;
    private final Map<Item,Integer> cargo=new HashMap<>(),rates=new HashMap<>();
    private CoreBlock preferred;
    private Schematic selected;
    private boolean half;
    Schematic blueprint;

    ChallengePlan(Sector s){this(s,true);}
    private ChallengePlan(Sector s,boolean remember){
        sector=s;tree=ChallengeTech.analyze(s);difficulty=new ChallengeDifficulty(s.planet);
        this.remember=remember;pref="va-launch-"+s.planet.name+"-";
        half=remember&&Core.settings.getBool(pref+"half",true);
        if(remember){
            var block=content.block(Core.settings.getString(pref+"core",""));
            if(block instanceof CoreBlock c&&tree.all().contains(c)){
                preferred=c;
                String id=Core.settings.getString(pref+"schematic","");
                if(!id.isEmpty()&&schematics!=null)for(var b:choices(c))if(id.equals(identity(b))){selected=b;break;}
            }
            for(var item:content.items())if(tree.all().contains(item)){
                int qty=Core.settings.getInt(pref+"qty-"+item.name,-1);
                if(qty>=0)cargo.put(item,qty);
                if(s.planet==Planets.serpulo)rates.put(item,Core.settings.getInt(pref+"rate-"+item.name,0));
            }
        }
        preset(false);
    }
    static Set<Schematic> choices(CoreBlock core){
        var choices=new LinkedHashSet<Schematic>();
        choices.addAll(schematics.getLoadouts(core).list());
        for(var b:schematics.all())if(b.hasCore()&&b.findCore()==core)choices.add(b);
        return choices;
    }
    private static String identity(Schematic b){
        return b.tiles.size==1?"":b.file==null?"default:"+b.name():"file:"+b.file.name();
    }
    static Sector sector(Rules r){
        if(r==null||r.sector!=null||r.planet!=Planets.serpulo&&r.planet!=Planets.erekir)return null;
        int id=r.tags.getInt(key+"id",-1);
        if(id<0||id>=r.planet.sectors.size)return null;
        var s=r.planet.sectors.get(id);
        return s.planet==Planets.erekir&&s.preset==null?null:s;
    }
    static ChallengePlan current(){
        var r=state.rules;var s=sector(r);if(s==null)return null;
        var p=new ChallengePlan(s,false);
        p.enabled.clear();
        for(var c:p.tree.all())if(known(r,c))p.enabled.add(c);
        return p;
    }
    static boolean known(Rules r,UnlockableContent c){return r.tags.get(key+"tech","").contains(","+c.name+",");}
    String title(){
        var p=sector.preset;
        return sector.planet.localizedName+" · "+(p!=null&&p.requireUnlock?p.localizedName+" ":"")+"#"+sector.id;
    }
    void preset(boolean all){
        enabled.clear();enabled.addAll(all?tree.all():tree.available());
        normalize();
    }
    static Schematic bare(CoreBlock core){
        return new Schematic(Seq.with(new Schematic.Stile(core,0,0,null,(byte)0)),new StringMap(),core.size,core.size);
    }
    CoreBlock core(){return blueprint==null?null:blueprint.findCore();}
    boolean allowed(Schematic b){
        if(b==null||b.tiles.count(t->t.block instanceof CoreBlock)!=1)return false;
        var core=b.findCore();int max=Math.min(15,core.size+2*maxLoadoutSchematicPad);
        if(b.width>max||b.height>max||b.width<1||b.height<1)return false;
        for(var t:b.tiles){
            if(!enabled.contains(t.block)||t.block.buildVisibility==BuildVisibility.sandboxOnly||
                t.config instanceof UnlockableContent c&&!enabled.contains(c))return false;
        }
        return true;
    }
    void select(Schematic b){
        if(!allowed(b))throw new IllegalArgumentException(Lang.t("蓝图不符合当前科技或尺寸限制","Schematic is locked or too large"));
        selected=b;preferred=b.findCore();blueprint=b;
        if(remember){
            Core.settings.put(pref+"core",preferred.name);
            Core.settings.put(pref+"schematic",identity(b));
        }
    }
    boolean valid(){return allowed(blueprint);}
    // Never overwrite a saved preference just because the current launch has less research.
    void normalize(){
        enabled.retainAll(tree.all());
        if(allowed(selected)){blueprint=selected;return;}
        CoreBlock best=null,highest=null;
        for(var c:enabled)if(c instanceof CoreBlock core){
            if(highest==null||core.itemCapacity>highest.itemCapacity)highest=core;
            if((preferred==null||core.itemCapacity<=preferred.itemCapacity)&&
                (best==null||core.itemCapacity>best.itemCapacity))best=core;
        }
        if(best==null)best=highest; // Manual selection can leave only a higher tier enabled.
        blueprint=best==null?null:bare(best);
    }
    private void presetCargo(boolean useHalf){
        cargo.clear();half=useHalf;
        if(remember){
            Core.settings.put(pref+"half",half);
            for(var item:content.items())if(tree.all().contains(item))Core.settings.remove(pref+"qty-"+item.name);
        }
    }
    void half(){presetCargo(true);}
    void empty(){presetCargo(false);}
    void set(Item i,int amount){
        if(!enabled.contains(i)||core()==null)return;
        int count=Math.max(0,Math.min(core().itemCapacity,amount));
        cargo.put(i,count);if(remember)Core.settings.put(pref+"qty-"+i.name,count);
    }
    int amount(Item i){
        if(!enabled.contains(i)||core()==null)return 0;
        int cap=core().itemCapacity;
        return Math.min(cap,cargo.getOrDefault(i,half&&i.buildable?cap/2:0));
    }
    void setRate(Item i,int value){
        if(sector.planet!=Planets.serpulo||!tree.all().contains(i))return;
        int count=Math.max(0,Math.min(ChallengeImports.maxRate,value));
        rates.put(i,count);if(remember)Core.settings.put(pref+"rate-"+i.name,count);
    }
    void clearRates(){for(var i:content.items())setRate(i,0);}
    int rate(Item i){return enabled.contains(i)?Math.max(0,Math.min(ChallengeImports.maxRate,rates.getOrDefault(i,0))):0;}
    void supply(mindustry.world.modules.ItemModule items){
        items.clear();for(var i:content.items())if(amount(i)>0)items.set(i,Math.min(amount(i),core().itemCapacity));
    }
    // Preserve native scenario restrictions separately, so reopening a technology can only undo our own bans.
    void apply(Rules r){
        if(r.sector!=null||r.planet!=sector.planet)throw new IllegalStateException(Lang.t("区块不匹配","Sector mismatch"));
        if(!r.tags.containsKey(key+"id")){
            StringJoiner nativeBans=new StringJoiner(",",",",",");
            for(var b:content.blocks())if(b.canBeBuilt()&&r.isBanned(b))nativeBans.add(b.name);
            for(var u:content.units())if(r.isBanned(u))nativeBans.add(u.name);
            r.tags.put(key+"native",nativeBans.toString());
            // Launch-only settings: later tech edits, including on 0.6.0 saves, leave the budget intact.
            if(sector.planet==Planets.serpulo)for(var item:content.items())if(rate(item)>0)
                r.tags.put(rateKey+"."+item.name,Integer.toString(rate(item)));
        }
        r.tags.put(key+"id",Integer.toString(sector.id));
        var names=new StringJoiner(",",",",",");
        for(var c:tree.all())if(enabled.contains(c))names.add(c.name);
        r.tags.put(key+"tech",names.toString());
        String nativeBans=r.tags.get(key+"native","");
        r.blockWhitelist=r.unitWhitelist=false;r.hideBannedBlocks=true;
        r.bannedBlocks.clear();r.bannedUnits.clear();
        for(var b:content.blocks())if(b.canBeBuilt()&&(!enabled.contains(b)||nativeBans.contains(","+b.name+",")))r.bannedBlocks.add(b);
        for(var u:content.units())if(!enabled.contains(u)||nativeBans.contains(","+u.name+","))r.bannedUnits.add(u);
        if(sector.planet==Planets.serpulo&&enabled.contains(Blocks.landingPad))r.revealedBlocks.add(Blocks.landingPad);
        else r.revealedBlocks.remove(Blocks.landingPad);
    }
}
