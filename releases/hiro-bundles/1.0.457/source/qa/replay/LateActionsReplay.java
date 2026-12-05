import android.app.Notification;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import java.time.Duration;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=37, manifest=Config.NONE, shadows=ActionReplay.SmsDefaults.class)
public class LateActionsReplay {
    private RemovedReplay fixture;
    @Before public void prepare() throws Exception {
        fixture=new RemovedReplay();fixture.accepted();
    }
    void advance(long ms){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
    private StatusBarNotification show(int id,long stamp,boolean action) {
        Notification.Builder n=new Notification.Builder(fixture.app,"sms")
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("1234").setContentText(RemovedReplay.SMS);
        if(action){
            PendingIntent tap=PendingIntent.getBroadcast(fixture.app,1201,new Intent("test.lifecycle.READ")
                .setPackage(fixture.app.getPackageName()),PendingIntent.FLAG_IMMUTABLE);
            n.addAction(new Notification.Action.Builder(0,"既読にする",tap)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ).build());
        }
        StatusBarNotification event=new StatusBarNotification("test.sms","test.sms",id,null,12121,0,
            n.build(),android.os.Process.myUserHandle(),null,stamp);
        Shadows.shadowOf(fixture.service).addActiveNotification(event);
        fixture.service.onNotificationPosted(event);
        return event;
    }
    @Test public void matchedNearWindowEndGetsTheExistingReadActionGrace(){
        advance(14800);
        StatusBarNotification old=show(40,100,false);assertEquals(0,fixture.reads());
        advance(1000);
        // Replace the framework's current record without a separate removal callback (normal update).
        fixture.service.cancelNotification(old.getKey());show(40,110,true);
        advance(1000);assertEquals(1,fixture.reads());
        assertEquals(0,fixture.service.getActiveNotifications().length);
    }
    @Test public void matchedNearWindowEndStillDismissesAfterWaitingForAction(){
        advance(14800);show(40,100,false);advance(1550);
        assertEquals(0,fixture.reads());
        assertEquals(0,fixture.service.getActiveNotifications().length);
    }
    @Test public void newUnmatchedNotificationAfterDeadlineCannotStartAClaim(){
        advance(15100);show(40,100,true);advance(1600);
        assertEquals(0,fixture.reads());
        assertEquals(1,fixture.service.getActiveNotifications().length);
    }
    @Test public void ignoredNotificationIdCannotConsumeAnotherAllowedNotification(){
        QueueReplay.ignoreOrigin=true;  // Fixture repository returns ignored for this callback.
        StatusBarNotification ignored=show(41,100,true);advance(5);
        assertEquals(0,fixture.reads());
        QueueReplay.ignoreOrigin=false;
        show(42,105,true);advance(5);
        assertEquals(1,fixture.reads());
        assertEquals(1,fixture.service.getActiveNotifications().length);
        assertEquals(ignored.getKey(),fixture.service.getActiveNotifications()[0].getKey());
    }
    @Test public void ignoredClaimCannotExtendOriginalWindowOrDispatchOldCode(){
        advance(14700);QueueReplay.ignoreOrigin=true;show(41,100,true);QueueReplay.ignoreOrigin=false;
        advance(500);show(42,120,true);advance(1600);
        assertEquals(0,fixture.reads());
        assertEquals(2,fixture.service.getActiveNotifications().length);
    }
}
