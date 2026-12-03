package app.zipper.knot;
import android.app.Activity;
import android.app.Application;
import android.content.*;
import android.content.pm.*;
import android.os.Looper;
import android.view.View;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35,manifest=Config.NONE)
public class RegistrationTest {
    private Application app;
    private ShortcutManager mgr;
    private static final String id = "knot_end_line_call";
    private ShortcutInfo published() {
        for (ShortcutInfo s : mgr.getDynamicShortcuts()) if (id.equals(s.getId())) return s;
        return null;
    }
    @Before public void setup() {
        app=RuntimeEnvironment.getApplication();
        app.getApplicationInfo().icon=android.R.drawable.ic_menu_call;
        SettingsStore.context=app;
        Main.options.find(CallShortcut.KEY).enabled=true;
        mgr=app.getSystemService(ShortcutManager.class);
        shadowOf(mgr).setMaxShortcutCountPerActivity(4);
        shadowOf(mgr).setIsRequestPinShortcutSupported(true);
    }
    private void tick() {ShadowLooper.idleMainLooper(500,TimeUnit.MILLISECONDS);}
    @Test public void appearsAtLineStartupWithoutLaunchingAShortcutPicker() {
        CallShortcut.install(new LoadParam(getClass().getClassLoader(),app.getPackageName(),app.getPackageName()));
        tick();
        ShortcutInfo s=published();assertNotNull(s);
        assertEquals("LINE通話を終了",s.getShortLabel());
        assertTrue(ShortcutRegistration.authorized(app,s.getIntent()));
        ShortcutRegistration.publish(app,true);
        assertEquals(1,mgr.getDynamicShortcuts().size());
    }
    @Test public void optionChangesOnlyItsOwnShortcut() {
        ShortcutInfo stock=new ShortcutInfo.Builder(app,"qr").setShortLabel("QR").setIntent(new Intent(Intent.ACTION_VIEW)).build();
        mgr.addDynamicShortcuts(Collections.singletonList(stock));
        ShortcutRegistration.publish(app,true);
        assertNotNull(published());
        Main.options.find(CallShortcut.KEY).enabled=false;CallShortcut.optionChanged(CallShortcut.KEY);tick();
        assertNull(published());assertEquals("qr",mgr.getDynamicShortcuts().get(0).getId());
        Main.options.find(CallShortcut.KEY).enabled=true;CallShortcut.optionChanged(CallShortcut.KEY);tick();
        assertNotNull(published());assertEquals(2,mgr.getDynamicShortcuts().size());
    }
    @Test public void manualPinWorksEvenWhenAllShortcutSlotsAreUsed() {
        shadowOf(mgr).setMaxShortcutCountPerActivity(1);
        ShortcutInfo stock=new ShortcutInfo.Builder(app,"stock").setShortLabel("stock").setIntent(new Intent(Intent.ACTION_VIEW)).build();
        mgr.addDynamicShortcuts(Collections.singletonList(stock));
        ShortcutRegistration.publish(app,true);assertNull(published());
        List<KnotConfig.Item> items=new ArrayList<>();CallShortcut.register(items);
        View.OnClickListener pin=CallShortcut.pinAction(items.get(1));assertNotNull(pin);
        assertNull(CallShortcut.pinAction(items.get(0)));
        pin.onClick(new View(app));
        assertEquals(1,mgr.getPinnedShortcuts().size());assertEquals(id,mgr.getPinnedShortcuts().get(0).getId());
        assertTrue(ShortcutRegistration.authorized(app,mgr.getPinnedShortcuts().get(0).getIntent()));
        assertEquals("stock",mgr.getDynamicShortcuts().get(0).getId());
    }
    @Test public void disabledFeatureNeverRequestsPin() {
        Main.options.find(CallShortcut.KEY).enabled=false;
        ShortcutRegistration.requestPin(app);assertTrue(mgr.getPinnedShortcuts().isEmpty());
    }
    @Test public void stockNoDisplayRunnerWorksWhenNoActivityReplacementTakesPlace(){
        ShortcutRegistration.start();tick();
        yj7.n.a.clear(); yj7.n.c.state=new mi7.c.a("running");yj7.n.a.put("running",new yj7.c("running"));
        Intent i=published().getIntent();
        Robolectric.buildActivity(androidx.core.google.shortcuts.TrampolineActivity.class,i).create();
        assertTrue(shadowOf(app).getBroadcastIntents().stream().anyMatch(b->"test.hangup".equals(b.getAction()) && "running".equals(b.getStringExtra("id"))));
    }
}
