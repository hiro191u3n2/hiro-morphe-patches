import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.time.Duration;
import java.util.Collection;
import java.util.Map;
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
public class ConversationReplay {
    static final String SMS="認証コード：123456";

    StatusBarNotification post(Context app, NotificationListenerService service, boolean group) {
        Person self=new Person.Builder().setName("私").setKey("self").build();
        Person sender=new Person.Builder().setName("銀行").setUri("tel:1234").build();
        Notification.MessagingStyle style=new Notification.MessagingStyle(self)
                .setGroupConversation(group).addMessage(SMS,10L,sender);
        String label=group ? "test.GROUP" : "test.DIRECT";
        int id=group ? 4401 : 4402;
        PendingIntent read=PendingIntent.getBroadcast(app,id,
                new Intent(label).setPackage(app.getPackageName()),PendingIntent.FLAG_IMMUTABLE);
        Notification notification=new Notification.Builder(app,"sms").setSmallIcon(android.R.drawable.ic_dialog_info)
                .setStyle(style).addAction(new Notification.Action.Builder(0,"既読にする",read)
                    .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ).build()).build();
        StatusBarNotification posted=new StatusBarNotification("test.sms","test.sms",id,null,10001,0,
            notification,android.os.Process.myUserHandle(),null,id);
        Shadows.shadowOf(service).addActiveNotification(posted);
        service.onNotificationPosted(posted);
        return posted;
    }

    long calls(String action) {
        return Shadows.shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents().stream()
                .filter(intent -> action.equals(intent.getAction())).count();
    }

    @Test public void groupWithSameVisibleSenderAndBodyKeepsItsOwnActions() throws Exception {
        Class<?> events=QueueReplay.cl("app.hiro.copysms.SmsEvents");
        for (var field:events.getDeclaredFields()) {
            field.setAccessible(true);
            if (Map.class.isAssignableFrom(field.getType())) ((Map<?,?>)field.get(null)).clear();
            if (Collection.class.isAssignableFrom(field.getType())) ((Collection<?>)field.get(null)).clear();
        }
        QueueReplay delivery=new QueueReplay();
        delivery.reset(); delivery.read=true; delivery.dismiss=true;
        assertEquals("123456",delivery.run(true,SMS));
        Context app=RuntimeEnvironment.getApplication();
        String serviceName="io.github.jd1378.otphelper.NotificationListener";
        var service=(NotificationListenerService)QueueReplay.cl(serviceName).getConstructor().newInstance();
        QueueReplay.set(service,"android.content.ContextWrapper","mBase",app);
        QueueReplay.set(service,serviceName,"g",delivery.lastSettings);
        QueueReplay.set(service,serviceName,"h",delivery.lastHolder);
        QueueReplay.set(service,serviceName,"j",delivery.lastIgnored);
        StatusBarNotification group=post(app,service,true);
        post(app,service,false);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1600));
        assertEquals("Unrelated group chat received the read action",0,calls("test.GROUP"));
        assertEquals("Direct chat should receive one read action",1,calls("test.DIRECT"));
        assertEquals(1,service.getActiveNotifications().length);
        assertEquals(group.getKey(),service.getActiveNotifications()[0].getKey());
    }
}
