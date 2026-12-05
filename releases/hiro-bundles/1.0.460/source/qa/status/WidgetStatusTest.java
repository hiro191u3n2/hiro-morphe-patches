import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.Menu;
import android.view.View;
import android.widget.PopupMenu;
import android.widget.RemoteViews;
import java.time.Instant;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowAppWidgetManager;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},application=Application.class,shadows=WidgetStatusTest.Manager.class)
public class WidgetStatusTest {
    static final String LIVE="jp.co.yahoo.android.weather.feature.widget.LiveWidgetReceiver";
    static final String OTHER="jp.co.yahoo.android.weather.feature.widget.ForecastWidgetReceiver";
    static final long SAMPLE=Instant.parse("2026-12-05T17:10:00Z").toEpochMilli();
    Context context;
    @Implements(AppWidgetManager.class)
    public static class Manager extends ShadowAppWidgetManager {
        static int last;
        static boolean fail;
        @Implementation protected void updateAppWidget(int id, RemoteViews views) {
            if (fail) throw new IllegalArgumentException("host rejected views");
            last=id;
        }
    }

    @Before public void reset() {
        context=RuntimeEnvironment.getApplication();
        HiroWidgetStatus.retain(context,new int[0]);
        Manager.fail=false; Manager.last=0; HiroLiveSchedule.screen=true;
    }
    void bind(int id,String type) {
        AppWidgetProviderInfo info=new AppWidgetProviderInfo();
        info.provider=new ComponentName(context.getPackageName(),type);
        Shadows.shadowOf(AppWidgetManager.getInstance(context)).addBoundWidget(id,info);
    }
    @Test public void settingsMenuAddsOnceKeepsOriginalItemsAndCopiesOnlyThisPlacement() {
        bind(41,LIVE); bind(88,OTHER);
        Activity activity=Robolectric.buildActivity(Activity.class).setup().get();
        Menu menu=new PopupMenu(activity,new View(activity)).getMenu();
        menu.add(Menu.NONE,9,Menu.NONE,"既存項目");
        Intent intent=new Intent();
        activity.setIntent(intent);
        assertFalse(HiroWidgetStatus.menu(activity,menu,false));
        assertTrue(HiroWidgetStatus.menu(activity,menu,true));
        intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,88);
        assertFalse(HiroWidgetStatus.menu(activity,menu,false)); assertEquals(1,menu.size());
        HiroWidgetStatus.observed(context,41,SAMPLE,"観測値あり");
        HiroWidgetStatus.observed(context,88,SAMPLE+600_000,"別の地点");
        intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,41);
        assertTrue(HiroWidgetStatus.menu(activity,menu,false));
        assertTrue(HiroWidgetStatus.menu(activity,menu,true));
        assertEquals(2,menu.size()); assertEquals("既存項目",menu.getItem(0).getTitle());
        assertEquals("更新状況",menu.getItem(1).getTitle());
        assertTrue(menu.performIdentifierAction(menu.getItem(1).getItemId(),0));
        AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(dialog.isShowing());
        String details=Shadows.shadowOf(dialog).getMessage().toString();
        assertTrue(details,details.contains("12/6 2:10:00")); assertFalse(details,details.contains("別の地点"));
        ClipboardManager clipboard=activity.getSystemService(ClipboardManager.class);
        assertFalse(clipboard.hasPrimaryClip());
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(details,clipboard.getPrimaryClip().getItemAt(0).getText());
    }

    @Test public void recordsMilestonesAndOnlySuccessfulLiveHostSends() {
        bind(41,LIVE);bind(60,LIVE);
        HiroWidgetStatus.due(context,new int[]{41,60}); HiroWidgetStatus.started(context,new int[]{41});
        long now=System.currentTimeMillis(), slot=now-now%600_000;
        HiroWidgetDelivery.response(context,new sh(slot),new ny(41));
        assertTrue(HiroWidgetStatus.report(context,41).contains("最新の10分枠の観測値"));
        HiroWidgetDelivery.response(context,new sh(slot-600_000),new ny(41));
        assertTrue(HiroWidgetStatus.report(context,41).contains("前の10分枠以前の観測値"));
        HiroWidgetDelivery.response(context,new sh(SAMPLE),new ny(41));
        HiroWidgetDelivery.response(context,new yx9(new java.io.IOException()),new ny(60));
        assertTrue(HiroWidgetStatus.report(context,41).contains("12/6 2:10:00"));
        assertTrue(HiroWidgetStatus.report(context,60).contains("取得エラー"));
        assertTrue(HiroWidgetStatus.report(context,60).contains("応答内の観測時刻　記録なし"));
        assertTrue(HiroWidgetStatus.report(context,60).contains("更新処理の開始　記録なし"));
        HiroWidgetDelivery.response(context,sh.i,new ny(60)); assertTrue(HiroWidgetStatus.report(context,60).contains("観測値なし"));
        HiroWidgetDelivery.response(context,new sh(System.currentTimeMillis()+600_000),new ny(60));
        assertTrue(HiroWidgetStatus.report(context,60).contains("未来の観測時刻"));
        AppWidgetManager manager=AppWidgetManager.getInstance(context);
        xy session=new xy();session.e=new z75(){};
        RemoteViews views=new RemoteViews("android",android.R.layout.simple_list_item_1);
        HiroWidgetDelivery.send(manager,60,views,context,session);
        assertEquals(60,Manager.last); assertTrue(HiroWidgetStatus.report(context,60).contains("ホームへの表示送信　記録なし"));
        session.e=new t66();Manager.fail=true;
        assertThrows(IllegalArgumentException.class,()->HiroWidgetDelivery.send(manager,41,views,context,session));
        assertTrue(HiroWidgetStatus.report(context,41).contains("ホームへの表示送信　記録なし"));
        Manager.fail=false;HiroWidgetDelivery.send(manager,41,views,context,session);
        assertEquals(41,Manager.last);assertFalse(HiroWidgetStatus.report(context,41).contains("ホームへの表示送信　記録なし"));
        HiroWidgetStatus.retain(context,new int[]{41});
        assertTrue(HiroWidgetStatus.report(context,60).contains("定期更新の要求　記録なし"));
        assertTrue(HiroWidgetStatus.report(context,41).contains("12/6 2:10:00"));
    }

    @Test public void unavailableDiagnosticStoragePreservesNativeDeliveryAndScreenOffKeepsStartEmpty() {
        HiroLiveSchedule.screen=false;
        HiroWidgetStatus.started(context,new int[]{41});
        assertTrue(HiroWidgetStatus.report(context,41).contains("更新処理の開始　記録なし"));
        HiroLiveSchedule.screen=true;
        Context broken=new android.content.ContextWrapper(context){
            @Override public Context createDeviceProtectedStorageContext() { throw new IllegalStateException("storage unavailable"); }
        };
        HiroWidgetStatus.retain(broken,new int[]{41});
        HiroWidgetStatus.due(broken,new int[]{41}); HiroWidgetStatus.started(broken,new int[]{41});
        HiroWidgetDelivery.response(broken,new sh(SAMPLE),new ny(41));
        xy session=new xy();session.e=new t66();
        HiroWidgetDelivery.send(AppWidgetManager.getInstance(context),41,
                new RemoteViews("android",android.R.layout.simple_list_item_1),broken,session);
        assertEquals(41,Manager.last);
        assertTrue(HiroWidgetStatus.report(broken,41).contains("読み取れません"));
    }

    @Test public void prioritizesOnlyInteractiveLiveHostSessionsWithQuotaFallback() {
        for(int mask=0;mask<16;mask++) {
            boolean host=(mask&1)!=0,live=(mask&2)!=0,on=(mask&4)!=0,fallback=(mask&8)!=0;
            xy session=new xy();session.i=host;session.e=live?new t66():new z75(){};
            HiroLiveSchedule.screen=on;
            ma6 request=new py7(Object.class);a9d spec=(a9d)request.b;spec.r=fallback?c18.a:c18.b;
            HiroLiveRenderWork.prepare(request,session,context);
            assertEquals("mask="+mask,host&&live&&on&&fallback,spec.q);
        }
    }
}
abstract class z75 {}
class t66 extends z75 {}
