package app.zipper.knot;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.os.Bundle;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35,manifest=Config.NONE)
public class GestureTest {
    private Context app;
    @Before public void reset() {
        app=RuntimeEnvironment.getApplication();
        yj7.n.a.clear(); yj7.n.c.state=null; fl7.e.switchBeforeSend=false;
        Main.options.find(CallShortcut.KEY).enabled=true;
    }
    private Intent bind() {
        ActivityController<CallShortcutActivity> ctrl=Robolectric.buildActivity(CallShortcutActivity.class,new Intent(Intent.ACTION_CREATE_SHORTCUT));
        CallShortcutActivity a=ctrl.get();
        shadowOf(a).setCallingPackage("com.samsung.android.sidegesturepad");
        // Real LINE has an application icon in its manifest.
        app.getApplicationInfo().icon=android.R.drawable.ic_menu_call;
        ctrl.setup();
        AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        shadowOf(dialog).clickOnItem(0);
        assertEquals(Activity.RESULT_OK,shadowOf(a).getResultCode());
        Intent result=shadowOf(a).getResultIntent();
        assertNotNull(result.getStringExtra(Intent.EXTRA_SHORTCUT_NAME));
        Intent run=result.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT);
        assertEquals(CallShortcut.RUNNER,run.getComponent().getClassName());
        assertTrue((run.getFlags()&Intent.FLAG_ACTIVITY_MULTIPLE_TASK)!=0);
        return run;
    }
    private void invoke(Intent i) {
        CallShortcutActivity a=Robolectric.buildActivity(CallShortcutActivity.class,i).create().get();
        assertTrue(a.isFinishing());
        assertNull(shadowOf(a).getNextStartedActivity());
    }
    private void connected(String id) {yj7.n.c.state=new mi7.c.a(id);yj7.n.a.put(id,new yj7.c(id));}
    private long count() {return shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents().stream().filter(i->"test.hangup".equals(i.getAction())).count();}
    @Test public void assignedGestureEndsOnlyItsConnectedSessionAndDebounces() {
        Intent i=bind(); connected("chosen"); yj7.n.a.put("other",new yj7.c("other"));
        invoke(i);invoke(i);assertEquals(1,count());
        assertTrue(shadowOf(RuntimeEnvironment.getApplication()).getBroadcastIntents().stream().anyMatch(b->"chosen".equals(b.getStringExtra("id"))));
    }
    @Test public void rejectedWhenIdleConnectingMismatchedOrReplaced(){
        Intent i=bind();invoke(i); yj7.n.c.state=new Object();invoke(i);
        yj7.n.c.state=new mi7.c.a("stale");yj7.n.a.put("new",new yj7.c("new"));invoke(i);
        connected("race");fl7.e.switchBeforeSend=true;invoke(i);assertEquals(0,count());
    }
    @Test public void ignoresForgedCredentialsAndDisabledToggle(){
        Intent i=bind();connected("auth");
        invoke(new Intent(i).putExtra(CallShortcutActivity.TOKEN,"wrong"));assertEquals(0,count());
        Main.options.find(CallShortcut.KEY).enabled=false;invoke(i);assertEquals(0,count());
    }
    @Test public void regularLineShortcutStillOpensItsOriginalPicker(){
        Intent i=new Intent(Intent.ACTION_CREATE_SHORTCUT);
        ActivityController<CallShortcutActivity> c=Robolectric.buildActivity(CallShortcutActivity.class,i);
        CallShortcutActivity a=c.create().get();
        Intent pick=shadowOf(a).getNextStartedActivityForResult().intent;
        assertEquals(CallShortcut.CREATOR,pick.getComponent().getClassName());assertTrue(pick.getBooleanExtra(CallShortcut.STOCK,false));
    }
}
