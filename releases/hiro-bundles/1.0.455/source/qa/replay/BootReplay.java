import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.os.Looper;
import java.io.File;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=37,manifest=Config.NONE,shadows={WorkCommitReplay.ReceiverResult.class,WorkCommitReplay.Settings.class})
public class BootReplay {
    @Test public void bootRebindIsDurableBeforeSystemDeliveryFinishes() throws Exception { check(true); }
    @Test public void unrelatedBroadcastDoesNotDetachOrEnqueue() throws Exception { check(false); }

    private void check(boolean boot) throws Exception {
        Context context=RuntimeEnvironment.getApplication();
        Object wm=WorkCommitReplay.manager(context);
        Class<?> implementation=Class.forName("c6.w");
        implementation.getField("o").set(null,wm);
        implementation.getField("p").set(null,wm);
        Object task=implementation.getField("h").get(wm);
        Executor serial=(Executor)Class.forName("l6.b").getField("a").get(task);
        CountDownLatch blocked=new CountDownLatch(1), gate=new CountDownLatch(1);
        serial.execute(()->{blocked.countDown();try {gate.await(8,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
        assertTrue(blocked.await(5,TimeUnit.SECONDS));
        Class<?> receiverType=Class.forName("io.github.jd1378.otphelper.BootReceiver");
        BroadcastReceiver receiver=(BroadcastReceiver)receiverType.getConstructor().newInstance();
        receiverType.getField("a").setBoolean(receiver,true); // injected dependency is unused in this callback
        WorkCommitReplay.ReceiverResult.finishes.set(0);
        WorkCommitReplay.ReceiverResult.finished=new CountDownLatch(1);
        var token=new BroadcastReceiver.PendingResult(0,null,null,1,true,false,null,0,0);
        receiver.setPendingResult(token);
        try {
            receiver.onReceive(context,new Intent(boot ? Intent.ACTION_BOOT_COMPLETED : "test.UNRELATED"));
            if (!boot) { assertSame(token,receiver.getPendingResult()); return; }
            // ActivityThread normally acknowledges immediately when the callback does not detach the result.
            assertNull("boot rebind has not entered the database yet",receiver.getPendingResult());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(0,WorkCommitReplay.ReceiverResult.finishes.get());
        } finally {gate.countDown();}
        assertTrue(WorkCommitReplay.ReceiverResult.finished.await(5,TimeUnit.SECONDS));
        File file=new File(context.getNoBackupFilesDir(),"androidx.work.workdb");
        try (SQLiteDatabase check=SQLiteDatabase.openDatabase(file.toString(),null,SQLiteDatabase.OPEN_READONLY);
             var rows=check.rawQuery("SELECT count(*) FROM WorkName n JOIN WorkSpec w ON n.work_spec_id=w.id WHERE n.name=? AND w.worker_class_name=?",new String[]{"rebind_listeners_work","io.github.jd1378.otphelper.worker.RebindListenersWorker"})) {
            assertTrue(rows.moveToFirst()); assertEquals(1,rows.getInt(0));
        }
    }
}
