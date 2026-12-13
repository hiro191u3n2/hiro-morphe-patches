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
            check(!child.visible && child.releases==1 && child.parent==null,"child released exactly once");
            check(original.isValid() && screen.U0.parent.releases==0,"borrowed layers untouched");
            check(gl.closes==1 && worker.quit && output.releases==1 && (gl.input==null || gl.input.releases==1),"GL and surfaces released once");
            check(screen.i0.resets==restores,"expected direct restore count");
            if(restores>0)check(f.connected==original,"direct output restored");
        }
    }
    public static void main(String[] args)throws Exception {
        Case d=new Case();
        Quality.stop(d.screen); Quality.closed(d.f); Quality.state(d.f);
        check(d.f.bindings==1 && d.f.connected==d.original && main.waiting()==0,"disabled opt-in has no work");

        Case c=new Case(); c.show();
        Quality.stop(new ActivityScreen()); Quality.closed(new FFPlayer()); Quality.binding(new FFPlayer());
        c.gl.first.run(); Quality.state(c.f); main.drain();
        check(c.child.visible && c.child.shows==1 && c.output.hints==1,"unrelated callbacks and duplicate start");
        c.f.r=false; Quality.state(c.f); main.drain();
        check(c.output.fps==0 && main.waiting()==0,"no health polling while paused");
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
        c=new Case(); c.show(); c.screen.pm.thermal=2; main.fire(); c.disposed(1);
        c=new Case(); c.show(); c.holder.frame.w=1920; main.fire(); c.disposed(1);
        c=new Case(); c.show(); c.f.P=3; Quality.state(c.f); c.disposed(1);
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
        System.out.println("PASS "+checks+" Quality session lifecycle checks");
    }
}
