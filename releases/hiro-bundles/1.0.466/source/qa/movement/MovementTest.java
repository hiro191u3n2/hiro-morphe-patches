package app.hiro.yradar;

import android.app.Application;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.graphics.drawable.BitmapDrawable;
import android.hardware.display.DisplayManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.CancellationSignal;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Display;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RemoteViews;
import android.widget.TextView;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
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
import org.robolectric.shadows.ShadowSystemClock;
import static org.junit.Assert.*;

/** Exercises the normal Renderer.update entry point with changing native location and weather replies. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},application=MovementTest.App.class,shadows=MovementTest.Host.class)
public class MovementTest {
    public static class App extends Application { public SavedRecordProvider w=new SavedRecordProvider(); }
    public static class SavedRecordProvider { public HomeRecord get() { return new HomeRecord(); } }
    public static class HomeRecord { public String a="current"; public HomeRecord b() { return this; } }
    public static class Updater { public Resolver e=new Resolver(); }
    public static class Resolver {
        public Provider c=new Provider();
        public CachedArea cached=new CachedArea();
        public boolean geocoderFailed;
        public CachedArea m() throws IOException {
            if(geocoderFailed) throw new IOException("municipality unavailable");
            return cached;
        }
    }
    public static class Provider { public Locator locator=new Locator(); public Locator get() { return locator; } }
    public static class Locator {
        public Geolocation a=new Geolocation();
        public FreshArea a() throws IOException {
            Fix fix=a.b.c();
            return fix==null ? null : new FreshArea(fix);
        }
    }
    public static class FreshArea {
        public String a,b,d="市川市";
        FreshArea(Fix fix) { a=Double.toString(fix.a.a);b=Double.toString(fix.a.b); }
    }
    public static class Geolocation { public RawApi b=new RawApi(); }
    public static class RawApi {
        public Fix fix;
        public boolean failed;
        public Fix c() throws IOException { if(failed) throw new IOException("location unavailable"); return fix; }
    }
    public static class Fix {
        public Coordinates a;
        public long c;
        Fix(double lat,double lon,long stamp) { a=new Coordinates(lat,lon); c=stamp; }
    }
    public static class Coordinates { public double a,b; Coordinates(double lat,double lon) { a=lat; b=lon; } }
    public static class CachedArea { public String e="35.71",f="139.91",d="市川市",c="現在地"; }
    @Implements(AppWidgetManager.class)
    public static class Host extends ShadowAppWidgetManager {
        static final Map<Integer,RemoteViews> delivered=new HashMap<>();
        @Implementation protected void updateAppWidget(int id,RemoteViews views) { delivered.put(id,views); }
        @Implementation protected void updateAppWidget(int[] ids,RemoteViews views) { for(int id:ids) delivered.put(id,views); }
    }
    private App app;
    private Updater updater;
    private LocalDateTime time;
    private static final int WIDGET=64;

    @Before public void setup() {
        app=(App)RuntimeEnvironment.getApplication();
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION);
        updater=new Updater();
        RadarSource.currentUpdater=updater;
        RadarSource.snapshots.clear();
        Host.delivered.clear();
        time=LocalDateTime.now(ZoneId.of("Asia/Tokyo")).withHour(16).withMinute(20).withSecond(0).withNano(0);
        RadarSource.observation=time;
        Shadows.shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(true);
        Display display=app.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        Shadows.shadowOf(display).setState(Display.STATE_ON);
        AppWidgetProviderInfo info=new AppWidgetProviderInfo();
        info.provider=new ComponentName(app.getPackageName(),RadarWidgetProvider.class.getName());
        Shadows.shadowOf(AppWidgetManager.getInstance(app)).addBoundWidget(WIDGET,info);
    }
    private RawApi raw() { return updater.e.c.locator.a.b; }
    private void raw(double lat,double lon) { raw().fix=new Fix(lat,lon,System.currentTimeMillis()); }
    private void tick() { ShadowSystemClock.advanceBy(Duration.ofMinutes(5)); RadarSource.observation=RadarSource.observation.plusMinutes(5); }
    private void update() throws Exception { RadarRenderer.update(app,new int[]{WIDGET},new CancellationSignal()); }
    private void device(double lat,double lon,long ageMillis) {
        Location fix=new Location(LocationManager.GPS_PROVIDER);
        fix.setLatitude(lat);fix.setLongitude(lon);fix.setAccuracy(10);
        fix.setTime(System.currentTimeMillis()-ageMillis);
        fix.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos()-ageMillis*1_000_000L);
        Shadows.shadowOf(app.getSystemService(LocationManager.class)).setLastKnownLocation(LocationManager.GPS_PROVIDER,fix);
    }
    private void assertHome(String expectedTime,double expectedLat,double expectedLon) {
        assertFalse("snapshot must be requested",RadarSource.snapshots.isEmpty());
        RadarArea area=RadarSource.snapshots.get(RadarSource.snapshots.size()-1);
        assertEquals(expectedLat,area.latitude,.000001);
        assertEquals(expectedLon,area.longitude,.000001);
        RemoteViews views=Host.delivered.get(WIDGET);
        assertNotNull("normal update must publish to launcher",views);
        View root=views.apply(app,new FrameLayout(app));
        int id=app.getResources().getIdentifier("hiro_radar_time","id",app.getPackageName());
        assertEquals(expectedTime,((TextView)root.findViewById(id)).getText().toString());
        int image=app.getResources().getIdentifier("hiro_radar_map","id",app.getPackageName());
        android.widget.ImageView map=root.findViewById(image);
        assertEquals("launcher must receive the pixels for the resolved coordinates",
                RadarSource.mapColor(expectedLat,expectedLon),((BitmapDrawable)map.getDrawable()).getBitmap().getPixel(0,0));
    }
    @Test public void nativeMovementUpdatesSnapshotEvenWhenCachedCityStaysTheSame() throws Exception {
        raw(35.71,139.91);update();assertHome("16:20",35.71,139.91);
        tick();raw(35.607,140.107);update();assertHome("16:25",35.607,140.107);
        assertEquals(2,RadarSource.snapshots.size());
    }
    @Test public void olderSystemFixCannotReplaceNewNativeCoordinates() throws Exception {
        raw(35.71,139.91);update();
        tick();device(35.71,139.91,120_000);raw(35.607,140.107);update();
        assertHome("16:25",35.607,140.107);
    }
    @Test public void missingCityLookupDoesNotDiscardUsableCurrentCoordinates() throws Exception {
        updater.e.geocoderFailed=true;
        raw(35.607,140.107);update();
        assertHome("16:20",35.607,140.107);
    }
    @Test public void sameCityMoveCanPublishNewCoordinatesEvenWithOlderRainResponse() throws Exception {
        raw(35.71,139.91);update();assertHome("16:20",35.71,139.91);
        tick();raw(35.711,139.915);
        RadarSource.observation=time.minusMinutes(5);
        update();
        assertHome("16:15",35.711,139.915);
    }
    @Test public void failedNativeRequestUsesRecentDeviceMovementAndLatestRain() throws Exception {
        raw(35.71,139.91);update();
        tick();raw().failed=true;device(35.607,140.107,0);update();
        assertHome("16:25",35.607,140.107);
    }
}
