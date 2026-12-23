package viola;

import arc.Core;
import arc.Events;
import arc.graphics.Pixmap;
import arc.graphics.PixmapIO;
import arc.graphics.g2d.Draw;
import arc.input.KeyBind;
import arc.input.KeyCode;
import arc.util.Log;
import arc.util.OS;
import arc.util.ScreenUtils;
import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.*;
import mindustry.Vars;
import mindustry.game.EventType.Trigger;
import mindustry.input.Binding;

/** Windows window-frame screenshot. No AWT dependency (the bundled runtime omits java.desktop). */
final class Capture {
    private static final String option="va-capture", backup="va-capture-original-key";
    static final Path directory=Path.of("D:\\Pictures\\Screenshots\\mindustry");
    private static final DateTimeFormatter stamp=DateTimeFormatter.ofPattern("uuuu-MM-dd_HH-mm-ss-SSS",Locale.ROOT);
    private final ExecutorService writer=Executors.newSingleThreadExecutor(r->{
        Thread t=new Thread(r,"Viola screenshot");t.setDaemon(true);return t;
    });
    private KeyBind capture;
    private KeyCode lastKey;
    private boolean on, pending;
    private volatile boolean busy;

    void setup(){
        if(capture!=null||Vars.headless||!OS.isWindows)return;
        capture=KeyBind.add(option,KeyCode.f12,"viola");
        Events.run(Trigger.uiDrawEnd,this::finishFrame);
        enabled(Core.settings.getBool(option,true));
    }

    void enabled(boolean value){
        if(capture==null)return;
        on=value;
        if(!on)pending=false;
        reconcile();
    }

    // Only take ownership of conflicts with the native screenshot, not unrelated actions.
    // Persist the displaced key *before* saving the unset value. A manual rebind wins.
    private void reconcile(){
        KeyBind nativeShot=Binding.screenshot;
        boolean active=on&&!capture.isUnset()&&capture.value.key!=null;
        String saved=Core.settings.getString(backup,"");
        if(!saved.isEmpty()){
            if(!nativeShot.isUnset())Core.settings.remove(backup);
            else if(!on){
                try{
                    nativeShot.value=new KeyBind.Axis(KeyCode.valueOf(saved));
                    nativeShot.save();
                }catch(IllegalArgumentException e){nativeShot.resetToDefault();}
                Core.settings.remove(backup);
            }
        }
        if(on&&!nativeShot.isUnset()&&(nativeShot.value.key==KeyCode.f12||active&&nativeShot.value.key==capture.value.key)){
            Core.settings.put(backup,nativeShot.value.key.name());
            nativeShot.unset();nativeShot.save();
        }
        lastKey=capture.value.key;
    }

    void update(){
        if(capture==null)return;
        boolean configured=Core.settings.getBool(option,true);
        if(configured!=on)enabled(configured);
        if(!on)return;
        if(lastKey!=capture.value.key||(!capture.isUnset()&&Binding.screenshot.value.key==capture.value.key)){
            reconcile();return; // Do not capture the keystroke that just assigned a new binding.
        }
        if(capture.isUnset()||lastKey==null||!Core.input.keyTap(capture))return;
        if(Vars.ui!=null&&Vars.ui.controls!=null&&Vars.ui.controls.isShown())return;
        if(Core.scene!=null&&Core.scene.hasField()&&lastKey!=KeyCode.f12)return;
        for(KeyBind other:KeyBind.all){
            if(other!=capture&&(other.value.key==lastKey||other.value.min==lastKey||other.value.max==lastKey)){
                tell(Lang.t("截图键与 ","Screenshot key conflicts with ")+other.name+Lang.t(" 冲突，请在控制设置中改绑",". Rebind it in Controls."));return;
            }
        }
        if(busy){tell(Brief.text(Lang.t("截图处理中","Saving screenshot…"),Lang.t("上一张截图正在处理，请稍后重试","Still saving the last screenshot. Try again shortly.")));return;}
        pending=true;
    }

    private void finishFrame(){
        if(!pending)return;
        pending=false;
        int w=Core.graphics.getBackBufferWidth(),h=Core.graphics.getBackBufferHeight();
        if(w<=0||h<=0){tell(Lang.t("截图失败：窗口尺寸无效","Screenshot failed: invalid window size."));return;}
        try{
            Draw.flush();
            Pixmap image=ScreenUtils.getFrameBufferPixmap(0,0,w,h,true);
            busy=true;
            try{writer.execute(()->save(image));}
            catch(RuntimeException e){image.dispose();busy=false;throw e;}
        }catch(RuntimeException|OutOfMemoryError e){Log.err(e);tell(Lang.t("截图失败：读取窗口画面出错","Screenshot failed: could not capture the window."));}
    }

    private void save(Pixmap image){
        try{
            Path file;
            try{
                Files.createDirectories(directory);
                // The screen is opaque even when framebuffer alpha contains blend masks.
                for(int i=3;i<image.pixels.limit();i+=4)image.pixels.put(i,(byte)255);
                byte[] bytes=PixmapIO.writePngBytes(image);
                String name="Mindustry_"+stamp.format(LocalDateTime.now());
                for(int i=0;;i++){
                    file=directory.resolve(name+(i==0?"":"_"+i)+".png");
                    try{Files.write(file,bytes,StandardOpenOption.CREATE_NEW);break;}
                    catch(FileAlreadyExistsException ignored){}
                }
            }finally{image.dispose();}
            try{copy(file);tell(Lang.t("截图已保存并复制","Screenshot saved and copied"),Lang.t("截图已保存并复制到剪贴板：","Screenshot saved and copied to clipboard: ")+file);}
            catch(Exception e){
                if(e instanceof InterruptedException)Thread.currentThread().interrupt();
                Log.err(e);tell(Lang.t("截图已保存，复制到剪贴板失败：","Screenshot saved, but clipboard copy failed: ")+file);
            }
        }catch(Exception|OutOfMemoryError e){Log.err(e);tell(Lang.t("截图保存失败，请检查目录、权限和磁盘空间：","Could not save screenshot. Check path, permissions and free space: ")+directory);}
        finally{busy=false;}
    }

    // Fixed command, no path interpolation. STA clipboard persistence survives process exit.
    private static final String command="""
        $ErrorActionPreference='Stop'
        Add-Type -AssemblyName System.Drawing,System.Windows.Forms
        $image=[System.Drawing.Bitmap]::new($env:VIOLA_SCREENSHOT)
        try {
            $data=[System.Windows.Forms.DataObject]::new()
            $data.SetImage($image)
            [System.Windows.Forms.Clipboard]::SetDataObject($data,$true,10,100)
        } finally { $image.Dispose() }
        """;

    private static void copy(Path file)throws IOException,InterruptedException{
        Path exe=Path.of(System.getenv("SystemRoot"),"System32","WindowsPowerShell","v1.0","powershell.exe");
        if(!exe.isAbsolute()||!Files.isRegularFile(exe))throw new IOException("Windows PowerShell missing");
        ProcessBuilder pb=new ProcessBuilder(exe.toString(),"-NoLogo","-NoProfile","-NonInteractive","-STA","-Command",command);
        pb.environment().put("VIOLA_SCREENSHOT",file.toString());
        Process process=pb.redirectInput(ProcessBuilder.Redirect.INHERIT).redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try{
            if(!process.waitFor(12,TimeUnit.SECONDS))throw new IOException("Clipboard operation timed out");
            if(process.exitValue()!=0)throw new IOException("Clipboard operation failed: "+process.exitValue());
        }finally{if(process.isAlive())process.destroyForcibly();}
    }

    private static void tell(String text){tell(text,text);}
    private static void tell(String shortText,String fullText){
        Core.app.post(()->{if(Vars.ui!=null)Vars.ui.showInfoFade(Brief.text(shortText,fullText),3f);});
    }
}
