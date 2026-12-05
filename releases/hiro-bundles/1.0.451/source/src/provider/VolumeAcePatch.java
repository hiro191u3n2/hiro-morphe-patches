package app.hiro.volumeace.patches;

import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import kotlin.Unit;
import org.w3c.dom.Element;

public final class VolumeAcePatch {
    public static final String NAME="縦型アンバーウィジェットと省電力リアルタイム更新";
    private static final String BASE="Lit/braincrash/volumeace/", MON="Lapp/hiro/volumeace/VolumeMonitor;", AMBER="Lapp/hiro/volumeace/AmberWidget;";
    private static final String LOCK_WRITES="Lapp/hiro/volumeace/LockWrites;", AUDIO="Landroid/media/AudioManager;";
    private static final String ACTIVITY="Landroid/app/Activity;";
    private static final String RECOVERY="Lapp/hiro/volumeace/WidgetRecovery;";
    private static final String H="Landroid/os/Handler;", R="Ljava/lang/Runnable;", CTX="Landroid/content/Context;", I="Landroid/content/Intent;", S="Landroid/app/Service;";
    private static ResourcePatch resources() {
        return PatchKt.resourcePatch(null,null,true,b->{b.execute(ctx->{
            try (var manifest=ctx.document("AndroidManifest.xml");
                 var prefs=ctx.document("res/xml/preferences.xml");
                 var z=new ZipInputStream(VolumeAcePatch.class.getResourceAsStream("/extensions/volume_ace_res.zip"))) {
                String ns="http://schemas.android.com/apk/res/android";
                // Without a declared XML default the framework leaves this key absent until a user toggles it.
                int matches=0;
                var choices=prefs.getElementsByTagName("CheckBoxPreference");
                for(int i=0;i<choices.getLength();i++) {
                    Element choice=(Element)choices.item(i);
                    if ("keep_widget_updated".equals(choice.getAttributeNS(ns,"key"))) {
                        choice.removeAttributeNS(ns,"defaultValue");
                        matches++;
                    }
                }
                if(matches!=1) throw new IllegalStateException("Widget update preference changed");
                Element app=(Element)manifest.getElementsByTagName("application").item(0);
                Element receiver=manifest.createElement("receiver");
                receiver.setAttributeNS(ns,"android:name","app.hiro.volumeace.AmberWidget");
                receiver.setAttributeNS(ns,"android:label","@string/hiro_va_title");
                receiver.setAttributeNS(ns,"android:exported","false");
                Element filter=manifest.createElement("intent-filter"), action=manifest.createElement("action");
                action.setAttributeNS(ns,"android:name","android.appwidget.action.APPWIDGET_UPDATE");
                filter.appendChild(action);receiver.appendChild(filter);
                Element meta=manifest.createElement("meta-data");
                meta.setAttributeNS(ns,"android:name","android.appwidget.provider");
                meta.setAttributeNS(ns,"android:resource","@xml/hiro_va_widget");
                receiver.appendChild(meta);app.appendChild(receiver);
                for (ZipEntry e;(e=z.getNextEntry())!=null;) {
                    if (!e.getName().matches("res/[a-z0-9-]+/hiro_va_[a-z0-9_]+\\.(xml|png)|res/values(-ja)?/hiro_va\\.xml")) throw new IOException(e.getName());
                    if (e.getName().startsWith("res/values")) {
                        String path=e.getName().replace("hiro_va.xml","strings.xml");
                        ByteArrayOutputStream buf=new ByteArrayOutputStream();
                        byte[] chunk=new byte[1024];int count;
                        while((count=z.read(chunk))!=-1)buf.write(chunk,0,count);
                        try(var values=ctx.document(path);var incoming=ctx.document(new ByteArrayInputStream(buf.toByteArray()))) {
                            var strings=incoming.getElementsByTagName("string");
                            for(int j=0;j<strings.getLength();j++)values.getDocumentElement().appendChild(values.importNode(strings.item(j),true));
                        }
                        continue;
                    }
                    File f=ctx.get(e.getName(),true);
                    f.getParentFile().mkdirs();
                    byte[] buf=new byte[4096];int n;
                    try(FileOutputStream out=new FileOutputStream(f)){while((n=z.read(buf))!=-1)out.write(buf,0,n);}
                }
            } catch(IOException ex){throw new IllegalStateException(ex);}
            return Unit.INSTANCE;
        });return Unit.INSTANCE;});
    }
    public static final BytecodePatch PATCH=PatchKt.bytecodePatch(NAME,
        "小さいサイズでも6種類の音量を枠なしで表示。変化した行だけを更新し、タップで6本のスライダーを開きます。音量操作の後は約2.5秒、安定時は約15秒で確認。消灯中・ロック画面では表示監視を休止します。",true,b->{
        b.compatibleWith(new Compatibility("it.braincrash.volumeace","Volume Ace",null,ApkFileType.APKS,"#FFB629",null,List.of(new AppTarget("3.8.4",Collections.emptyMap(),false,null,null)),FormFactor.MOBILE));
        b.dependsOn(resources());
        b.extendWith(()->VolumeAcePatch.class.getResourceAsStream("/extensions/volume_ace.mpe"));
        b.execute(ctx->{
            // Match only reads of the display preference. Audio lock and notification preferences remain stock.
            for(String[] pair:new String[][]{{"LockServicePro","f"},{"LockServicePro","onStartCommand"},
                {"VolumeAce","onStop"},{"Preferences","c"},{"Preferences","onCreate"},
                {"MyReceiver","onReceive"},{"ReceiverOnUpgrade","onReceive"}}) {
                var code=body(ctx,pair[0],pair[1]);
                int read=unique(code,"keep_widget_updated")+1;
                if(!ref(code,read).equals("Landroid/content/SharedPreferences;->getBoolean(Ljava/lang/String;Z)Z"))
                    throw new IllegalStateException("Widget preference read changed in "+pair[0]);
                int context=code.getRegisterCount()-1;
                if(pair[1].equals("onStartCommand")) context=code.getRegisterCount()-4;
                if(pair[1].equals("onCreate") || pair[1].equals("onReceive")) context=code.getRegisterCount()-2;
                code.replaceInstruction(read,call(MON,"displayRequested",List.of(CTX),"Z",context));
            }
            for(String widget:new String[]{"bWidget","mWidget","sWidget"}) {
                var receive=body(ctx,widget,"onReceive");
                int context=receive.getRegisterCount()-2;
                receive.addInstruction(0,call(RECOVERY,"stockWidgetEvent",List.of(CTX,I),I,context,context+1));
                receive.addInstruction(1,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,context+1));
            }
            for(String receiver:new String[]{"MyReceiver","ReceiverOnUpgrade"}) {
                var code=body(ctx,receiver,"onReceive");
                int index=unique(code,BASE+"LockServicePro;")+2;
                if(!ref(code,index).equals("Landroidx/core/content/a;->h("+CTX+I+")V"))
                    throw new IllegalStateException("Foreground service start changed in "+receiver);
                forward(code,index,RECOVERY,"startFromSystem");
            }
            for(String[] pair:new String[][]{{"VolumeAce","onStop"},{"Preferences","c"},{"Preferences","onSharedPreferenceChanged"}}) {
                var code=body(ctx,pair[0],pair[1]);
                int index=unique(code,"Landroidx/core/content/a;->h("+CTX+I+")V");
                if(unique(code,BASE+"LockServicePro;")>=index)throw new IllegalStateException("Unexpected service target in "+pair[0]);
                forward(code,index,RECOVERY,"startFromApp");
            }

            var sliderStop=body(ctx,"VolumeAce","onStop");
            int wrongSuper=unique(sliderStop,"Landroidx/fragment/app/d;->onPause()V");
            var originalSuper=(FiveRegisterInstruction)sliderStop.getInstructions().get(wrongSuper);
            if(originalSuper.getOpcode()!=Opcode.INVOKE_SUPER) throw new IllegalStateException("Slider stop lifecycle changed");
            sliderStop.replaceInstruction(wrongSuper,new BuilderInstruction35c(Opcode.INVOKE_SUPER,1,originalSuper.getRegisterC(),0,0,0,0,
                    new ImmutableMethodReference("Landroidx/fragment/app/d;","onStop",List.of(),"V")));

            for(String type:new String[]{"VolumeAce","MainKnobActivity"}) {
                var resume=body(ctx,type,"onResume");
                if(resume.getInstructions().get(0).getOpcode()!=Opcode.INVOKE_SUPER)
                    throw new IllegalStateException("Activity lifecycle changed in "+type);
                resume.addInstruction(1,call(RECOVERY,"editorOpened",List.of(ACTIVITY),"V",resume.getRegisterCount()-1));
                var stop=body(ctx,type,"onStop");
                stop.addInstruction(0,call(RECOVERY,"editorClosed",List.of(ACTIVITY),"V",stop.getRegisterCount()-1));
            }
            var changedPreference=body(ctx,"Preferences","onSharedPreferenceChanged");
            int keyRegister=changedPreference.getRegisterCount()-1;
            changedPreference.addInstruction(0,call(RECOVERY,"optionChanged",List.of(CTX,"Ljava/lang/String;"),
                    "Ljava/lang/String;",keyRegister-2,keyRegister));
            changedPreference.addInstruction(1,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,keyRegister));
            var prefScreen=body(ctx,"Preferences","onCreate");
            int inflate=unique(prefScreen,"Landroid/preference/PreferenceActivity;->addPreferencesFromResource(I)V");
            prefScreen.addInstruction(inflate+1,call(RECOVERY,"showAutomaticPreference",
                    List.of("Landroid/preference/PreferenceActivity;"),"V",prefScreen.getRegisterCount()-2));
            var start=body(ctx,"LockServicePro","onStartCommand");
            skipUnusedLockSnapshot(start);
            int index=unique(start,H+"->post("+R+")Z");
            var orig=(FiveRegisterInstruction)start.getInstructions().get(index);
            start.replaceInstruction(index,call(MON,"start",List.of(H,R,S),"Z",orig.getRegisterC(),orig.getRegisterD(),start.getRegisterCount()-4));
            var destroy=body(ctx,"LockServicePro","onDestroy");
            destroy.addInstruction(0,call(MON,"stop",List.of(S),"V",destroy.getRegisterCount()-1));
            for(String[] accessor:new String[][]{{"b","ringLock"},{"c","visible"},{"d","mediaLock"}}) {
                var code=body(ctx,"LockServicePro",accessor[0]);
                int last=code.getInstructions().size()-1;
                var ret=code.getInstructions().get(last);
                if(ret.getOpcode()!=Opcode.RETURN) throw new IllegalStateException("Unexpected stock service flag "+accessor[0]);
                int reg=((OneRegisterInstruction)ret).getRegisterA();
                code.addInstruction(last,call(MON,accessor[1],List.of("Z"),"Z",reg));
                code.addInstruction(last+1,new BuilderInstruction11x(Opcode.MOVE_RESULT,reg));
            }
            var run=body(ctx,"LockServicePro$a","run");
            patchLockWrites(ctx,run);
            int pause=unique(run,BASE+"LockServicePro;->q:Z");
            var flag=run.getInstructions().get(pause);
            if(flag.getOpcode()!=Opcode.SGET_BOOLEAN)throw new IllegalStateException("Unexpected editor flag");
            int pauseRegister=((OneRegisterInstruction)flag).getRegisterA();
            run.addInstruction(pause+1,call(RECOVERY,"pauseLocks",List.of("Z"),"Z",pauseRegister));
            run.addInstruction(pause+2,new BuilderInstruction11x(Opcode.MOVE_RESULT,pauseRegister));
            int timer=unique(run,H+"->postDelayed("+R+"J)Z");
            var delay=(FiveRegisterInstruction)run.getInstructions().get(timer);
            run.replaceInstruction(timer,call(MON,"next",List.of(H,R,"J"),"Z",delay.getRegisterC(),delay.getRegisterD(),delay.getRegisterE(),delay.getRegisterF()));
            int changed=0;
            for (int i=0;i<run.getInstructions().size();i++) if(ref(run,i).equals(CTX+"->sendBroadcast("+I+")V")) {
                forward(run,i,MON,"deliver");changed++;
            }
            if(changed!=3)throw new IllegalStateException("Unexpected widget broadcast count "+changed);
            for(String[] pair:new String[][]{{"MainKnobActivity","onStop"},{"MyReceiver","onReceive"},{"Preferences","c"},{"ProfileActivity","onStop"},{"ProfileSet","onCreate"},{"TimedActivity","onStop"},{"bWidgetConfig","c"},{"f","H"},{"KnobActivity$a","a"},{"VolumeAce","onStop"}}) {
                var code=body(ctx,pair[0],pair[1]);
                for(String cls:pair[0].equals("bWidgetConfig")?new String[]{"bWidget"}:new String[]{"bWidget","mWidget","sWidget"}) {
                    int target=unique(code,BASE+cls+";"),send=target+1;
                    while(send<code.getInstructions().size() && send<=target+10 && !ref(code,send).equals(CTX+"->sendBroadcast("+I+")V"))send++;
                    if(send>target+10 || send>=code.getInstructions().size())throw new IllegalStateException("Broadcast changed: "+pair[0]);
                    forward(code,send,AMBER,cls.equals("bWidget")?"forward":"sendIfPlaced");
                }
            }
            var launch=body(ctx,"VolumeAce","onCreate");
            int key=unique(launch,"layoutView");
            int read=key+2;
            if(!ref(launch,read).equals("Landroid/content/SharedPreferences;->getInt(Ljava/lang/String;I)I")
                || launch.getInstructions().get(read+1).getOpcode()!=Opcode.MOVE_RESULT
                || launch.getInstructions().get(0).getOpcode()!=Opcode.MOVE_OBJECT_FROM16)
                throw new IllegalStateException("Slider launch routing changed");
            var self=(TwoRegisterInstruction)launch.getInstructions().get(0);
            if(self.getRegisterB()!=launch.getRegisterCount()-2)throw new IllegalStateException("Unexpected activity register");
            int result=((OneRegisterInstruction)launch.getInstructions().get(read+1)).getRegisterA();
            launch.addInstruction(read+2,call(AMBER,"layoutForLaunch",List.of("Landroid/app/Activity;","I"),"I",self.getRegisterA(),result));
            launch.addInstruction(read+3,new BuilderInstruction11x(Opcode.MOVE_RESULT,result));
            return Unit.INSTANCE;
        });return Unit.INSTANCE;
    });
    private static void patchLockWrites(BytecodePatchContext ctx, MutableMethodImplementation run) {
        // The quick editor and profile code both commit explicit user changes to the stock lock targets.
        var stock=ctx.mutableClassDefBy(BASE+"LockServicePro;");
        for(String name:List.of("r","s","t")) {
            boolean found=false;
            for(var f:stock.getStaticFields()) if(f.getName().equals(name) && f.getType().equals("I")
                    && (f.getAccessFlags()&1)!=0) found=true;
            if(!found)throw new IllegalStateException("Missing stock lock target "+name);
        }
        String write=AUDIO+"->setStreamVolume(III)V";
        var knob=body(ctx,"KnobActivity$a","a");
        replaceVolumeWrite(knob,unique(knob,write),"setFromKnob");
        int count=0;
        for(int i=0;i<run.getInstructions().size();i++) if(ref(run,i).equals(write)) {
            replaceVolumeWrite(run,i,"restoreStream"); count++;
        }
        if(count!=2) throw new IllegalStateException("Expected ring and media restore calls");
        // Stock reuses a UI helper here. A scheduled restore must not open a warning activity.
        int make=unique(run,"Ld0/m;");
        int init=unique(run,"Ld0/m;-><init>("+CTX+"I"+AUDIO+")V");
        var ctor=(FiveRegisterInstruction)run.getInstructions().get(init);
        var alloc=run.getInstructions().get(make);
        if(make>=init || alloc.getOpcode()!=Opcode.NEW_INSTANCE || ctor.getOpcode()!=Opcode.INVOKE_DIRECT
                || ((OneRegisterInstruction)alloc).getRegisterA()!=ctor.getRegisterC())
            throw new IllegalStateException("Ringer restore call changed");
        run.replaceInstruction(make,new BuilderInstruction10x(Opcode.NOP));
        run.replaceInstruction(init,call(LOCK_WRITES,"restoreRingerMode",List.of(CTX,"I",AUDIO),"V",ctor.getRegisterD(),ctor.getRegisterE(),ctor.getRegisterF()));
    }
    private static void replaceVolumeWrite(MutableMethodImplementation code,int index,String replacement) {
        var write=(FiveRegisterInstruction)code.getInstructions().get(index);
        if(write.getOpcode()!=Opcode.INVOKE_VIRTUAL || write.getRegisterCount()!=4)
            throw new IllegalStateException("Volume API call changed");
        code.replaceInstruction(index,call(LOCK_WRITES,replacement,List.of(AUDIO,"I","I","I"),"V",
                write.getRegisterC(),write.getRegisterD(),write.getRegisterE(),write.getRegisterF()));
    }
    /** Only the native lock runnable consumes the baseline captured in onStartCommand. */
    private static void skipUnusedLockSnapshot(MutableMethodImplementation start) {
        String owner=BASE+"LockServicePro;";
        int ring=unique(start,owner+"->l:Z");
        int media=unique(start,owner+"->m:Z");
        int display=unique(start,owner+"->n:Z");
        int begin=display+1;
        int resume=unique(start,owner+"->f:"+H);
        int volumeReads=0;
        for (int i=begin;i<resume;i++) {
            if (ref(start,i).equals("Landroid/media/AudioManager;->getStreamVolume(I)I")) volumeReads++;
        }
        var code=start.getInstructions();
        if (start.getRegisterCount()!=5 || code.get(ring).getOpcode()!=Opcode.IPUT_BOOLEAN
                || code.get(media).getOpcode()!=Opcode.IPUT_BOOLEAN || code.get(display).getOpcode()!=Opcode.IPUT_BOOLEAN
                || !ref(start,begin).equals(owner+"->o:Landroid/media/AudioManager;")
                || !ref(start,resume-1).equals(owner+"->t:I") || volumeReads!=6)
            throw new IllegalStateException("Unexpected original lock baseline");
        var ringWrite=(BuilderInstruction22c)code.get(ring);
        var mediaWrite=(BuilderInstruction22c)code.get(media);
        int scratch=mediaWrite.getRegisterA(), service=mediaWrite.getRegisterB();
        int sticky=((OneRegisterInstruction)code.get(code.size()-1)).getRegisterA();
        if (scratch==sticky || service==sticky || service!=1 || code.get(code.size()-1).getOpcode()!=Opcode.RETURN)
            throw new IllegalStateException("Unexpected sticky service result");
        var capture=start.newLabelForIndex(begin);
        var monitor=start.newLabelForIndex(resume);
        start.addInstruction(begin++,new BuilderInstruction22c(Opcode.IGET_BOOLEAN,scratch,service,ringWrite.getReference()));
        start.addInstruction(begin++,new BuilderInstruction21t(Opcode.IF_NEZ,scratch,capture));
        start.addInstruction(begin++,new BuilderInstruction22c(Opcode.IGET_BOOLEAN,scratch,service,mediaWrite.getReference()));
        // The original capture also loads literal 1 (STREAM_SYSTEM) into the sticky return register.
        start.addInstruction(begin++,new BuilderInstruction11n(Opcode.CONST_4,sticky,1));
        start.addInstruction(begin,new BuilderInstruction21t(Opcode.IF_EQZ,scratch,monitor));
    }
    private static void forward(MutableMethodImplementation code,int i,String owner,String name){
        var ins=(FiveRegisterInstruction)code.getInstructions().get(i);
        code.replaceInstruction(i,call(owner,name,List.of(CTX,I),"V",ins.getRegisterC(),ins.getRegisterD()));
    }
    private static MutableMethodImplementation body(BytecodePatchContext c,String type,String name) {
        MutableMethodImplementation one=null;
        for(var m:c.mutableClassDefBy(BASE+type+";").getMethods()) if(m.getName().equals(name)){
            if(one!=null)throw new IllegalStateException("Ambiguous "+name);
            one=((MutableMethod)m).getImplementation();
        }
        if(one==null)throw new IllegalStateException("Missing "+type+"."+name);return one;
    }
    private static String ref(MutableMethodImplementation m,int i) {
        var ins=m.getInstructions().get(i);
        return ins instanceof ReferenceInstruction?((ReferenceInstruction)ins).getReference().toString():"";
    }
    private static int unique(MutableMethodImplementation m,String ref) {
        int pos=-1;
        for(int i=0;i<m.getInstructions().size();i++)if(ref(m,i).equals(ref)){
            if(pos>=0)throw new IllegalStateException("Ambiguous "+ref);pos=i;
        }
        if(pos<0)throw new IllegalStateException("Missing "+ref);return pos;
    }
    private static BuilderInstruction35c call(String type,String name,List<String> args,String ret,int... words) {
        int[] regs=Arrays.copyOf(words,5);
        for(int r:regs)if(r<0||r>15)throw new IllegalStateException("Unsupported register "+r);
        return new BuilderInstruction35c(Opcode.INVOKE_STATIC,words.length,regs[0],regs[1],regs[2],regs[3],regs[4],new ImmutableMethodReference(type,name,args,ret));
    }
}
