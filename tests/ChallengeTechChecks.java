package viola;

import arc.Core;
import arc.mock.*;
import mindustry.content.*;
import mindustry.core.*;
import mindustry.ctype.UnlockableContent;
import mindustry.type.*;
import java.util.Set;
import static mindustry.Vars.*;
import static mindustry.content.Blocks.*;
import static mindustry.content.Items.*;
import static mindustry.content.SectorPresets.*;
import static mindustry.content.UnitTypes.*;

public class ChallengeTechChecks {
    private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    private static void expect(Set<UnlockableContent> actual,boolean present,UnlockableContent... contents){
        for(var c:contents)check(actual.contains(c)==present,(present?"missing ":"unexpected ")+c);
    }
    private static ChallengeTech.Result at(SectorPreset preset){return ChallengeTech.analyze(preset.sector);}

    public static void run(){
        var start=at(groundZero);
        expect(start.available(),true,copper,alpha,coreShard);
        expect(start.available(),false,lead,mechanicalDrill,duo,coal,graphite,graphitePress,arc,silicon,laserDrill,thorium);
        check(start.optional().isEmpty(),"cannot leave ground zero first");
        expect(start.all(),true,Items.sand,coal,blastCompound,Liquids.cryofluid,reign,omura,gamma);
        expect(start.all(),false,beryllium,oxide,carbide,evoke,duct,Liquids.ozone,launchPad,coreBastion);
        expect(start.all(),true,coreShard,coreFoundation,coreNucleus,advancedLaunchPad,landingPad);
        for(var item:serpuloItems)expect(start.all(),true,item);
        var forest=at(frozenForest);
        expect(forest.available(),true,duo,lead,mechanicalDrill);
        expect(forest.available(),true,arc);
        expect(forest.available(),false,coal,graphite,graphitePress);
        expect(forest.available(),false,pneumaticDrill,siliconSmelter,titanium,thorium);
        var craters=at(crateredBattleground);
        expect(craters.available(),true,arc,coal,graphite,graphitePress);
        expect(craters.available(),true,kiln);
        expect(craters.available(),false,metaglass,silicon,coreFoundation);
        expect(craters.available(),false,hail,steamGenerator,plastanium,titanium,thorium);
        check(craters.optional().isEmpty(),"cannot launch to numbered sectors before silicon");
        expect(at(facility32m).available(),false,blastMixer,blastCompound,advancedLaunchPad);
        var fix=new MixerFix();fix.apply(true);
        try{
            var landing=at(facility32m);
            expect(landing.available(),true,blastMixer);
            expect(landing.available(),false,blastCompound,advancedLaunchPad);
            expect(landing.optional(),false,blastMixer);
        }finally{fix.apply(false);}
        expect(at(extractionOutpost).optional(),false,thorium,multiplicativeReconstructor);
        expect(at(mycelialBastion).optional(),false,phaseFabric,exponentialReconstructor);
        expect(at(nuclearComplex).optional(),false,plastanium,swarmer);
        var biomass=at(biomassFacility);
        expect(biomass.available(),false,cultivator,sporePod,additiveReconstructor);
        expect(biomass.optional(),true,navalFactory,titanium,thorium);
        expect(biomass.optional(),false,kiln,graphite,steamGenerator);
        var terminal=at(planetaryTerminal);
        expect(terminal.available(),true,omura,surgeAlloy,phaseFabric,tetrativeReconstructor);
        expect(terminal.available(),false,interplanetaryAccelerator);
        var numbered=ChallengeTech.analyze(Planets.serpulo.sectors.get(175));
        expect(numbered.available(),true,coreFoundation,interplanetaryAccelerator);
        expect(numbered.optional(),true,interplanetaryAccelerator);
        expect(numbered.optional(),false,coreFoundation);

        var first=at(onset);
        expect(first.available(),true,evoke,coreBastion);
        expect(first.available(),false,beryllium,graphite,silicon,duct,stell);
        expect(first.available(),false,impactDrill,tungsten,oxide,elude);
        expect(first.all(),true,Items.sand,graphite,tungsten,thorium,phaseFabric,Liquids.neoplasm,collaris);
        expect(first.all(),false,copper,lead,coal,plastanium,alpha,dagger,duo,Liquids.oil,coreShard,advancedLaunchPad,landingPad);
        expect(first.all(),true,coreBastion,coreCitadel,coreAcropolis,incite,emanate);
        for(var item:erekirItems)expect(first.all(),!item.hidden,item);
        try{
            ChallengeTech.analyze(Planets.erekir.sectors.find(s->s.preset==null));
            throw new AssertionError("accepted a numbered Erekir sector");
        }catch(IllegalArgumentException expected){}
        check(first.optional().isEmpty(),"cannot leave onset first");
        expect(at(aegis).available(),true,beryllium,graphite,silicon,duct,stell);
        expect(at(aegis).available(),true,impactDrill);
        expect(at(aegis).available(),false,tungsten);
        expect(at(atlas).available(),true,tungsten,impactDrill);
        expect(at(atlas).available(),true,tankRefabricator,electrolyzer);
        expect(at(atlas).available(),false,Liquids.ozone,Liquids.hydrogen);
        var swamp=at(marsh);
        expect(swamp.available(),true,Liquids.slag,Liquids.arkycite);
        expect(swamp.optional(),true,constructor);
        expect(swamp.available(),false,oxide,surgeAlloy,carbide,thorium);
        expect(at(stronghold).available(),true,oxide,Liquids.nitrogen,surgeAlloy);
        expect(at(stronghold).available(),false,thorium);
        expect(at(karst).available(),true,conquer,collaris,disrupt);
        expect(at(karst).available(),false,malign,basicAssemblerModule);
        expect(at(origin).available(),true,malign,basicAssemblerModule,neoplasiaReactor,collaris,Liquids.neoplasm);
        for(var planet:new Planet[]{Planets.serpulo,Planets.erekir}){
            int total=0;
            for(var s:planet.sectors){
                if(planet==Planets.erekir && s.preset==null)continue;
                var result=ChallengeTech.analyze(s);
                total++;
                planet.techTree.each(n->{for(var goal:n.objectives)if(goal instanceof mindustry.game.Objectives.OnSector on&&on.preset.sector==s){
                    expect(result.available(),true,n.content);expect(result.optional(),false,n.content);
                }});
                check(result.all().containsAll(result.available())&&result.available().containsAll(result.optional()),"subset "+s.id);
                if(s.preset==null || !s.preset.requireUnlock){
                    expect(result.available(),true,coreFoundation,interplanetaryAccelerator);
                    expect(result.optional(),false,coreFoundation);
                }else for(var o:s.preset.techNode.objectives)if(o instanceof mindustry.game.Objectives.Research r){
                    check(result.available().contains(r.content),s.preset+" lacks prerequisite "+r.content);
                    check(!result.optional().contains(r.content),s.preset+" marked prerequisite optional: "+r.content);
                }
            }
            System.out.println(planet+": "+total+" campaign sectors checked");
        }
    }

    public static void main(String[] args){
        headless=true;Core.app=new MockApplication();Core.settings=new MockSettings();
        Core.files=new MockFiles();Core.graphics=new MockGraphics();tree=new FileTree();
        customMapDirectory=Core.files.classpath("maps");mapPreviewDirectory=customMapDirectory;
        mods=new mindustry.mod.Mods();maps=new mindustry.maps.Maps();
        Core.assets=new arc.assets.AssetManager(Core.files::internal,false);
        mindustry.gen.Groups.init();content=new ContentLoader();state=new GameState();world=new World();
        mindustry.graphics.CacheLayer.init();content.createBaseContent();content.init();
        run();
        // The standalone fixture owns these statics. Remove even mock campaign state and repeat.
        var before=at(biomassFacility);
        Core.settings=null;state=null;
        for(var s:Planets.serpulo.sectors)s.info=null;
        check(before.equals(at(biomassFacility)),"needs profile or campaign state");
        System.out.println("ChallengeTechChecks passed");
    }
}
