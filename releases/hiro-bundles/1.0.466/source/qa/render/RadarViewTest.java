package app.hiro.yradar;

import android.app.Application;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.hardware.display.DisplayManager;
import android.os.CancellationSignal;
import android.os.PowerManager;
import android.view.Display;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RemoteViews;
import android.widget.TextView;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAppWidgetManager;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37}, application=Application.class, shadows=RadarViewTest.Host.class)
public class RadarViewTest {
    @Implements(AppWidgetManager.class)
    public static class Host extends ShadowAppWidgetManager {
        static final Map<Integer, RemoteViews> delivered = new HashMap<>();
        @Implementation protected void updateAppWidget(int id, RemoteViews views) { delivered.put(id,views); }
        @Implementation protected void updateAppWidget(int[] ids, RemoteViews views) {
            for (int id: ids) delivered.put(id,views);
        }
    }
    private Application app;
    private final RadarArea area = RadarArea.parse("35.71","139.91","市川市","");
    private final int[] ids = {19,27};
    private final CancellationSignal cancellation = new CancellationSignal();
    private final LocalDateTime observation = LocalDateTime.now(java.time.ZoneId.of("Asia/Tokyo")).withHour(16).withMinute(20);
    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        Host.delivered.clear();
        for(int id:ids) {
            AppWidgetProviderInfo info = new AppWidgetProviderInfo();
            info.provider = new ComponentName(app.getPackageName(),RadarWidgetProvider.class.getName());
            Shadows.shadowOf(AppWidgetManager.getInstance(app)).addBoundWidget(id,info);
        }
        Shadows.shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(true);
        Display display=app.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        Shadows.shadowOf(display).setState(Display.STATE_ON);
    }
    private int id(String name) { return app.getResources().getIdentifier("hiro_radar_"+name,"id",app.getPackageName()); }
    private View widget(int id) {
        RemoteViews delivered=Host.delivered.get(id);
        assertNotNull("No RemoteViews sent to "+id,delivered);
        return delivered.apply(app,new FrameLayout(app));
    }
    private void publish() {
        Bitmap bitmap=Bitmap.createBitmap(240,118,Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.rgb(20,45,85));
        RadarRenderer.publish(app,ids,bitmap,observation,area,cancellation);
    }
    @Test public void snapshotUsesNativeSeparateOverlayConfiguration() throws Exception {
        com.mapbox.maps.MapSnapshotOptions options = new com.mapbox.maps.MapSnapshotOptions();
        com.mapbox.maps.Snapshotter snapshot = (com.mapbox.maps.Snapshotter) RadarSource.createWidgetSnapshotter(app,options);
        assertFalse(snapshot.overlay.showAttributes);
        assertFalse(snapshot.overlay.showLogo);
    }

    @Test public void sourceGlyphAndMapOpenSeparateDestinations() {
        publish();
        View root = widget(ids[0]);
        TextView credit = root.findViewById(id("credit"));
        assertEquals("©", credit.getText().toString());
        assertEquals(View.VISIBLE, credit.getVisibility());
        assertNull(credit.getBackground());
        assertEquals("地図の出典を開く",credit.getContentDescription());
        assertTrue(credit.performClick());
        android.content.Intent source = Shadows.shadowOf(app).getNextStartedActivity();
        assertNotNull(source);
        assertEquals(android.content.Intent.ACTION_VIEW, source.getAction());
        assertEquals("https://map.yahoo.co.jp/promo/app/license/attribution.html",source.getDataString());
        assertTrue(root.performClick());
        android.content.Intent radar = Shadows.shadowOf(app).getNextStartedActivity();
        assertNotNull(radar);
        assertEquals(app.getPackageName(),radar.getPackage());
        assertEquals("yjweather://zoomradar",radar.getDataString());
    }

    @Test public void realLayoutReceivesEveryPlacementWithDataTime() {
        publish();
        for(int widgetId:ids) {
            View root=widget(widgetId);
            TextView time=root.findViewById(id("time"));
            assertEquals("16:20",time.getText().toString());
            assertEquals(View.VISIBLE,time.getVisibility());
            assertNotNull(((ImageView)root.findViewById(id("map"))).getDrawable());
            assertNotEquals(View.VISIBLE,root.findViewById(id("status")).getVisibility());
        }
    }
    @Test public void failedFetchKeepsMapAndItsActualObservationTime() {
        publish();
        RadarRenderer.failure(app,ids,cancellation);
        for(int widgetId:ids) {
            View root=widget(widgetId);
            assertTrue(((TextView)root.findViewById(id("time"))).getText().toString().contains("16:20"));
            assertNotNull(((ImageView)root.findViewById(id("map"))).getDrawable());
        }
    }
    @Test public void firstFailureDoesNotInventMapOrTimestamp() {
        RadarRenderer.failure(app,ids,cancellation);
        View root=widget(ids[0]);
        assertTrue(((TextView)root.findViewById(id("time"))).getText().length()==0
            || root.findViewById(id("time")).getVisibility()!=View.VISIBLE);
        assertEquals(View.VISIBLE,root.findViewById(id("status")).getVisibility());
    }
    @Test public void cachedFrameSurvivesOlderServerResponseAtSameLocation() {
        publish();
        Bitmap laterReply=Bitmap.createBitmap(240,118,Bitmap.Config.ARGB_8888);
        RadarRenderer.publish(app,ids,laterReply,observation.minusMinutes(5),area,cancellation);
        assertEquals("16:20",((TextView)widget(ids[0]).findViewById(id("time"))).getText().toString());
    }
    @Test public void staleObservationShowsItsDateAndTime() {
        Bitmap map=Bitmap.createBitmap(240,118,Bitmap.Config.ARGB_8888);
        RadarRenderer.publish(app,ids,map,observation.minusDays(1),area,cancellation);
        String time=((TextView)widget(ids[0]).findViewById(id("time"))).getText().toString();
        assertTrue(time.matches("\\d{1,2}/\\d{1,2} 16:20"));
    }
    @Test public void cacheEvictionAndFailureUpdateAnExistingHomeView() {
        publish();
        View existing=widget(ids[0]);
        assertTrue(new java.io.File(app.getCacheDir(),"hiro_radar_latest_v3").delete());
        RadarRenderer.failure(app,ids,cancellation);
        Host.delivered.get(ids[0]).reapply(app,existing);
        ImageView map=existing.findViewById(id("map"));
        assertNotEquals(View.VISIBLE,map.getVisibility());
        android.graphics.drawable.Drawable empty=map.getDrawable();
        assertTrue(empty==null || (empty instanceof android.graphics.drawable.BitmapDrawable
                && ((android.graphics.drawable.BitmapDrawable)empty).getBitmap()==null));
        assertEquals("",((TextView)existing.findViewById(id("time"))).getText().toString());
        assertEquals(View.VISIBLE,existing.findViewById(id("status")).getVisibility());
    }
    @Test public void canceledOrDarkCompletionCannotOverwriteHome() {
        Bitmap map=Bitmap.createBitmap(100,60,Bitmap.Config.ARGB_8888);
        CancellationSignal old=new CancellationSignal();
        old.cancel();
        assertThrows(android.os.OperationCanceledException.class,()->RadarRenderer.publish(app,ids,map,observation,area,old));
        Shadows.shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(false);
        assertThrows(android.os.OperationCanceledException.class,()->RadarRenderer.publish(app,ids,map,observation,area,cancellation));
        assertTrue(Host.delivered.isEmpty());
    }
    @Test public void sameCityMovePublishesNewCoordinatesEvenWhenWeatherResponseIsOlder() throws Exception {
        publish();
        RadarArea moved = RadarArea.parse("35.74","139.94","市川市","");
        Bitmap map=Bitmap.createBitmap(240,118,Bitmap.Config.ARGB_8888);
        RadarRenderer.publish(app,ids,map,observation.minusMinutes(5),moved,cancellation);
        assertEquals("16:15",((TextView)widget(ids[0]).findViewById(id("time"))).getText().toString());
        try (java.io.DataInputStream data=new java.io.DataInputStream(new java.io.FileInputStream(
                new java.io.File(app.getCacheDir(),"hiro_radar_latest_v3")))) {
            data.readUTF(); data.readUTF();
            assertEquals(moved.latitude,data.readDouble(),0);
            assertEquals(moved.longitude,data.readDouble(),0);
        }
    }
    @Test public void priorCleanCacheRemainsUsableAndCannotRejectAnUnknownCoordinate() throws Exception {
        Bitmap map=Bitmap.createBitmap(240,118,Bitmap.Config.ARGB_8888);
        java.io.File legacy=new java.io.File(app.getCacheDir(),"hiro_radar_latest_v2");
        try (java.io.DataOutputStream data=new java.io.DataOutputStream(new java.io.FileOutputStream(legacy))) {
            data.writeUTF(observation.toString()); data.writeUTF("市川市");
            assertTrue(map.compress(Bitmap.CompressFormat.PNG,100,data));
        }
        RadarRenderer.failure(app,ids,cancellation);
        assertEquals("16:20",((TextView)widget(ids[0]).findViewById(id("time"))).getText().toString());
        RadarRenderer.publish(app,ids,map,observation.minusMinutes(5),area,cancellation);
        assertEquals("16:15",((TextView)widget(ids[0]).findViewById(id("time"))).getText().toString());
        assertFalse(legacy.exists());
    }
}
