package viola;

import arc.Core;
import arc.math.Mathf;
import arc.scene.ui.Slider;
import mindustry.ui.dialogs.SettingsMenuDialog.SettingsTable;

/** One pair of limits for all projected fields, independent of static area opacity. */
final class PreviewPulse {
    static final String min="va-pulse-low",max="va-pulse-high";
    static void defaults(){Core.settings.put(min,36);Core.settings.put(max,80);}
    private static int low(){return Mathf.clamp(Core.settings.getInt(min,36),0,100);}
    private static int high(){return Mathf.clamp(Core.settings.getInt(max,80),low(),100);}
    static float alpha(long millis){
        int a=low(),b=high();
        return (a+(b-a)*(.5f-.5f*(float)Math.cos((millis%1800)*Math.PI/900)))/100f;
    }
    static void add(SettingsTable table){
        table.pref(new SettingsTable.Setting("va-pulse"){
            @Override public void add(SettingsTable t){
                t.table(row->{
                    var lo=new Slider(0,100,1,false);var hi=new Slider(0,100,1,false);
                    lo.setValue(low(),false);hi.setValue(high(),false);
                    lo.changed(()->{
                        if(lo.getValue()>hi.getValue())hi.setValue(lo.getValue(),false);
                        save(lo,hi);
                    });
                    hi.changed(()->{
                        if(hi.getValue()<lo.getValue())lo.setValue(hi.getValue(),false);
                        save(lo,hi);
                    });
                    row.add(title).left().colspan(2).growX();
                    row.label(()->(int)lo.getValue()+"% – "+(int)hi.getValue()+"%").right().row();
                    row.add(lo).growX();row.add("–").padLeft(10).padRight(10);row.add(hi).growX();
                }).growX().pad(6).row();
            }
            private void save(Slider lo,Slider hi){
                Core.settings.put(min,(int)lo.getValue());Core.settings.put(max,(int)hi.getValue());
            }
        });
    }
}
