import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.database.sqlite.SQLiteDatabase;
import android.os.Looper;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=37,manifest=Config.NONE,shadows={WorkCommitReplay.ReceiverResult.class,WorkCommitReplay.Settings.class})
public class WorkCommitReplay {
    @Implements(BroadcastReceiver.PendingResult.class)
    public static class ReceiverResult {
        static final AtomicInteger finishes = new AtomicInteger();
        static CountDownLatch finished;
        @Implementation protected void finish() { finishes.incrementAndGet(); finished.countDown(); }
    }
    @Implements(Resources.class)
    public static class Settings {
        @Implementation protected boolean getBoolean(int id) { return false; }
    }
    static Class<?> c(String s) throws Exception { return Class.forName(s); }
    static Object allocate(String s) throws Exception {
        var f = c("sun.misc.Unsafe").getDeclaredField("theUnsafe"); f.setAccessible(true);
        return f.getType().getMethod("allocateInstance",Class.class).invoke(f.get(null),c(s));
    }
    static Object manager(Context ctx) throws Exception {
        Object builder=allocate("a2.e0");
        Object cfg=c("b6.c").getConstructor(c("a2.e0")).newInstance(builder);
        return c("c6.y").getMethod("u",Context.class,c("b6.c")).invoke(null,ctx,cfg);
    }
    static Object request() throws Exception {
        Object b = c("b6.c0").getConstructor(Class.class,int.class).newInstance(c("io.github.jd1378.otphelper.worker.CodeDetectedWorker"),0);
        // Leave the request available across process restarts; no test worker or app service runs.
        Object spec = c("b6.c0").getField("b").get(b);
        c("j6.n").getField("g").setLong(spec,3600000L);
        return c("b6.c0").getMethod("a").invoke(b);
    }
    @Test public void warmDeliveryIsProtectedThroughBothCommits() throws Exception { checkTwoCommits(false,false); }
    @Test public void coldReplayIsProtectedThroughBothCommits() throws Exception { checkTwoCommits(true,false); }
    @Test public void systemDeadlineReleasesOnceEvenWithBlockedDatabase() throws Exception { checkTwoCommits(false,true); }

    private void checkTwoCommits(boolean cold, boolean timeout) throws Exception {
        Context ctx=RuntimeEnvironment.getApplication();
        Object wm=manager(ctx), task=c("c6.w").getField("h").get(wm);
        Executor serial=(Executor)c("l6.b").getField("a").get(task);
        CountDownLatch blocked=new CountDownLatch(1), gate=new CountDownLatch(1);
        serial.execute(()->{blocked.countDown();try {gate.await(8,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
        assertTrue("serialized task executor",blocked.await(5,TimeUnit.SECONDS));
        List<String> ids=new ArrayList<>();
        BroadcastReceiver rx=new BroadcastReceiver(){
            @Override public void onReceive(Context context, Intent i) {
                try {
                    for(int n=0;n<2;n++) {
                        Object req=request();
                        ids.add(c("b6.m0").getField("a").get(req).toString());
                        c("app.hiro.copysms.WorkCommit").getMethod("enqueue",BroadcastReceiver.class,c("b6.l0"),c("b6.d0")).invoke(null,this,wm,req);
                    }
                } catch(Exception failed) { throw new AssertionError(failed); }
            }
        };
        ReceiverResult.finishes.set(0); ReceiverResult.finished=new CountDownLatch(1);
        rx.setPendingResult(new BroadcastReceiver.PendingResult(0,null,null,1,true,false,null,0,0));
        try {
            if (cold) {
                BroadcastReceiver.PendingResult detached=rx.goAsync();
                var replay=c("app.hiro.copysms.WorkCommit").getDeclaredMethod("replay",BroadcastReceiver.class,Context.class,Intent.class,Runnable.class);
                replay.setAccessible(true);
                replay.invoke(null,rx,ctx,new Intent(),(Runnable)detached::finish);
            } else {
                rx.onReceive(ctx,new Intent());
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(0,ReceiverResult.finishes.get());
            assertNull("broadcast detached from the main callback",rx.getPendingResult());
            if (timeout) assertTrue("bounded system lifetime", ReceiverResult.finished.await(7,TimeUnit.SECONDS));
        } finally { gate.countDown(); }
        assertTrue("transaction and serial acknowledgement completed", ReceiverResult.finished.await(5,TimeUnit.SECONDS));
        CountDownLatch drained=new CountDownLatch(1);
        serial.execute(drained::countDown);
        assertTrue(drained.await(4,TimeUnit.SECONDS));
        assertEquals(1,ReceiverResult.finishes.get());
        File db = new File(ctx.getNoBackupFilesDir(),"androidx.work.workdb");
        assertTrue("WorkManager database was created on disk",db.isFile());
        // Open an independent SQLite connection so the assertions cannot observe the enqueueing connection's uncommitted rows.
        try (SQLiteDatabase check=SQLiteDatabase.openDatabase(db.toString(),null,SQLiteDatabase.OPEN_READONLY);
             var rows=check.rawQuery("SELECT id FROM workspec WHERE id IN (?, ?)",ids.toArray(new String[0]))) {
            List<String> stored=new ArrayList<>(); while(rows.moveToNext()) stored.add(rows.getString(0));
            assertEquals(2,stored.size()); assertTrue(stored.containsAll(ids));
        }
    }
}
