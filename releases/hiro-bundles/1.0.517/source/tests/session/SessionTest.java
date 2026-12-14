package app.hiro.mxplay;

import android.os.*;
import android.view.*;
import com.mxtech.media.FFPlayer;
import com.mxtech.videoplayer.ActivityScreen;
import java.lang.reflect.*;

/** The parent code is compiled unmodified. Reflection enters the opt-in path without a dialog. */
public final class SessionTest {
    private static int checks;
    private static final Looper main=Looper.getMainLooper();
    private static void check(boolean value, String reason) {
        if(!value)throw new AssertionError(reason);
        checks++;
    }
    private static Object field(Object obj,String name) throws Exception {
        Field f=(obj==null?Quality.class:obj.getClass()).getDeclaredField(name);
        f.setAccessible(true);
        return f.get(obj);
    }
    private static final class Case {
        final ActivityScreen screen=new ActivityScreen();
        final FFPlayer f=new FFPlayer();
        final SurfaceHolder holder=screen.W0;
        final Surface original=holder.getSurface();
        final Display display=screen.U0.getDisplay();
        SurfaceControl child;
        QualityGl gl;
        Looper worker;
        Surface output;
        int initialResets;
        Case() throws Exception {
            check(field(null,"live")==null && main.waiting()==0,"clean main queue");
            screen.i0.U.e=f;
            f.l0(holder,display,32);
            check(f.connected==original && main.waiting()==0,"stock direct binding");
        }
        void start() throws Exception {
            Class<?> type=Class.forName("app.hiro.mxplay.Quality$Session");
            Constructor<?> ctor=type.getDeclaredConstructor(ActivityScreen.class, FFPlayer.class,
                    android.net.Uri.class, QualityMeta.class);
            ctor.setAccessible(true);
            Object session=ctor.newInstance(screen,f,f.N,new QualityMeta());
            Method begin=type.getDeclaredMethod("begin");begin.setAccessible(true);begin.invoke(session);
            gl=(QualityGl)field(session,"gl");
            worker=((Handler)field(session,"worker")).getLooper();
            child=(SurfaceControl)field(session,"child");
            output=(Surface)field(session,"output");
            check(!child.visible && child.parent==screen.U0.parent && child.width==2560 && child.height==1440,"hidden owned output");
            check(f.connected==original && main.waiting()==1,"original remains active during preparation");
        }
        void attach() throws Exception {
            start();
            worker.drain();
            check(!child.visible && f.connected==original,"GL open does not rebind");
            main.drain();
            check(f.connected==gl.input && !child.visible && f.p==holder,"input bound but child hidden");
            check(Quality.select(f,original)==original,"substitution restricted to deliberate bind");
            check(main.waiting()==1,"first frame watchdog");
        }
        void show() throws Exception {
            attach();
            gl.first.run(); main.drain();
            check(child.visible && child.shows==1 && gl.output.hints==1,"show exactly once after swap");
            check(Math.abs(gl.output.fps-30)<0.001,"hint mirrors fps");
        }
        void disposed(int restores) throws Exception {
            main.drain();worker.drain();main.drain();
            check(field(null,"live")==null && main.waiting()==0 && worker.waiting()==0,"no retained callbacks");
            check(screen.pm.listener==null && screen.pm.added==screen.pm.removed,"balanced thermal listener lifecycle");
            check(!child.visible && child.releases==1 && child.parent==null,"child released exactly once");
            check(original.isValid() && screen.U0.parent.releases==0,"borrowed layers untouched");
            check(gl.closes==1 && worker.quit && output.releases==1 && (gl.input==null || gl.input.releases==1),"GL and surfaces released once");
            check(screen.i0.resets-initialResets==restores,"expected direct restore count");
            if(restores>0)check(f.connected==original,"direct output restored");
        }
    }
    private static void awaitScan(Case c,boolean ultra) throws Exception {
        QualityMeta.next=new QualityMeta();
        if (ultra) {
            c.f.width=QualityMeta.next.width=3840;
            c.f.height=QualityMeta.next.height=2160;
            c.f.codec="hevc"; QualityMeta.next.hevc=true;
        }
        Handler.posted=new java.util.concurrent.CountDownLatch(1);
        main.fire();
        check(Handler.posted.await(3,java.util.concurrent.TimeUnit.SECONDS),"background probe returned");
        Handler.posted=null;
    }
    private static void prepare(Case c,boolean ultra) throws Exception {
        c.initialResets=c.screen.i0.resets;
        c.screen.i0.X=5; Quality.resume(c.screen);
        Quality.playback(c.screen,5);Quality.request(c.screen);Quality.focus(c.screen,true);
        check(main.waiting()==1 && Handler.lastDelay==96,"coalesced short startup");
        awaitScan(c,ultra);
        main.drain();
        Object a=field(null,"live");check(a!=null && (boolean)field(a,"automatic"),"automatic session");
        c.gl=(QualityGl)field(a,"gl");
        c.worker=((Handler)field(a,"worker")).getLooper();
        c.child=(SurfaceControl)field(a,"child");
        c.output=(Surface)field(a,"output");
        check(c.child.width==(ultra?3840:2560) && c.child.height==(ultra?2160:1440) && !c.child.visible,"native UHD or HD upscale");
    }
    private static void autoCases() throws Exception {
        Case c=new Case();c.screen.i0.X=5;c.f.width=0;Quality.resume(c.screen);
        main.fire();
        check(Handler.lastDelay==160 && main.waiting()==1,"bounded delay while awaiting video dimensions");
        c.f.width=1280;awaitScan(c,false);main.drain();
        check(field(null,"live")!=null,"late dimensions can still start auto");
        Object active=field(null,"live");
        Looper q=((Handler)field(active,"worker")).getLooper();
        Quality.stop(c.screen);q.drain();main.drain();
        check(main.waiting()==0 && q.waiting()==0 && field(null,"live")==null,"late start cleanup");
        c=new Case();prepare(c,true);
        c.worker.drain();main.drain(); c.gl.first.run();main.drain();
        check(c.child.visible && c.f.connected==c.gl.input,"automatic HEVC UHD");
        c.gl.failed.run(); c.disposed(1);
        Quality.focus(c.screen,true); Quality.playback(c.screen,5);
        check(main.waiting()==0 && Quality.held(c.f),"no retry after GPU failure");
        c.f.N=new android.net.Uri(); Quality.request(c.screen);
        check(main.waiting()==1 && !Quality.held(c.f),"new URI permitted");
        Quality.stop(c.screen);check(main.waiting()==0,"stop cancels scheduled scan");

        c=new Case();prepare(c,false);
        c.screen.i0.X=4;c.f.r=false;Quality.playback(c.screen,4); c.disposed(0);
        check(!Quality.held(c.f),"paused while opening");
        c.f.r=true;prepare(c,false); c.worker.drain();main.drain();
        Quality.pause(c.screen);c.disposed(1);
        check(!Quality.held(c.f),"lifecycle interruption allows auto again");
        prepare(c,false); c.screen.focus=false; c.worker.drain();c.disposed(0);
        check(!Quality.held(c.f),"focus rechecked before native attach");
        c.screen.focus=true;Quality.focus(c.screen,true);check(main.waiting()==1,"focus reschedules");
        Quality.pause(c.screen);check(main.waiting()==0,"onPause cancels");

        c=new Case();c.screen.i0.X=5;Quality.resume(c.screen);
        awaitScan(c,false);c.f.N=new android.net.Uri();main.drain();
        check(field(null,"live")==null && c.f.bindings==1,"stale URI rejected");
        Quality.request(c.screen);awaitScan(c,false);c.screen.enabled=false;main.drain();
        check(field(null,"live")==null && main.waiting()==0,"auto off cancels result");
        Quality.request(c.screen);main.fire();check(main.waiting()==0,"off suppresses scan");
        c.screen.enabled=true;Quality.request(c.screen);awaitScan(c,false);Quality.pause(c.screen);main.drain();
        check(field(null,"live")==null && main.waiting()==0,"paused probe stale");
        Quality.resume(c.screen);awaitScan(c,true);c.f.codec="h264";main.drain();
        check(field(null,"live")==null && main.waiting()==0,"codec mismatch rejected");
        c.screen.pm.thermal=3;Quality.request(c.screen);main.fire();
        check(main.waiting()==1 && Handler.lastDelay==5000 && field(null,"live")==null,"hot device stays direct");
        c.screen.pm.thermal=0;c.screen.focus=false;Quality.request(c.screen);
        for(int i=0;i<5;i++)main.fire();
        check(main.waiting()==0 && field(null,"live")==null,"bounded focus wait");
        Quality.stop(c.screen);
    }
    private static void thermalCases() throws Exception {
        Case c=new Case(); c.screen.setting=120; prepare(c,true);
        PowerManager pm=c.screen.pm;
        check(pm.added==1,"initial observer");
        pm.send(1);main.drain();
        check(c.gl.heat==1,"event before GL open");
        c.worker.drain();main.drain();c.gl.first.run();main.drain();
        pm.send(2);main.drain();
        check(c.gl.heat==2 && c.child.visible && c.gl.requested==120 && main.waiting()==1,
              "moderate status reaches active GL without rebinding");
        pm.send(0);main.drain();
        check(c.gl.heat==0 && c.child.visible && pm.added==1 && c.screen.i0.resets==0,"immediate cool");
        pm.send(3);pm.send(1);main.drain();
        check(c.gl.heat==1 && c.child.visible,"stale severe event cannot override newer reading");
        pm.send(3);main.drain();c.worker.drain();
        check(!c.child.visible && c.f.connected==c.original && c.gl.heat==3 && !Quality.held(c.f),
              "severe direct output does not latch a GPU failure");
        check(main.waiting()==1 && pm.listener==null && pm.removed==1,"session observer removed");
        main.fire();
        check(pm.added==2 && main.waiting()==1 && Handler.lastDelay==5000,"temporary cooling observer");
        String hud=Quality.snapshot(c.screen);
        check(hud.contains("温度制限　高温") && !hud.contains("省電力"),"hot direct status");
        main.fire();main.fire();
        check(pm.added==2 && main.waiting()==1 && c.screen.i0.resets==1,"no rebind while severe");
        QualityMeta.next=new QualityMeta();QualityMeta.next.width=3840;QualityMeta.next.height=2160;QualityMeta.next.hevc=true;
        pm.send(1);Handler.posted=new java.util.concurrent.CountDownLatch(1);main.drain();
        check(Handler.posted.await(3,java.util.concurrent.TimeUnit.SECONDS),"immediate fresh probe on cooling");
        Handler.posted=null;main.drain();
        Object a=field(null,"live");
        check(a!=null && pm.added==3 && pm.removed==2 && ((QualityGl)field(a,"gl")).heat==1,"fresh session after cooling");
        Looper worker=((Handler)field(a,"worker")).getLooper();
        Quality.stop(c.screen);worker.drain();main.drain();
        check(pm.listener==null && main.waiting()==0,"no observer after stop");

        c=new Case();prepare(c,false);pm=c.screen.pm;
        c.worker.drain();main.drain();c.gl.first.run();main.drain();
        pm.send(3);Quality.pause(c.screen);main.drain();
        check(pm.listener==null && main.waiting()==0 && c.child.visible,"paused activity ignores queued callback");
        pm.thermal=2;Quality.resume(c.screen);main.drain();
        check(pm.listener!=null && c.gl.heat==2 && c.child.visible,"resume checks fresh status");
        c.f.r=false;c.screen.i0.X=4; Quality.playback(c.screen,4);
        check(pm.listener==null && main.waiting()==0,"paused playback cancels observer");
        c.f.r=true;c.screen.i0.X=5; Quality.playback(c.screen,5);
        check(pm.listener!=null && main.waiting()==1,"resume playback reattaches observer");
        pm.send(4);main.drain();c.worker.drain();main.fire();
        pm.send(0);Quality.stop(c.screen);main.drain();
        check(main.waiting()==0 && field(null,"live")==null && pm.listener==null,"no recovery after stop");

        c=new Case();c.screen.i0.X=5;pm=c.screen.pm;pm.saving=true;Quality.resume(c.screen);main.fire();
        check(Quality.snapshot(c.screen).contains("省電力モード") && Quality.snapshot(c.screen).contains("温度制限　なし"),
              "power saving alone is not reported as high temperature");
        c.screen.enabled=false;pm.saving=false;pm.send(0);main.drain();
        check(pm.listener==null && field(null,"live")==null && main.waiting()==0,"no restart with auto off");
        Quality.stop(c.screen);

        c=new Case();pm=c.screen.pm;pm.unavailable=true;c.show();
        pm.thermal=2;main.fire();
        check(c.gl.heat==2 && pm.listener==null && c.child.visible,"observer declined, watchdog works");
        pm.thermal=3;main.fire();c.disposed(1);
        check(main.waiting()==0,"manual operation remains direct");
        c=new Case();pm=c.screen.pm;c.show();pm.failRemoval=true;
        Quality.stop(c.screen);pm.send(2);main.drain();c.worker.drain();
        check(main.waiting()==0 && field(pm.listener,"session")==null && field(pm.listener,"waiting")==null,"unregister refusal releases owners");
    }
    private static void motionRouting() throws Exception {
        Display screen=new Display();
        check(Quality.motionCap(null,120)==0,"no active display");
        check(Quality.motionCap(screen,120)==120 && Quality.motionCap(screen,0)==0,"supported choices");
        check(Quality.motionCap(screen,144)==0,"unexpected setting");
        screen.rates=new float[]{Float.NaN,Float.POSITIVE_INFINITY,59.94f,90};
        check(Quality.motionCap(screen,120)==60,"avoid unsupported 120");
        screen.mode.alt=new float[]{119.88f};
        check(Quality.motionCap(screen,120)==120,"fractional alternative refresh");
        screen.mode.alt=new float[]{};
        Display.Mode other=new Display.Mode(120);
        other.w=1920;screen.modes=new Display.Mode[]{other};
        check(Quality.motionCap(screen,120)==60,"ignore another resolution");
        other.w=3120;
        check(Quality.motionCap(screen,120)==120,"same resolution allowed");
        screen.mode.rate=50; screen.modes=new Display.Mode[]{};screen.rates=new float[]{50};
        check(Quality.motionCap(screen,120)==0,"50 Hz source display");
        Case c=new Case();c.screen.setting=120;c.show();
        check(c.gl.requested==120 && c.gl.notify!=null,"target initialized before frame");
        c.gl.report(120);main.drain();
        check(c.output.fps==120 && Math.abs(c.gl.fps-30)<0.01 && c.original.hints==0,"source and output clocks isolated");
        c.gl.report(60);main.drain();
        check(c.output.fps==60 && c.f.P==1,"tier downgrade without speed change");
        c.f.r=false;Quality.state(c.f);main.drain();
        check(c.output.fps==0 && c.gl.fps==0 && main.waiting()==0,"no paused vote");
        c.f.r=true;c.f.P=1.5;
        c.gl.report(0);main.drain();
        check(Math.abs(c.output.fps-45)<0.01,"interpolation disabled after overload");
        c.display.rates=new float[]{60};c.gl.report(120);main.drain();
        check(c.gl.requested==60 && c.output.fps<61,"cap stale callback");
        c.output.failVote=true;c.gl.report(60);main.drain();
        check(c.child.visible && c.f.connected==c.gl.input,"platform rate refusal is nonfatal");
        c.output.failVote=false;main.fire();
        check(c.output.fps==60,"retry advisory vote");
        Quality.stop(c.screen);c.gl.report(120);c.disposed(1);
        c=new Case();c.screen.setting=999;c.show();
        check(c.gl.requested==0,"invalid preference ignored");
        Quality.stop(c.screen);c.disposed(1);
    }
    static void coverage() throws Exception {
        Case c=new Case();
        QualityMeta m=new QualityMeta();
        for(String codec:new String[]{"h264","hevc","vp8","vp9"}) {
            c.f.codec=m.video=codec;
            for(int format:new int[]{-1,0,12,23,24,167}) {
                c.f.format=format;check(Quality.reject(c.screen,c.f,m)==null,"allowed 8 bit "+codec+" "+format);
            }
            for(int format:new int[]{63,64,100,168}) {
                c.f.format=format;check(Quality.reject(c.screen,c.f,m)!=null,"reject other pixel formats");
            }
            c.f.format=0; c.f.codec="av1";check(Quality.reject(c.screen,c.f,m)!=null,"stream match required");
        }
        c.f.codec=m.video="h264";
        for(int interval:new int[]{0,8333333,11111111,16666666,40000000,100000000,200000000}) {
            c.f.interval=interval;
            check(Quality.reject(c.screen,c.f,m)==null,"accepted rate "+interval);
        }
        c.f.width=m.width=3840;c.f.height=m.height=2160;
        c.screen.U0.shownWidth=1080;c.screen.U0.shownHeight=608;
        check(Quality.reject(c.screen,c.f,m)==null,"UHD in smaller window");
        c.screen.U0.shownWidth=638;
        check(Quality.reject(c.screen,c.f,m)!=null,"tiny view stays direct");
        c=new Case();c.screen.setting=120;c.show();
        c.f.interval=0; Quality.state(c.f);main.drain();
        check(c.gl.fps==-1 && c.output.fps==0,"learn rate without stale hint");
        c.gl.report(120);main.drain();
        check(c.output.fps==120 && c.gl.fps==-1,"allow measured target");
        c.f.r=false;Quality.state(c.f);main.drain();
        check(c.output.fps==0 && c.gl.fps==0 && main.waiting()==0,"pause overrides missing timing");
        c.f.r=true;c.f.interval=11111111;Quality.state(c.f);main.drain();
        check(c.output.fps==120 && Math.abs(c.gl.fps-90)<.01,"90 to 120 fps");
        Quality.stop(c.screen);c.disposed(1);
    }
    private static void portraitAndHud() throws Exception {
        for(int turn:new int[]{0,90,180,270}) {
            for(boolean tall:new boolean[]{false,true}) {
                Case c=new Case();
                c.screen.i0.X=5;c.screen.setting=120;
                QualityMeta m=QualityMeta.next=new QualityMeta();
                m.width=tall?2160:3840; m.height=tall?3840:2160; m.rotation=turn;
                c.f.y=turn==90||turn==270;
                c.f.width=m.displayWidth();c.f.height=m.displayHeight();
                boolean portrait=c.f.width<c.f.height;
                c.screen.U0.shownWidth=portrait?1080:1920;
                c.screen.U0.shownHeight=portrait?1920:1080;
                c.holder.frame.w=c.screen.U0.shownWidth;
                c.holder.frame.h=c.screen.U0.shownHeight;
                Quality.resume(c.screen);
                check(QualityHud.screen==c.screen && QualityHud.source!=null,"HUD while preparing");
                Handler.posted=new java.util.concurrent.CountDownLatch(1);
                main.fire();
                check(Handler.posted.await(3,java.util.concurrent.TimeUnit.SECONDS),"rotation probe posted");
                Handler.posted=null;main.drain();
                Object a=field(null,"live");check(a!=null,"orientation aligned");
                c.gl=(QualityGl)field(a,"gl");c.worker=((Handler)field(a,"worker")).getLooper();
                c.child=(SurfaceControl)field(a,"child");c.output=(Surface)field(a,"output");
                check(c.child.width==c.f.width && c.child.height==c.f.height && c.child.format==1,"full native SDR buffer");
                c.worker.drain();main.drain();
                check(c.gl.rotation==turn && c.gl.outW==c.f.width && c.gl.outH==c.f.height,"corrected axes");
                check(c.gl.encodedW==m.width && c.gl.encodedH==m.height,"original decoder axes");
                c.holder.frame.w=portrait?720:1280;c.holder.frame.h=portrait?1280:720;
                c.gl.first.run();main.drain();
                check(c.child.sx==c.holder.frame.w/(float)c.f.width && c.child.sy==c.holder.frame.h/(float)c.f.height,
                    "late size applied before the first visible frame");
                String text=QualityHud.source.call();
                check(c.child.visible && c.gl.watch && text.contains("補間　動作中 120fps") &&
                    text.contains(c.f.width+"×"+c.f.height+" → "+c.f.width+"×"+c.f.height),"native status");
                int binds=c.f.bindings;
                Quality.request(c.screen); // MX calls setFixedSize after our hook
                c.holder.frame.w=c.screen.U0.shownWidth=portrait?1440:2560;
                c.holder.frame.h=c.screen.U0.shownHeight=portrait?2560:1440;
                main.drain();
                check(a==field(null,"live") && c.child.visible && !Quality.held(c.f) && c.f.bindings==binds
                        && c.child.width==c.f.width && c.child.height==c.f.height && c.gl.output==c.output
                        && c.child.sx==c.holder.frame.w/(float)c.f.width && c.child.sy==c.holder.frame.h/(float)c.f.height
                        && QualityHud.source.call().contains("補間　動作中 120fps"), "native correction survives resize");
                Quality.focus(c.screen,false);check(!c.gl.watch && QualityHud.source==null,"lost focus");
                Quality.focus(c.screen,true);check(c.gl.watch && QualityHud.source!=null,"resumed in place");
                c.f.r=false;c.screen.i0.X=4;Quality.playback(c.screen,4);
                check(QualityHud.source==null && !c.gl.watch && Quality.snapshot(c.screen)==null,"no paused tracking");
                c.f.r=true;c.screen.i0.X=5;Quality.playback(c.screen,5);
                check(QualityHud.source!=null && c.gl.watch,"resume after settings");
                c.screen.status=false; Quality.request(c.screen);
                check(!c.gl.watch && QualityHud.source==null,"hidden stops statistics");
                c.screen.status=true;Quality.request(c.screen);
                c.gl.failed.run();c.disposed(1);
                check(!c.gl.watch && QualityHud.source.call().contains("直接出力"),"direct fallback status");
                check(QualityHud.source.call().contains("理由　GPU処理の中断"),"specific direct reason");
                c.f.N=new android.net.Uri();
                check(!QualityHud.source.call().contains("GPU処理"),"no reason retained for another clip");
                Quality.stop(c.screen);check(QualityHud.source==null,"owner released");
            }
        }
    }
    private static void transitions() throws Exception {
        Case c=new Case();c.screen.i0.X=5;Quality.resume(c.screen);
        awaitScan(c,false);int reads=QualityMeta.reads;
        c.f.p=null;main.drain();
        check(field(null,"live")==null && main.waiting()==1 && !Quality.held(c.f),"temporary detach during scan");
        c.f.p=c.holder;c.holder.frame.h=0;main.fire();
        check(main.waiting()==1 && field(null,"live")==null,"await nonempty frame");
        c.holder.frame.h=720;main.fire();
        Object a=field(null,"live");
        check(a!=null && QualityMeta.reads==reads,"single metadata probe across layout changes");
        Looper worker=((Handler)field(a,"worker")).getLooper();
        Quality.stop(c.screen);worker.drain();main.drain();

        c=new Case();prepare(c,false);c.worker.drain();main.drain();c.gl.first.run();main.drain();
        Method comparison=Quality.class.getDeclaredMethod("comparison",ActivityScreen.class,FFPlayer.class);
        comparison.setAccessible(true);
        ((android.widget.CheckBox)comparison.invoke(null,c.screen,c.f)).setChecked(true);
        check(c.gl.split,"start comparison before rebind");
        c.f.l0(c.holder,c.display,32);c.worker.drain();main.drain();
        check(c.f.connected==c.original && main.waiting()==1 && !Quality.held(c.f),"allow stock rebind first");
        awaitScan(c,false);main.drain();
        a=field(null,"live");check(a!=null,"recovery after rebind");
        check(((QualityGl)field(a,"gl")).split,"comparison survives MX surface change");
        worker=((Handler)field(a,"worker")).getLooper();
        worker.drain();main.drain();((QualityGl)field(a,"gl")).first.run();main.drain();
        check(c.f.connected!=c.original && Quality.snapshot(c.screen).contains("動作中"),"auto relaunch");
        c.screen.window.attrs.flags=WindowManager.LayoutParams.FLAG_SECURE;
        c.f.l0(c.holder,c.display,32);worker.drain();main.fire();
        check(field(null,"live")==null && main.waiting()==0 && c.f.connected==c.original
                && Quality.snapshot(c.screen).contains("保護された画面"),"security rechecked on rebound");
        Quality.stop(c.screen);

        c=new Case();c.screen.i0.X=5;Quality.resume(c.screen);awaitScan(c,false);
        QualityMeta.next.reason="映像形式";main.drain();
        check(Quality.held(c.f) && Quality.snapshot(c.screen).contains("理由　映像形式"),"metadata exclusion visible");
        Quality.request(c.screen);check(main.waiting()==0,"excluded file does not loop");
        Quality.stop(c.screen);
        c=new Case();QualityMeta m=new QualityMeta();m.rotation=90;
        check(Quality.reject(c.screen,c.f,m)!=null,"coded dimensions without rotation rejected");
        c.f.width=720;c.f.height=1280;
        check(Quality.reject(c.screen,c.f,m)==null,"decoder already reports presentation size");
    }
    private static void hlgPortrait() throws Exception {
        for(int turn:new int[]{0,90,270}) {
            Case c=new Case();
            c.screen.i0.X=5;c.screen.setting=120;c.f.format=167;
            c.screen.U0.shownWidth=c.holder.frame.w=1080;
            c.screen.U0.shownHeight=c.holder.frame.h=1920;
            c.f.width=2160;c.f.height=3840;c.f.y=turn!=0;c.f.codec="hevc";
            QualityMeta m=QualityMeta.next=new QualityMeta();
            m.width=turn==0?2160:3840;m.height=turn==0?3840:2160;
            m.rotation=turn;m.hevc=true;m.hlg=true;
            c.display.mode.hdr=new int[]{2,4};
            check(Quality.reject(c.screen,c.f,m).contains("画面のHLG"),"HDR10 display alone insufficient");
            c.display.mode.hdr=new int[]{2,3};
            for (int code:new int[]{0,12,23,24,63,162}) {
                c.f.format=code;check(Quality.reject(c.screen,c.f,m)!=null,"wrong HLG pixel layout "+code);
            }
            for (int code:new int[]{64,161,-1,167}) {
                c.f.format=code;check(Quality.reject(c.screen,c.f,m)==null,"Main10 or opaque "+code);
            }
            Quality.resume(c.screen);
            Handler.posted=new java.util.concurrent.CountDownLatch(1);main.fire();
            check(Handler.posted.await(3,java.util.concurrent.TimeUnit.SECONDS),"HLG probe returned");
            Handler.posted=null;main.drain();
            Object a=field(null,"live");check(a!=null,"HLG session");
            c.gl=(QualityGl)field(a,"gl");c.worker=((Handler)field(a,"worker")).getLooper();
            c.child=(SurfaceControl)field(a,"child");c.output=(Surface)field(a,"output");
            check(c.child.format==43 && c.child.width==2160 && c.child.height==3840 && !c.child.visible,
                    "RGB10_A2 native portrait surface");
            if(turn==270) {c.gl.failOpen=true;c.gl.error="HLG出力非対応";}
            c.worker.drain();main.drain();
            if(turn==270) {
                c.disposed(0);
                check(Quality.snapshot(c.screen).contains("HLG出力非対応") && c.f.connected==c.original,
                        "no decoder redirection if HLG output unsupported");
            } else {
                check(c.gl.hlg && c.gl.requested==120 && c.gl.rotation==turn,"HLG signal passed to worker");
                c.gl.first.run();main.drain();
                c.holder.frame.w=1440;c.holder.frame.h=2560;Quality.request(c.screen);main.drain();
                String text=Quality.snapshot(c.screen);
                check(text.contains("HLG 10bit") && text.contains("動作中 120fps") && c.child.visible
                        && c.child.width==2160 && c.child.height==3840 && c.child.sx==1440f/2160,
                        "HLG motion and full portrait after resize");
                if(turn==0) {
                    c.gl.error="HLG入力を確認できず";c.gl.failed.run();c.disposed(1);
                    check(Quality.snapshot(c.screen).contains(c.gl.error),"incompatible frame returns to direct");
                } else {
                    c.display.mode.hdr=new int[]{};Quality.state(c.f);c.disposed(1);
                    check(Quality.snapshot(c.screen).contains("画面のHLG"),"display change restores direct");
                }
            }
            Quality.stop(c.screen);
        }
    }
    private static android.widget.CheckBox option(Case c,String key)throws Exception {
        Method option=Quality.class.getDeclaredMethod("srOption",ActivityScreen.class,FFPlayer.class,String.class,String.class);
        option.setAccessible(true);
        return (android.widget.CheckBox)option.invoke(null,c.screen,c.f,key,key);
    }
    private static void superResolutionSettings() throws Exception {
        for (int mask=0;mask<4;mask++) {
            Case c=new Case();
            boolean multi=(mask&1)!=0,ai=(mask&2)!=0;
            if(mask!=3)c.screen.putBoolean("multi_sr",multi).putBoolean("ai_sr",ai);
            c.show();
            check(c.gl.srChanges==1 && c.gl.multi==multi && c.gl.ai==ai,"SR startup options");
            android.widget.CheckBox m=option(c,"multi_sr"),a=option(c,"ai_sr");
            check(m.checked==multi && a.checked==ai && c.gl.srChanges==1,"read options without GL mutation");
            m.setChecked(!multi);
            check(c.gl.srChanges==2 && c.gl.multi!=multi && c.gl.ai==ai,"live multi change");
            a.setChecked(!ai);
            check(c.gl.srChanges==3 && c.gl.multi!=multi && c.gl.ai!=ai,"live AI change");
            check(c.f.connected==c.gl.input && c.child.visible && c.child.shows==1,"no decoder rebind");
            Quality.stop(c.screen);c.disposed(1);
            a.setChecked(ai);
            check(c.gl.srChanges==3,"no update to disposed GL");
        }
    }
    private static void prioritiesAndSplit() throws Exception {
        Case c=new Case();
        c.screen.setting=120;
        c.show();
        check(c.gl.level==1 && !c.gl.split && c.gl.ai && c.gl.multi,"strong defaults applied before playback");
        Method comp=Quality.class.getDeclaredMethod("comparison",ActivityScreen.class,FFPlayer.class);
        comp.setAccessible(true);
        android.widget.CheckBox split=(android.widget.CheckBox)comp.invoke(null,c.screen,c.f);
        check(split.enabled && !split.checked,"split begins unchecked");
        c.f.r=false;
        split.setChecked(true);
        check(c.gl.refreshes==1,"paused comparison refresh");
        c.f.r=true;
        check(c.gl.split && c.gl.level==1 && c.gl.requested==120,"split preserves requested interpolation");
        check(((android.widget.CheckBox)comp.invoke(null,c.screen,c.f)).checked,"split persists during session");
        Method preset=Quality.class.getDeclaredMethod("preset",ActivityScreen.class,FFPlayer.class,int.class,
            android.widget.CheckBox.class,android.widget.CheckBox.class);
        preset.setAccessible(true);
        android.widget.CheckBox m=option(c,"multi_sr"),a=option(c,"ai_sr");
        m.setChecked(false);a.setChecked(false);
        int before=c.gl.srChanges;
        preset.invoke(null,c.screen,c.f,2,m,a);
        check(c.gl.level==2 && c.gl.multi && c.gl.ai && c.gl.split && c.gl.srChanges==before+1,"preset applied once and respects split");
        a.setChecked(false);
        check(c.gl.level==2 && c.gl.split && !c.gl.ai && c.gl.multi,"AI independent");
        check(c.f.connected==c.gl.input && c.child.shows==1,"no decoder rebind");
        Quality.stop(c.screen); c.disposed(1);
        c.initialResets=c.screen.i0.resets;
        c.show();
        check(!c.gl.split && !c.gl.ai && c.gl.multi && c.gl.level==2,"fresh session retains manual choices but resets split");
        split.setChecked(false);split.setChecked(true);
        check(!c.gl.split,"stale dialog cannot touch new session");
        c.gl.eligible=false;
        check(!((android.widget.CheckBox)comp.invoke(null,c.screen,c.f)).enabled,"ineligible session disables split");
        Quality.stop(c.screen); c.disposed(1);
    }
    private static void exportOwnership() throws Exception {
        Case c=new Case();
        Method add=Quality.class.getDeclaredMethod("exportControl",android.widget.LinearLayout.class,ActivityScreen.class,FFPlayer.class);
        add.setAccessible(true);
        android.widget.LinearLayout panel=new android.widget.LinearLayout(c.screen);
        c.screen.window.attrs.flags=8192;
        add.invoke(null,panel,c.screen,c.f);
        check(panel.last==null,"no export under secure flag");
        c.screen.window.attrs.flags=0;
        add.invoke(null,panel,c.screen,c.f);
        android.widget.Button button=(android.widget.Button)panel.last;
        check(button!=null && QualityExport.starts==0,"explicit export only");
        button.click();
        check(QualityExport.starts==1,"explicit export delivered");
        c.screen.window.attrs.flags=8192;button.click();
        c.screen.window.attrs.flags=0;
        android.net.Uri first=c.f.N;
        c.f.N=new android.net.Uri();button.click();
        c.f.N=first;c.screen.i0.U.e=new FFPlayer();button.click();
        check(QualityExport.starts==1,"secure, switched video or changed player cannot launch");
    }
    private static void lowResolutionSessions() throws Exception {
        int[][] cases={{640,360,3120,1440,1920,1080},{360,640,1440,3120,1080,1920},
            {854,480,3120,1440,2562,1440},{480,854,1440,3120,1440,2562},
            {1280,720,3120,1440,2560,1440},{720,1280,1440,3120,1440,2560},
            {640,360,1280,720,1280,720},{1280,720,640,360,1280,720}};
        for (int[] v:cases) {
            Case c=new Case(); c.screen.i0.X=5;c.screen.setting=120;
            QualityMeta m=QualityMeta.next=new QualityMeta();
            c.f.width=m.width=v[0]; c.f.height=m.height=v[1];
            m.restoration=v[1]<=360?1f:.66f;
            c.holder.frame.w=c.screen.U0.shownWidth=v[2];
            c.holder.frame.h=c.screen.U0.shownHeight=v[3];
            Quality.resume(c.screen);
            Handler.posted=new java.util.concurrent.CountDownLatch(1);
            main.fire();
            check(Handler.posted.await(3,java.util.concurrent.TimeUnit.SECONDS),"low resolution scan");
            Handler.posted=null;main.drain();
            Object a=field(null,"live");check(a!=null,"automatic restoration");
            c.gl=(QualityGl)field(a,"gl");c.worker=((Handler)field(a,"worker")).getLooper();
            c.child=(SurfaceControl)field(a,"child");c.output=(Surface)field(a,"output");
            c.worker.drain();main.drain(); c.gl.first.run();main.drain();
            check(c.gl.amount==m.restoration && c.gl.requested==120,"restoration and motion enabled");
            check(c.child.width==v[4] && c.child.height==v[5] && c.child.visible,"low-resolution target");
            check(c.gl.encodedW==v[0] && c.gl.encodedH==v[1],"decoder keeps source dimensions");
            Quality.stop(c.screen);c.disposed(1);
        }
        for(int w=128;w<=3840;w+=113)for(int h=100;h<=2160;h+=79) {
            boolean low=Math.min(w,h)<=720 && Math.max(w,h)<=1920;
            double factor=Quality.scaleFactor(w,h,3120,1440,low);
            check(factor>=1 && factor<=(low?3:2) &&
                  factor==Quality.scaleFactor(h,w,1440,3120,low),"transpose and native floor");
        }
        check(Quality.scaleFactor(640,360,3120,1440,false)==2.0,"retain HLG enlargement");
    }

    public static void main(String[] args)throws Exception {
        prioritiesAndSplit();
        exportOwnership();
        superResolutionSettings();
        lowResolutionSessions();
        hlgPortrait();
        transitions();
        thermalCases();
        portraitAndHud();
        coverage();
        motionRouting();
        Case d=new Case();
        Quality.stop(d.screen); Quality.closed(d.f); Quality.state(d.f);
        check(d.f.bindings==1 && d.f.connected==d.original && main.waiting()==0,"disabled opt-in has no work");

        Case c=new Case(); c.show();
        Quality.stop(new ActivityScreen()); Quality.closed(new FFPlayer()); Quality.binding(new FFPlayer());
        c.gl.first.run(); Quality.state(c.f); main.drain();
        check(c.child.visible && c.child.shows==1 && c.output.hints==1,"unrelated callbacks and duplicate start");
        c.f.r=false; Quality.state(c.f); main.drain();
        check(c.gl.fps==0 && c.output.fps==0 && main.waiting()==0,"no health polling while paused");
        c.f.r=true;c.f.P=1.5;Quality.state(c.f);main.drain();
        check(Math.abs(c.output.fps-45)<0.001 && main.waiting()==1,"resume and speed");
        Quality.stop(c.screen);Quality.closed(c.f);Quality.stop(c.screen);c.disposed(1);

        c=new Case(); c.start(); main.fire(); c.disposed(0);
        c=new Case(); c.start(); c.gl.failOpen=true; c.worker.drain(); c.disposed(0);
        c=new Case(); c.start(); c.worker.drain(); Quality.stop(c.screen); c.disposed(0);
        c=new Case(); c.start(); c.worker.drain(); c.f.N=new android.net.Uri(); c.disposed(0);
        c=new Case(); c.start(); c.f.accept=false; c.worker.drain(); c.disposed(1);
        c=new Case(); c.attach(); main.fire(); c.gl.first.run(); c.disposed(1);
        c=new Case(); c.attach(); c.gl.failed.run(); c.disposed(1);
        c=new Case(); c.show(); c.gl.failed.run(); c.disposed(1);
        c=new Case(); c.show(); c.screen.i0.fail=true; Quality.stop(c.screen); c.disposed(1);
        c=new Case(); c.screen.anime=true;c.show();
        check(c.gl.anime && Math.abs(c.gl.fps-30)<0.001,"initial mode and cadence");
        Quality.seeking(new FFPlayer());check(c.gl.resets==0,"other seek ignored");
        Quality.seeking(c.f);Quality.seeking(c.f);check(c.gl.resets==2,"invalidate on seek and ack");
        c.screen.pm.thermal=1; main.fire();check(c.gl.heat==1 && c.child.visible,"light pressure");
        c.screen.pm.thermal=2; main.fire();check(c.gl.heat==2 && c.child.visible,"moderate pressure");
        c.screen.pm.thermal=3; main.fire(); c.disposed(1);
        Quality.seeking(c.f);check(c.gl.resets==2,"no seek after stop");
        c=new Case(); c.show();c.screen.pm.saving=true; main.fire();c.disposed(1);
        c=new Case(); c.show(); c.holder.frame.w=1920; main.fire(); check(c.child.visible && c.child.sx==0.75f,"resize without rebind"); Quality.stop(c.screen); c.disposed(1);
        c=new Case(); c.show(); c.f.P=3; Quality.state(c.f); main.drain();
        check(c.child.visible && Math.abs(c.gl.fps-90)<.01,"keep sharpening at 90 fps");
        c.f.P=5; Quality.state(c.f); c.disposed(1);
        c=new Case(); c.show(); c.screen.i0.U.e=new FFPlayer(); Quality.stop(c.screen); c.disposed(0);
        c=new Case(); c.show(); c.f.l0(c.holder,c.display,32); c.f.l0(c.holder,c.display,32);
        check(c.f.connected==c.original,"ordinary rebind wins"); c.disposed(0);
        c=new Case(); c.show(); SurfaceHolder next=new SurfaceHolder();c.f.l0(next,c.display,32);
        check(c.f.connected==next.getSurface(),"new holder wins"); c.disposed(0);
        c=new Case(); c.attach(); c.f.l0(null,null,2); c.gl.first.run();
        check(c.f.connected==null && c.child.shows==0,"no stale show on detach"); c.disposed(0);
        c=new Case(); c.show(); FFPlayer f=c.f;
        new Handler(c.worker).post(()->Quality.closed(f)); c.worker.drain(); c.disposed(0);
        c=new Case(); c.attach(); c.screen.window.attrs.flags=WindowManager.LayoutParams.FLAG_SECURE;
        c.gl.first.run(); main.drain();
        check(c.child.shows==0,"security changed while waiting for first frame"); c.disposed(1);
        c=new Case(); c.attach(); c.gl.first.run(); c.gl.failed.run(); main.drain();
        check(!c.child.visible,"first-frame watchdog removal must not mask a queued GL failure"); c.disposed(1);
        autoCases();
        System.out.println("PASS "+checks+" Quality session lifecycle checks");
    }
}
