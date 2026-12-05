import android.content.BroadcastReceiver;
import android.content.Intent;
import android.provider.Telephony;
import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37, manifest=Config.NONE, shadows=ColdArrivalReplay.Result.class)
public class ColdArrivalReplay {
    @Implements(BroadcastReceiver.PendingResult.class)
    public static class Result {
        static CountDownLatch finished;
        @Implementation protected void finish() { finished.countDown(); }
    }

    private static final class Gate extends CountDownLatch {
        final CountDownLatch waiting = new CountDownLatch(1);
        final CountDownLatch schedule = new CountDownLatch(1);
        Gate() { super(1); }
        @Override public boolean await(long timeout, TimeUnit unit) throws InterruptedException {
            waiting.countDown();
            return super.await(timeout, unit) && schedule.await(timeout, unit);
        }
    }

    private static Intent sms(String... parts) throws Exception {
        Object[] pdus = new Object[parts.length];
        for (int i=0; i<parts.length; i++) pdus[i]=SmsReplay.pdu(parts[i], parts.length, i+1);
        return new Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION).putExtra("format","3gpp").putExtra("pdus",pdus);
    }

    private void checkDelivery(boolean secondRecognized) throws Exception {
        OrderReplay app = new OrderReplay();
        app.reset();
        app.setup();
        app.receive("認証コード：333333"); // Initialize the stock receiver's dependencies.
        Field captured=QueueReplay.class.getDeclaredField("request");
        captured.setAccessible(true); captured.set(null,null);
        // Work enqueue is captured; the cold receiver must still finish its PendingResult.
        Class<?> wm=QueueReplay.cl("c6.w");
        QueueReplay.set(wm.getField("p").get(null),"c6.w","h",QueueReplay.allocate("l6.b"));
        String name="io.github.jd1378.otphelper.SmsListener";
        BroadcastReceiver receiver=(BroadcastReceiver)QueueReplay.cl(name).getConstructor().newInstance();
        QueueReplay.set(receiver,name,"a",true); QueueReplay.set(receiver,name,"c",app.lastSettings);
        QueueReplay.set(receiver,name,"d",app.lastHolder); QueueReplay.set(receiver,name,"e",app.lastIgnored);
        Gate gate=new Gate(); QueueReplay.set(app.lastSettings,"h7.a","b",gate);
        Result.finished = new CountDownLatch(1);
        receiver.setPendingResult(new BroadcastReceiver.PendingResult(0,null,null,1,true,false,null,0,0));
        var context=RuntimeEnvironment.getApplication();
        receiver.onReceive(context,sms("認証コード：111","111"));
        try {
            assertTrue(gate.waiting.await(2,TimeUnit.SECONDS));
            gate.countDown();
            receiver.onReceive(context,sms(secondRecognized?"認証コード：222222":"ご利用ありがとうございます"));
            Object second=captured.get(null);
            if (secondRecognized) {
                assertNotNull(second);
                app.runDetection(QueueReplay.get(QueueReplay.get(second,"b"),"e"), true, true);
                assertEquals("222222",app.clipboard());
            } else {
                assertNull(second);
            }
            captured.set(null,null);
        } finally {
            gate.schedule.countDown();
        }
        assertTrue(Result.finished.await(3,TimeUnit.SECONDS));
        Object first=captured.get(null);
        assertNotNull(first);
        app.runDetection(QueueReplay.get(QueueReplay.get(first,"b"),"e"),true,true);
        String expected=secondRecognized ? "222222" : "111111";
        assertEquals(expected,app.clipboard());
        assertEquals(expected,app.manager.getActiveNotifications()[0].getNotification().extras.getString("code"));
    }

    @Test public void deferredMultipartCannotReplaceAWarmCode() throws Exception { checkDelivery(true); }
    @Test public void anOrdinaryWarmMessageDoesNotSuppressTheDeferredCode() throws Exception { checkDelivery(false); }
}
