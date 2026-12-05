import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.CancellationException;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,manifest=Config.NONE)
public class WorkerSettingsReplay {
    private Object nextSettings, refreshContinuation;
    private boolean pauseRefresh, initialCopy = true;
    private int fetches;
    private String initialTarget;
    private boolean initialNotifications = true;
    private final HistoryReplay app = new HistoryReplay() {
        @Override Object settings(Object first,Object continuation) throws Exception {
            if (++fetches == 1) {
                QueueReplay.set(first,"a7.d0","isAutoCopyEnabled_",initialCopy);
                QueueReplay.set(first,"a7.d0","isPostNotifEnabled_",initialNotifications);
                setTarget(first,initialTarget);
                return first;
            }
            if (pauseRefresh) {
                refreshContinuation = continuation;
                return suspended();
            }
            return nextSettings;
        }
    };
    @Before public void setup() throws Exception {app.setUp();}
    @After public void clear(){app.clear();}

    private void waiting(boolean copyInitially) throws Exception {
        initialCopy = copyInitially;
        assertSame(HistoryReplay.suspended(),app.start(2,false));
        assertEquals(1,fetches);
        assertEquals(1,HistoryReplay.roomCalls);
    }
    private Object updated(boolean copy, boolean post, boolean sms, boolean sensitive) throws Exception {
        Object settings = QueueReplay.cl("a7.d0").getConstructor().newInstance();
        QueueReplay.set(settings,"a7.d0","isAutoCopyEnabled_",copy);
        QueueReplay.set(settings,"a7.d0","isPostNotifEnabled_",post);
        QueueReplay.set(settings,"a7.d0","modeOfOperation_",sms?1:0);
        QueueReplay.set(settings,"a7.d0","isCopyAsNotSensitiveEnabled_",!sensitive);
        return settings;
    }
    private Object complete(Object cont,Object result) throws Exception {
        return cont.getClass().getMethod("u",Object.class).invoke(cont,result);
    }
    @Test public void enablingCopyDuringSuspendedHistoryUsesNewSetting() throws Exception {
        waiting(false);
        nextSettings = updated(true,true,true,true);
        app.delivered(complete(HistoryReplay.continuation,41L),41L);
    }
    @Test public void disablingCopyDuringSuspendedHistoryHonorsNewSetting() throws Exception {
        waiting(true);
        nextSettings = updated(false,true,true,true);
        complete(HistoryReplay.continuation,41L);
        assertNull(app.pipeline.clipboard());
        assertEquals(41L,app.pipeline.manager.getActiveNotifications()[0].getNotification().extras.getLong("historyId"));
    }
    @Test public void switchingModeDuringSuspendedHistorySuppressesOldWork() throws Exception {
        waiting(true);
        nextSettings = updated(true,true,false,true);
        complete(HistoryReplay.continuation,41L);
        assertNull(app.pipeline.clipboard());
        assertEquals(0,app.pipeline.manager.getActiveNotifications().length);
    }
    @Test public void settingsCanSuspendAgainWithoutDuplicatingHistory() throws Exception {
        waiting(false);
        pauseRefresh=true;
        assertSame(HistoryReplay.suspended(),complete(HistoryReplay.continuation,53L));
        assertNull(app.pipeline.clipboard());
        assertEquals(0,app.pipeline.manager.getActiveNotifications().length);
        app.delivered(complete(refreshContinuation,updated(true,true,true,true)),53L);
        assertEquals(2,fetches);
        assertEquals(1,HistoryReplay.roomCalls);
    }
    @Test public void cancelledRefreshCannotProduceUserFacingEffects() throws Exception {
        waiting(true);
        pauseRefresh=true;
        assertSame(HistoryReplay.suspended(),complete(HistoryReplay.continuation,61L));
        Object failure = QueueReplay.cl("s7.j").getConstructor(Throwable.class).newInstance(new CancellationException());
        try {
            complete(refreshContinuation,failure);
            fail("Expected cancellation");
        } catch (InvocationTargetException error) {assertTrue(error.getCause() instanceof CancellationException);}
        assertNull(app.pipeline.clipboard());
        assertEquals(0,app.pipeline.manager.getActiveNotifications().length);
        assertEquals(1,HistoryReplay.roomCalls);
    }
    private void setTarget(Object settings,String target) throws Exception {
        QueueReplay.set(settings,"a7.d0","isBroadcastCodeEnabled_",target!=null);
        QueueReplay.set(settings,"a7.d0","broadcastTargetPackageName_",target==null?"":target);
    }
    private void checkRouting(String before,String after,boolean allow) throws Exception {
        initialTarget=before;
        waiting(true);
        nextSettings=updated(true,false,true,false);
        setTarget(nextSettings,after);
        complete(HistoryReplay.continuation,17L);
        assertEquals("123456",app.pipeline.clipboard());
        var clip=app.pipeline.context.getSystemService(android.content.ClipboardManager.class).getPrimaryClip();
        assertTrue(clip.getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE"));
        var broadcasts=org.robolectric.Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication())
                .getBroadcastIntents().stream().filter(i -> i.hasExtra("code")).toList();
        assertEquals(allow?1:0,broadcasts.size());
        if(allow)assertEquals(before,broadcasts.get(0).getPackage());
    }
    @Test public void newlyEnabledBroadcastCannotExportAnEarlierSms() throws Exception {
        checkRouting(null,"test.old",false);
    }
    @Test public void changedBroadcastDestinationCannotReceiveAnEarlierSms() throws Exception {
        checkRouting("test.old","test.new",false);
    }
    @Test public void disabledBroadcastStopsAnEarlierQueuedSend() throws Exception {
        checkRouting("test.old",null,false);
    }
    @Test public void sameEnabledDestinationKeepsItsOriginalBehavior() throws Exception {
        checkRouting("test.old","test.old",true);
    }
    @Test public void newlyEnabledNotificationCannotRevealAnEarlierSms() throws Exception {
        initialNotifications=false;
        waiting(true);
        nextSettings=updated(true,true,true,true);
        complete(HistoryReplay.continuation,43L);
        assertEquals("123456",app.pipeline.clipboard());
        assertEquals(0,app.pipeline.manager.getActiveNotifications().length);
    }
}
