package app.hiro.copysms;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Looper;
import android.os.UserHandle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=37, manifest=Config.NONE, shadows={SmsNotificationActionsTest.SmsRole.class,SmsRevisionTest.Cancels.class})
public class SmsRevisionTest {
    private static final String APP="example.sms", SENDER="09012345678", SMS="テストの認証コードは123456です。";
    @Implements(NotificationListenerService.class)
    public static class Cancels {
        static List<String> cancelled = new ArrayList<>();
        @Implementation protected void cancelNotification(String key){cancelled.add(key);}
    }
    static class Service extends NotificationListenerService implements SmsActionSettings {
        @Override public int smsActionFlags() { return (read ? READ : 0) | (dismiss ? DISMISS : 0); }
        boolean read=true, dismiss=true;
        StatusBarNotification active,replaceBeforeCancel;
        int polls;
        @Override public StatusBarNotification[] getActiveNotifications(String[] keys) {
            polls++;
            if (polls==2 && replaceBeforeCancel!=null) active=replaceBeforeCancel;
            return active==null ? new StatusBarNotification[0] : new StatusBarNotification[]{active};
        }
        @Override public void onNotificationPosted(StatusBarNotification n){
            if(SmsEvents.match(this,n)) SmsEvents.apply(this,n,read,dismiss);
        }
        void deliver(StatusBarNotification n){active=n;onNotificationPosted(n);}
    }
    @Before public void clean() throws Exception {
        for(String name:new String[]{"messages","posted","claims"}){
            var field=SmsEvents.class.getDeclaredField(name);
            field.setAccessible(true);
            Object value=field.get(null);
            if(value instanceof Map)((Map<?,?>)value).clear();else ((java.util.Collection<?>)value).clear();
        }
        SmsNotificationActionsTest.SmsRole.defaultPackage=APP;
        Cancels.cancelled.clear();
    }
    StatusBarNotification notification(String text,long revision,boolean withAction){
        Notification notif=new Notification();
        notif.extras=new Bundle();
        notif.extras.putCharSequence(Notification.EXTRA_TITLE,SENDER);
        notif.extras.putCharSequence(Notification.EXTRA_TEXT,text);
        if(withAction){
            Context app=RuntimeEnvironment.getApplication();
            Intent intent=new Intent("test.MARK_READ").setPackage(app.getPackageName());
            PendingIntent pending=PendingIntent.getBroadcast(app,1,intent,PendingIntent.FLAG_IMMUTABLE);
            notif.actions=new Notification.Action[]{new Notification.Action.Builder(0,"既読にする",pending)
                    .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ).build()};
        }
        return new StatusBarNotification(APP,APP,1,null,1000,1000,notif,UserHandle.of(0),null,revision);
    }
    void sms(){SmsEvents.accepted(SENDER,SMS,"123456");}
    long sends(){return shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents().stream()
            .filter(i->"test.MARK_READ".equals(i.getAction())).count();}
    void advance(long ms){shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}

    @Test public void actionAddedBySmsAppOnSecondRevisionIsUsedBeforeDismiss(){
        Service s=new Service();sms();s.deliver(notification(SMS,100,false));
        assertEquals(0,sends());assertTrue(Cancels.cancelled.isEmpty());
        advance(500);s.deliver(notification(SMS,110,true));
        assertEquals(1,sends());assertEquals(1,Cancels.cancelled.size());
        advance(2000);assertEquals(1,sends());assertEquals(1,Cancels.cancelled.size());
    }
    @Test public void dismissStillRunsIfNoReadActionWasPublished(){
        Service s=new Service();sms();s.deliver(notification(SMS,100,false));
        advance(1400);assertTrue(Cancels.cancelled.isEmpty());
        advance(101);assertEquals(0,sends());assertEquals(1,Cancels.cancelled.size());
    }
    @Test public void staleCallbackCannotActOnNewerMessageWithSameKey(){
        Service s=new Service();sms();
        s.active=notification("明日の打ち合わせ",101,true);
        s.onNotificationPosted(notification(SMS,100,true));
        advance(2000);assertEquals(0,sends());assertTrue(Cancels.cancelled.isEmpty());
    }
    @Test public void replacementDuringMarkIsNotCancelled(){
        Service s=new Service();sms();s.replaceBeforeCancel=notification("新しいメッセージ",101,true);
        s.deliver(notification(SMS,100,true));
        assertEquals(1,sends());assertTrue(Cancels.cancelled.isEmpty());
    }
    @Test public void laterRevisionOfSameSmsDoesNotSendTwice(){
        Service s=new Service();sms();s.replaceBeforeCancel=notification(SMS,101,true);
        s.deliver(notification(SMS,100,true));
        assertEquals(1,sends());assertTrue(Cancels.cancelled.isEmpty());
        s.deliver(s.replaceBeforeCancel);
        assertEquals(1,sends());assertEquals(1,Cancels.cancelled.size());
    }
    @Test public void settingsMayChangeDuringGrace(){
        Service s=new Service();sms();s.deliver(notification(SMS,100,false));
        s.dismiss=false;s.read=false;advance(1600);
        assertEquals(0,sends());assertTrue(Cancels.cancelled.isEmpty());
    }
    @Test public void noDismissWhenReadOnlyAndLateActionIsUsable(){
        Service s=new Service();s.dismiss=false;sms();s.deliver(notification(SMS,100,false));
        advance(4000);assertEquals(0,sends());s.deliver(notification(SMS,110,true));
        assertEquals(1,sends());assertTrue(Cancels.cancelled.isEmpty());
    }
    @Test public void dismissalAloneIsImmediate(){
        Service s=new Service();s.read=false;sms();s.deliver(notification(SMS,100,false));
        assertEquals(0,sends());assertEquals(1,Cancels.cancelled.size());
    }
}
