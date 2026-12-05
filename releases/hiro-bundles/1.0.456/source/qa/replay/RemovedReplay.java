import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=37, manifest=Config.NONE, shadows=ActionReplay.SmsDefaults.class)
public class RemovedReplay {
    Context app;
    NotificationListenerService service;
    static final String SMS="認証コード：123456";

    @Before public void accepted() throws Exception {
        Class<?> events=QueueReplay.cl("app.hiro.copysms.SmsEvents");
        for (var f:events.getDeclaredFields()) {
            f.setAccessible(true);
            if (Map.class.isAssignableFrom(f.getType())) ((Map<?,?>)f.get(null)).clear();
            if (Collection.class.isAssignableFrom(f.getType())) ((Collection<?>)f.get(null)).clear();
        }
        QueueReplay delivery=new QueueReplay();
        delivery.reset(); delivery.read=true; delivery.dismiss=true;
        assertEquals("123456",delivery.run(true,SMS));
        app=RuntimeEnvironment.getApplication();
        String ln="io.github.jd1378.otphelper.NotificationListener";
        service=(NotificationListenerService)QueueReplay.cl(ln).getConstructor().newInstance();
        QueueReplay.set(service,"android.content.ContextWrapper","mBase",app);
        QueueReplay.set(service,ln,"g",delivery.lastSettings);
        QueueReplay.set(service,ln,"h",delivery.lastHolder);
        QueueReplay.set(service,ln,"j",delivery.lastIgnored);
    }

    StatusBarNotification post(long stamp, boolean readAction) {
        var builder = new Notification.Builder(app,"sms").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("1234").setContentText(SMS);
        if (readAction) {
            PendingIntent action=PendingIntent.getBroadcast(app,1201,
                new Intent("test.lifecycle.READ").setPackage(app.getPackageName()),PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(new Notification.Action.Builder(0,"既読にする",action)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ).build());
        }
        var event=new StatusBarNotification("test.sms","test.sms",73,null,12121,0,builder.build(),
            android.os.Process.myUserHandle(),null,stamp);
        Shadows.shadowOf(service).addActiveNotification(event);
        service.onNotificationPosted(event);
        return event;
    }

    long reads(){
        return Shadows.shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents().stream()
            .filter(i -> "test.lifecycle.READ".equals(i.getAction())).count();
    }
    @Test public void userRemovalCancelsGraceAndKeyReuseNeedsNewSms(){
        StatusBarNotification first=post(100,false);
        assertEquals(1,service.getActiveNotifications().length);
        service.cancelNotification(first.getKey());
        service.onNotificationRemoved(first,null,NotificationListenerService.REASON_CANCEL);
        post(103,true);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1700));
        assertEquals(0,reads());
        assertEquals(1,service.getActiveNotifications().length);
    }
    @Test public void disconnectClosesOldClaimEvenWhenSameServiceInstanceReturns(){
        StatusBarNotification old=post(100,false);
        service.onListenerDisconnected();
        service.cancelNotification(old.getKey());
        service.onListenerConnected();
        post(103,true);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1700));
        assertEquals(0,reads());
        assertEquals(1,service.getActiveNotifications().length);
    }
    @Test public void staleRemovalOfOldRevisionPreservesTheNewerClaim(){
        StatusBarNotification old=post(100,false);
        // Replace the existing platform record; its revision is still awaiting a read action.
        service.cancelNotification(old.getKey());
        post(110,false);
        service.onNotificationRemoved(old,null,NotificationListenerService.REASON_CANCEL);
        service.cancelNotification(old.getKey());
        post(120,true);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1,reads());
        assertEquals(0,service.getActiveNotifications().length);
    }
}
