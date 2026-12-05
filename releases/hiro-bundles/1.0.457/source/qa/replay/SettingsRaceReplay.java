import android.app.Notification;
import android.content.Context;
import android.os.Looper;
import android.provider.Telephony;
import android.service.notification.StatusBarNotification;
import java.time.Duration;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=37,manifest=Config.NONE,shadows={SettingsRaceReplay.DefaultApp.class,SettingsRaceReplay.Lock.class})
public class SettingsRaceReplay {
    @Implements(Telephony.Sms.class)
    public static class DefaultApp {
        static String pkg="test.sms";
        static int lookups, trigger;
        static Runnable change;
        @Implementation protected static String getDefaultSmsPackage(Context ignored) {
            if (++lookups==trigger && change!=null) {
                Runnable once=change;change=null;once.run();
            }
            return pkg;
        }
    }
    @Implements(android.app.KeyguardManager.class)
    public static class Lock extends org.robolectric.shadows.ShadowKeyguardManager {
        static Runnable querying;
        @Implementation protected boolean isDeviceLocked() {
            if (querying!=null) {
                Runnable once=querying;querying=null;once.run();
            }
            return false;
        }
    }
    RemovedReplay fixture;
    Object settings, notifMode;
    @Before public void setup() throws Exception {
        Lock.querying=null;
        DefaultApp.pkg="test.sms";DefaultApp.lookups=0;DefaultApp.change=null;DefaultApp.trigger=-1;
        fixture=new RemovedReplay();fixture.accepted();
        String listener="io.github.jd1378.otphelper.NotificationListener";
        var f=QueueReplay.cl(listener).getDeclaredField("g");
        f.setAccessible(true);settings=f.get(fixture.service);
        notifMode=QueueReplay.cl("a7.t").getField("e").get(null);
        DefaultApp.lookups=0;
    }
    void set(String field,Object value) {
        try { QueueReplay.set(settings,"h7.a",field,value); }
        catch (Exception e) { throw new AssertionError(e); }
    }
    void onLookup(int n,Runnable callback) {
        DefaultApp.trigger=n;DefaultApp.change=callback;
    }
    void advance(int ms) { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }
    void both(boolean value){set("e",value);set("d",value);}
    void expectUntouched(){assertEquals("read operation sent",0,fixture.reads());assertEquals("source still present",1,fixture.service.getActiveNotifications().length);}
    @Test public void userTurnsBothActionsOffBeforeGraceExpires(){
        fixture.post(100,false);both(false);advance(1550);expectUntouched();
    }
    @Test public void userSwitchesToNotificationModeBeforeGraceExpires(){
        fixture.post(100,false);set("f",notifMode);advance(1550);expectUntouched();
    }
    @Test public void oldPublisherLosesDefaultRoleBeforeGraceExpires(){
        fixture.post(100,false);DefaultApp.pkg="replacement.sms";advance(1550);expectUntouched();
    }
    @Test public void defaultRoleIsRevokedDuringValidation(){
        onLookup(2,()->DefaultApp.pkg="replacement.sms");
        fixture.post(100,true);expectUntouched();
    }
    @Test public void modeChangesWhileMatcherLooksUpDefaultSmsApp(){
        onLookup(1,()->set("f",notifMode));
        fixture.post(100,true);expectUntouched();
    }
    @Test public void readAndDismissSwitchesChangeDuringFinalValidation(){
        onLookup(2,()->both(false));
        fixture.post(100,true);expectUntouched();
    }
    @Test public void disabledAtGraceThenEnabledForNewMessagesDoesNotReviveAnOldClaim(){
        StatusBarNotification old=fixture.post(100,false);both(false);advance(1600);expectUntouched();
        both(true);fixture.service.cancelNotification(old.getKey());fixture.post(200,true);
        expectUntouched();
    }
    @Test public void actionsDisabledWhileCheckingAuthenticatedButtonDoNotDispatch(){
        android.app.PendingIntent read=android.app.PendingIntent.getBroadcast(fixture.app,1201,
            new android.content.Intent("test.lifecycle.READ").setPackage(fixture.app.getPackageName()),
            android.app.PendingIntent.FLAG_IMMUTABLE);
        Notification.Action button=new Notification.Action.Builder(0,"既読にする",read)
            .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .setAuthenticationRequired(true).build();
        Notification notice=new Notification.Builder(fixture.app,"sms").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("1234").setContentText(RemovedReplay.SMS).addAction(button).build();
        StatusBarNotification record=new StatusBarNotification("test.sms","test.sms",74,null,12121,0,
            notice,android.os.Process.myUserHandle(),null,100L);
        Lock.querying=()->both(false);
        Shadows.shadowOf(fixture.service).addActiveNotification(record);
        fixture.service.onNotificationPosted(record);
        assertNull("Expected actual authentication eligibility check",Lock.querying);
        expectUntouched();
    }
    @Test public void receiveSmsRevokedAfterAcceptDoesNotAuthorizeActions(){
        Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication())
            .denyPermissions(android.Manifest.permission.RECEIVE_SMS);
        fixture.post(100,true);expectUntouched();
    }
    @Test public void dismissIsDisabledAfterReadBeforeFinalValidation(){
        onLookup(3,()->set("d",false));
        fixture.post(100,true);
        assertEquals(1,fixture.reads());assertEquals(1,fixture.service.getActiveNotifications().length);
    }
    @Test public void roleLostAfterSendingReadPreventsDismiss(){
        onLookup(3,()->DefaultApp.pkg="replacement.sms");
        fixture.post(100,true);
        assertEquals(1,fixture.reads());assertEquals(1,fixture.service.getActiveNotifications().length);
    }
}
