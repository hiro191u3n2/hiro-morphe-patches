package app.hiro.copysms;

import android.app.Notification;
import android.os.Bundle;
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

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37, manifest=Config.NONE, shadows={SmsNotificationActionsTest.SmsRole.class,SmsRevisionTest.Cancels.class})
public class SmsCollisionTest {
    static final String APP="example.sms", FROM="09012345678", CODE="300001";
    static final String LOGIN="スマホへのログイン認証コードは300001です。";
    static final String PAY="カード決済の認証コードは300001です。";
    static class Service extends NotificationListenerService implements SmsActionSettings {
        @Override public int smsActionFlags() { return DISMISS; }
        StatusBarNotification active;
        int matched;
        @Override public StatusBarNotification[] getActiveNotifications(String[] keys){
            return active==null?new StatusBarNotification[0]:new StatusBarNotification[]{active};
        }
        void post(int id,long version,String text) {
            Notification n=new Notification();n.extras=new Bundle();
            n.extras.putCharSequence(Notification.EXTRA_TITLE,FROM);
            n.extras.putCharSequence(Notification.EXTRA_TEXT,text);
            active=new StatusBarNotification(APP,APP,id,null,1000,0,n,UserHandle.of(0),null,version);
            if (SmsEvents.match(this,active)) {
                matched++;
                SmsEvents.apply(this,active,false,true);
            }
        }
    }
    @Before public void fresh()throws Exception {
        for(String n:new String[]{"messages","posted","claims","handled"}) {
            java.lang.reflect.Field f;
            try {f=SmsEvents.class.getDeclaredField(n);} catch(NoSuchFieldException stock){continue;}
            f.setAccessible(true);Object v=f.get(null);if(v instanceof Map)((Map<?,?>)v).clear();else ((java.util.Collection<?>)v).clear();
        }
        SmsRevisionTest.Cancels.cancelled.clear();
        SmsNotificationActionsTest.SmsRole.defaultPackage=APP;
    }
    static void receive(String body){SmsEvents.accepted(FROM,body,CODE);}
    @Test public void differentMessagesFromSameSenderSharingDigitsRemainSeparate(){
        Service s=new Service();receive(LOGIN);receive(PAY);
        s.post(1,100,LOGIN);s.post(1,101,PAY);
        assertEquals(2,s.matched); assertEquals(2,SmsRevisionTest.Cancels.cancelled.size());
    }
    @Test public void orderNumberFromSameSenderCannotConsumeLoginCode(){
        Service s=new Service();receive(LOGIN);
        s.post(1,100,"発送番号は300001です。");
        assertEquals(0,s.matched);s.post(2,101,LOGIN);assertEquals(1,s.matched);
    }
    @Test public void twoIdenticalArrivalsEachConsumeOneDistinctRevision(){
        Service s=new Service();receive(LOGIN);receive(LOGIN);
        s.post(1,100,LOGIN);s.post(1,100,LOGIN);
        assertEquals(1,s.matched);s.post(2,101,LOGIN);assertEquals(2,s.matched);
    }
    @Test public void aNewIdenticalSmsCannotBeConsumedByThePreviousCallback(){
        Service s=new Service();receive(LOGIN);s.post(1,100,LOGIN);assertEquals(1,s.matched);
        receive(LOGIN);s.post(1,100,LOGIN);assertEquals(1,s.matched);
        s.post(1,101,LOGIN);assertEquals(2,s.matched);
    }
    @Test public void codeOnlyPreviewDoesNotGuessBetweenDifferentPendingBodies(){
        Service s=new Service();receive(LOGIN);receive(PAY);s.post(1,100,CODE);
        assertEquals(0,s.matched);s.post(1,101,PAY);assertEquals(1,s.matched);
    }
    @Test public void sameMillisecondDifferentBodyAtSameKeyRemainsUsable(){
        Service s=new Service();receive(LOGIN);s.post(1,100,LOGIN);
        receive(PAY);s.post(1,100,PAY);assertEquals(2,s.matched);
    }

    @Test public void delayedOlderCallbackCannotConsumeTheNextSmsAfterTwoOtherUpdates(){
        Service s=new Service();receive(LOGIN);s.post(1,100,LOGIN);
        receive(PAY);s.post(1,101,PAY);assertEquals(2,s.matched);
        receive(LOGIN);s.post(1,100,LOGIN);assertEquals(2,s.matched);
        s.post(2,102,LOGIN);assertEquals(3,s.matched);
    }
}
