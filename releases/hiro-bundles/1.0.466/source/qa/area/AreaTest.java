package app.hiro.yradar;

import android.app.Application;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.location.Location;
import android.location.LocationManager;
import android.os.OperationCanceledException;
import android.os.SystemClock;
import java.util.concurrent.CancellationException;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {36,37}, application = AreaTest.App.class, manifest = Config.NONE)
public class AreaTest {
    // Public names follow the genuine Yahoo 11.39.0 resolver, raw fix, and saved-place contracts.
    public static class App extends Application { public SavedRecordProvider w = new SavedRecordProvider(); }
    public static class SavedRecordProvider { public HomeRecord get() { return new HomeRecord(); } }
    public static class HomeRecord { public String a = "selected"; public HomeRecord b() { return this; } }
    public static class Updater { public Resolver e = new Resolver(); }
    public static class Resolver {
        public FreshProvider c = new FreshProvider();
        public Place place;
        public RuntimeException failure;
        public Place m() {
            if (failure != null) throw failure;
            return place;
        }
    }
    public static class FreshProvider {
        public FreshLocator value = new FreshLocator();
        public FreshLocator get() { return value; }
    }
    public static class FreshLocator { public GeolocationService a = new GeolocationService(); }
    public static class GeolocationService { public CurrentProvider b = new CurrentProvider(); }
    public static class CurrentProvider {
        public RawFix response;
        public RuntimeException failure;
        public int requests;
        public RawFix c() {
            requests++;
            if (failure != null) throw failure;
            return response;
        }
    }
    public static class RawFix {
        public Point a = new Point();
        public long c = System.currentTimeMillis();
    }
    public static class Point { public double a = 35.607, b = 140.107; }
    public static class Place { public String e = "35.71", f = "139.91", d = "市川市", c = "現在地"; }
    private App app;
    private RadarSource source;
    private Updater updater;

    @Before public void setup() {
        app = (App) RuntimeEnvironment.getApplication();
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION);
        source = new RadarSource();
        updater = new Updater();
        try (SQLiteDatabase db = app.openOrCreateDatabase("registered_area.db", 0, null)) {
            db.execSQL("CREATE TABLE registered_area(id TEXT, ordinal INTEGER, city_name TEXT, display_name TEXT, latitude TEXT, longitude TEXT)");
            db.execSQL("INSERT INTO registered_area VALUES ('bad',0,'bad','','NaN','139.2'),"
                    + "('saved',1,'船橋市','','35.7','139.98'),('selected',2,'千葉市','','35.6','140.1')");
        }
    }
    private CurrentProvider provider() { return updater.e.c.value.a.b; }
    private RadarArea resolve() throws Exception { return RadarArea.resolve(app, updater, source); }
    private void deviceFix(double longitude, long ageMillis, float accuracy) {
        Location fix = new Location(LocationManager.GPS_PROVIDER);
        fix.setLatitude(35.607); fix.setLongitude(longitude); fix.setAccuracy(accuracy);
        fix.setTime(System.currentTimeMillis() - ageMillis);
        fix.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos() - ageMillis * 1_000_000L);
        Shadows.shadowOf(app.getSystemService(LocationManager.class)).setLastKnownLocation(LocationManager.GPS_PROVIDER, fix);
    }
    @Test public void rawCurrentLocationWinsOverSelectedAndCachedMunicipality() throws Exception {
        updater.e.place = new Place(); provider().response = new RawFix();
        RadarArea area = resolve();
        assertEquals("現在地", area.label); assertEquals(140.107, area.longitude, 0.00001);
    }
    @Test public void cachedCityMatchesRawPositionWithoutMovingItToMunicipalCenter() throws Exception {
        updater.e.place = new Place(); provider().response = new RawFix();
        provider().response.a.a=35.7101; provider().response.a.b=139.9101;
        RadarArea area=resolve();
        assertEquals("市川市",area.label); assertEquals(139.9101,area.longitude,0.000001);
    }
    @Test public void fiveMinuteRefreshAndWakeDoNotWaitThirtyMinutes() throws Exception {
        updater.e.place=new Place();
        provider().response=new RawFix(); assertEquals(140.107,resolve().longitude,0.00001);
        provider().response.a.b=140.21; assertEquals(140.21,resolve().longitude,0.00001);
        assertEquals(2,provider().requests);
    }
    @Test public void failureDoesNotBlockTheNextLocationAttempt() throws Exception {
        updater.e.place=new Place(); provider().failure=new IllegalStateException("timeout");
        assertEquals("市川市（前回）",resolve().label);
        provider().failure=null; provider().response=new RawFix();
        assertEquals(140.107,resolve().longitude,0.00001); assertEquals(2,provider().requests);
    }
    @Test public void olderOsFixCannotOverwriteSuccessfulCurrentPosition() throws Exception {
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(16));
        deviceFix(139.91,45_000L,12); updater.e.place=new Place(); provider().response=new RawFix();
        assertEquals(140.107,resolve().longitude,0.00001);
    }
    @Test public void newestOsFixCanAdvanceBeyondNativeFallback() throws Exception {
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(2));
        deviceFix(140.3,0,12); provider().response=new RawFix(); provider().response.c-=30_000;
        assertEquals(140.3,resolve().longitude,0.00001);
    }
    @Test public void currentCoordinatesSurviveFailedGeocoderAndCache() throws Exception {
        provider().response=new RawFix(); updater.e.failure=new IllegalStateException("geocoder offline");
        RadarArea area=resolve(); assertEquals("現在地",area.label); assertEquals(140.107,area.longitude,0.00001);
    }
    @Test public void oldNativeLastKnownResponseIsMarkedAsPreviousPlace() throws Exception {
        provider().response=new RawFix(); provider().response.c-=120_000; updater.e.place=new Place();
        assertEquals("市川市（前回）",resolve().label);
    }
    @Test public void futureOrMalformedNativeFixIsRejected() throws Exception {
        provider().response=new RawFix(); provider().response.c+=120_000; updater.e.place=new Place();
        assertEquals("市川市（前回）",resolve().label);
        provider().response.c=System.currentTimeMillis(); provider().response.a.a=Double.NaN;
        assertEquals("市川市（前回）",resolve().label);
    }
    @Test public void approximateRecentSystemFixIsUsable() throws Exception {
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(2));
        deviceFix(140.4,1000,3000); assertEquals(140.4,resolve().longitude,0.00001);
    }
    @Test public void nanOrNegativeAccuracyIsRejected() throws Exception {
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(2));
        updater.e.place=new Place(); deviceFix(140.4,1000,Float.NaN);
        assertEquals("市川市（前回）",resolve().label);
        deviceFix(140.4,1000,-1); assertEquals("市川市（前回）",resolve().label);
    }
    @Test public void missingPermissionNeverStartsFreshLookup() throws Exception {
        updater.e.place=new Place();
        Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION);
        assertEquals("市川市（前回）",resolve().label); assertEquals(0,provider().requests);
    }
    @Test public void coarsePermissionCanRequestNativeCurrentLocation() throws Exception {
        Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION);
        provider().response=new RawFix();
        assertEquals(140.107,resolve().longitude,0.00001); assertEquals(1,provider().requests);
    }
    @Test public void backgroundDeniedByTheOsUsesAnHonestPreviousPlace() throws Exception {
        updater.e.place=new Place(); provider().failure=new SecurityException("background location denied");
        assertEquals("市川市（前回）",resolve().label);
    }
    @Test public void futureSystemFixIsRejected() throws Exception {
        updater.e.place=new Place(); deviceFix(140.4,-1000,10);
        assertEquals("市川市（前回）",resolve().label);
    }
    @Test public void unavailableCurrentLocationUsesSelectedPlace() throws Exception { assertEquals("千葉市（登録地点）",resolve().label); }
    @Test public void interruptedCurrentLookupNeverFallsBack() {
        provider().failure=new OperationCanceledException();
        assertThrows(OperationCanceledException.class,this::resolve); assertEquals(1,source.calls);
    }
    @Test public void canceledRequestDoesNoWork() {
        source.interrupted=true; assertThrows(CancellationException.class,this::resolve); assertEquals(0,source.calls);
    }
    @Test public void deletedSelectionSkipsMalformedFirstRecord() throws Exception {
        try(SQLiteDatabase db=app.openOrCreateDatabase("registered_area.db",0,null)){db.execSQL("DELETE FROM registered_area WHERE id='selected'");}
        assertEquals("船橋市（登録地点）",resolve().label);
    }
    @Test public void absentDatabaseAndLocationReturnNoInventedPlace() {
        app.deleteDatabase("registered_area.db"); assertThrows(IllegalStateException.class,this::resolve);
    }
    @Test public void malformedCoordinatesAreRejected() {
        for(String value:new String[]{"NaN","Infinity","-91","N/A",""}) assertNull(RadarArea.parse(value,"139.9","市川市",""));
        assertNull(RadarArea.parse("35.0","181","市川市",""));
    }
}
