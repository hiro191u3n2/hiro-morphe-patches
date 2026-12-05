package app.hiro.copysms;

import android.app.Notification;
import android.os.Bundle;
import android.os.Looper;
import android.os.UserHandle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=37, manifest=Config.NONE, shadows={SmsNotificationActionsTest.SmsRole.class,SmsDisconnectBoundaryTest.Cancel.class})
public class SmsDisconnectBoundaryTest {
    static final String SMS="動作確認用の認証コードは654321です。",PHONE="09011112222", PKG="example.sms";
    @Implements(NotificationListenerService.class)
    public static class Cancel {
        static boolean disconnected;
        static int completed;
        @Implementation protected void cancelNotification(String key){
            if(disconnected)throw new IllegalStateException("test transport disconnected during cancel");
            completed++;
        }
    }
    static class Service extends NotificationListenerService implements SmsActionSettings {
        @Override public int smsActionFlags() { return DISMISS; }
        boolean disconnected;
        StatusBarNotification active;
        int reads;
        @Override public StatusBarNotification[] getActiveNotifications(String[] keys){
            reads++;
            if(disconnected)throw new IllegalStateException("test transport disconnected during active-key lookup");
            return new StatusBarNotification[]{active};
        }
        @Override public void onNotificationPosted(StatusBarNotification n){
            if(SmsEvents.match(this,n))SmsEvents.apply(this,n,false,true);
        }
        void post(int id,long revision){
            Notification n=new Notification();
            n.extras=new Bundle();n.extras.putCharSequence(Notification.EXTRA_TITLE,PHONE);
            n.extras.putCharSequence(Notification.EXTRA_TEXT,SMS);
            active=new StatusBarNotification(PKG,PKG,id,null,1000,0,n,UserHandle.of(0),null,revision);
            onNotificationPosted(active);
        }
    }
    @Before public void fresh()throws Exception {
        for(var f:SmsEvents.class.getDeclaredFields()) {
            f.setAccessible(true);
            if(Map.class.isAssignableFrom(f.getType())) ((Map<?,?>)f.get(null)).clear();
            if(java.util.Collection.class.isAssignableFrom(f.getType())) ((java.util.Collection<?>)f.get(null)).clear();
        }
        Cancel.completed=0;
        Cancel.disconnected=false;
        SmsNotificationActionsTest.SmsRole.defaultPackage=PKG;
    }
    @Test public void unavailableEarlierListenerCannotInterruptAnotherCurrentListener(){
        Service older=new Service(), connected=new Service();
        older.post(31,100);connected.post(32,105);
        older.disconnected=true;
        SmsEvents.accepted(PHONE,SMS,"654321");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1,older.reads);
        assertTrue(connected.reads>0);
        assertEquals(1,Cancel.completed);
    }
    @Test public void disconnectAtCancelCannotCrashOrCompleteTheAction(){
        Service service=new Service();
        SmsEvents.accepted(PHONE,SMS,"654321");
        Cancel.disconnected=true;service.post(31,100);
        assertEquals(0,Cancel.completed);
        Cancel.disconnected=false;service.post(31,110);
        assertEquals(1,Cancel.completed);
    }
}
