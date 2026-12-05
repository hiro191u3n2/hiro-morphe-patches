import android.app.Activity;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=37, manifest=Config.NONE, shadows={GrantReplay.Approval.class, GrantReplay.Binding.class})
public class GrantReplay {
    @Implements(NotificationManager.class)
    public static class Approval {
        static boolean granted, queryDenied;
        @Implementation protected boolean isNotificationListenerAccessGranted(ComponentName name) {
            if (queryDenied) throw new SecurityException("fixture: approval query denied");
            return granted;
        }
    }
    @Implements(NotificationListenerService.class)
    public static class Binding {
        static int attempts;
        static boolean denied;
        @Implementation protected static void requestRebind(ComponentName name) {
            attempts++;
            if (denied) throw new SecurityException("fixture: rebind is restricted");
        }
    }
    public static class Screen extends Activity {
        final List<String> pages = new ArrayList<>();
        boolean missingDetail, restricted;
        @Override public boolean hasWindowFocus() { return true; }
        @Override public void startActivity(Intent intent) {
            pages.add(intent.getAction());
            if (missingDetail && Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS.equals(intent.getAction()))
                throw new ActivityNotFoundException("fixture: missing detail page");
            if (restricted) throw new SecurityException("fixture: settings restricted");
        }
    }
    private Screen screen;
    private Object model;
    @Before public void setup() throws Exception {
        Binding.attempts=0; Binding.denied=false; Approval.granted=false; Approval.queryDenied=false;
        screen=Robolectric.buildActivity(Screen.class).setup().get();
        QueueReplay.cl("app.hiro.copysms.ListenerLifecycle").getMethod("onScreenStart", Activity.class).invoke(null, screen);
        Object cfg=QueueReplay.cl("a7.d0").getConstructor().newInstance();
        Object repository=proxy("j7.e",(p,method,args)->{
            String field = switch(method.getName()) {
                case "o" -> "isAutoMarkAsReadEnabled_";
                case "j" -> "isAutoDismissEnabled_";
                default -> throw new UnsupportedOperationException(method.getName());
            };
            QueueReplay.set(cfg, "a7.d0", field, args[0]);
            return QueueReplay.cl("s7.o").getField("a").get(null);
        });
        Object state=QueueReplay.allocate("y8.p0");
        QueueReplay.set(state,"y8.p0","d",proxy("y8.d1",(p,m,args)->cfg));
        model=QueueReplay.allocate("m7.i2");
        QueueReplay.set(model,"m7.i2","b",repository);
        QueueReplay.set(model,"m7.i2","c",state);
    }
    private static Object proxy(String type,java.lang.reflect.InvocationHandler handler) throws Exception {
        Class<?> cls=QueueReplay.cl(type);
        return Proxy.newProxyInstance(cls.getClassLoader(),new Class<?>[]{cls},handler);
    }
    private void toggle(boolean markRead) throws Exception {
        Class<?> coroutine=QueueReplay.cl("m7.f2");
        Object click=coroutine.getConstructor(QueueReplay.cl("m7.i2"),QueueReplay.cl("w7.c"),Integer.TYPE)
            .newInstance(model,null,markRead?1:0);
        coroutine.getMethod("u",Object.class).invoke(click,QueueReplay.cl("s7.o").getField("a").get(null));
    }
    private void drain() { Shadows.shadowOf(Looper.getMainLooper()).idle(); }
    @Test public void switchingReadOffBeforeDispatchDoesNotLaunchSettings() throws Exception {
        toggle(true);toggle(true);drain();
        assertTrue(screen.pages.isEmpty());
    }
    @Test public void switchingDismissOffStillLeavesReadRequestPending() throws Exception {
        toggle(true);toggle(false);toggle(false);drain();
        assertEquals(List.of(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS),screen.pages);
    }
    @Test public void restrictedDetailDoesNotCrashOrRetryViaAnotherScreen() throws Exception {
        screen.restricted=true;toggle(false);drain();
        assertEquals(List.of(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS),screen.pages);
        assertEquals(0,Binding.attempts);
    }
    @Test public void restrictedListFallbackDoesNotCrash() throws Exception {
        screen.missingDetail=true;screen.restricted=true;toggle(false);drain();
        assertEquals(List.of(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS,Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),screen.pages);
    }
    @Test public void inaccessibleApprovalDoesNotCrashOrLaunchSettings() throws Exception {
        Approval.queryDenied=true;toggle(true);drain();
        assertEquals(0,Binding.attempts);assertTrue(screen.pages.isEmpty());
    }
    @Test public void rejectionByTheGrantedServiceDoesNotCrashTheUi() throws Exception {
        Approval.granted=true; Binding.denied=true;toggle(true);drain();
        assertEquals(1,Binding.attempts);assertTrue(screen.pages.isEmpty());
    }
}
