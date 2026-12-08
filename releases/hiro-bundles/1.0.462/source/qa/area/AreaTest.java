package app.hiro.yradar;

import android.app.Application;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.location.Location;
import android.location.LocationManager;
import android.os.OperationCanceledException;
import android.os.SystemClock;
import java.io.File;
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
@Config(sdk = 37, application = AreaTest.App.class, manifest = Config.NONE)
public class AreaTest {
    // Member names mirror the verified public fields and methods in Yahoo Weather 11.39.0.
    public static class App extends Application {
        public SavedRecordProvider w = new SavedRecordProvider();
    }
    public static class SavedRecordProvider {
        public HomeRecord get() { return new HomeRecord(); }
    }
    public static class HomeRecord {
        public String a = "selected";
        public HomeRecord b() { return this; }
    }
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
    public static class FreshLocator {
        public FreshPlace place;
        public FreshPlace a() { return place; }
    }
    public static class Place {
        public String e = "35.71", f = "139.91", d = "市川市", c = "現在地";
    }
    public static class FreshPlace {
        public String a = "35.607", b = "140.107", d = "千葉市";
    }
    private App app;
    private RadarSource source;
    private Updater updater;

    @Before public void setup() {
        app = (App) RuntimeEnvironment.getApplication();
        source = new RadarSource();
        updater = new Updater();
        try (SQLiteDatabase db = app.openOrCreateDatabase("registered_area.db", 0, null)) {
            db.execSQL("CREATE TABLE registered_area(id TEXT, ordinal INTEGER, city_name TEXT, display_name TEXT, latitude TEXT, longitude TEXT)");
            db.execSQL("INSERT INTO registered_area VALUES ('bad',0,'bad','','NaN','139.2'),"
                    + "('saved',1,'船橋市','','35.7','139.98'),('selected',2,'千葉市','','35.6','140.1')");
        }
    }

    private void recentCache() throws Exception {
        File record = new File(app.getFilesDir(), "datastore/CurrentGeolocationAddress.preferences_pb");
        record.getParentFile().mkdirs();
        assertTrue(record.createNewFile());
    }

    private RadarArea resolve() throws Exception { return RadarArea.resolve(app, updater, source); }

    @Test public void currentLocationWinsOverSelectedPlace() throws Exception {
        recentCache();
        updater.e.place = new Place();
        assertEquals("市川市", resolve().label);
        assertEquals(1, source.calls);
    }
    @Test public void newerDeviceFixWinsAfterMoving() throws Exception {
        recentCache();
        updater.e.place = new Place();
        LocationManager manager = app.getSystemService(LocationManager.class);
        Location fix = new Location(LocationManager.GPS_PROVIDER);
        fix.setLatitude(35.607);
        fix.setLongitude(140.107);
        fix.setAccuracy(12);
        fix.setTime(System.currentTimeMillis());
        fix.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        Shadows.shadowOf(manager).setLastKnownLocation(LocationManager.GPS_PROVIDER, fix);
        RadarArea area = resolve();
        assertEquals("現在地", area.label);
        assertEquals(140.107, area.longitude, 0.00001);
    }
    @Test public void freshNativeGeocoderUpdatesStaleMunicipality() throws Exception {
        updater.e.place = new Place();
        updater.e.c.value.place = new FreshPlace();
        RadarArea area = resolve();
        assertEquals("千葉市", area.label);
        assertEquals(140.107, area.longitude, 0.00001);
    }
    @Test public void oldCacheIsMarkedAndLookupsAreThrottled() throws Exception {
        updater.e.place = new Place();
        assertEquals("市川市（前回）", resolve().label);
        assertEquals(2, source.calls);
        resolve();
        assertEquals(3, source.calls);
    }
    @Test public void missingPermissionNeverStartsFreshLookup() throws Exception {
        updater.e.place = new Place();
        app.getSharedPreferences("areaTest", Context.MODE_PRIVATE).edit().putBoolean("allowed", false).commit();
        assertEquals("市川市（前回）", resolve().label);
        assertEquals(1, source.calls);
    }
    @Test public void unavailableCurrentLocationUsesSelectedPlace() throws Exception {
        assertEquals("千葉市（登録地点）", resolve().label);
    }
    @Test public void deniedLocationFallsBackToSavedPlace() throws Exception {
        updater.e.failure = new SecurityException();
        assertEquals("千葉市（登録地点）", resolve().label);
    }
    @Test public void interruptedCurrentLookupNeverFallsBack() {
        updater.e.failure = new OperationCanceledException();
        assertThrows(OperationCanceledException.class, this::resolve);
        assertEquals(1, source.calls);
    }
    @Test public void canceledRequestDoesNoWork() {
        source.interrupted = true;
        assertThrows(CancellationException.class, this::resolve);
        assertEquals(0, source.calls);
    }
    @Test public void deletedSelectionSkipsMalformedFirstRecord() throws Exception {
        try (SQLiteDatabase db = app.openOrCreateDatabase("registered_area.db", 0, null)) {
            db.execSQL("DELETE FROM registered_area WHERE id='selected'");
        }
        assertEquals("船橋市（登録地点）", resolve().label);
    }
    @Test public void absentDatabaseAndLocationReturnNoInventedPlace() {
        app.deleteDatabase("registered_area.db");
        assertThrows(IllegalStateException.class, this::resolve);
    }
    @Test public void malformedCoordinatesAreRejected() {
        for (String value : new String[]{"NaN", "Infinity", "-91", "N/A", ""}) {
            assertNull(RadarArea.parse(value, "139.9", "市川市", ""));
        }
        assertNull(RadarArea.parse("35.0", "181", "市川市", ""));
    }
}
