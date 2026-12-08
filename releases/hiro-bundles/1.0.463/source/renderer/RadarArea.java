package app.hiro.yradar;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.location.Location;
import android.location.LocationManager;
import android.os.OperationCanceledException;
import android.os.SystemClock;
import java.io.File;
import java.util.concurrent.CancellationException;

/** Uses Yahoo Weather's current location, then its selected or first registered municipality. */
final class RadarArea {
    private static final long LOCATION_WINDOW = 30 * 60_000L;
    final double latitude;
    final double longitude;
    final String label;

    private RadarArea(double latitude, double longitude, String label) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.label = label;
    }

    static RadarArea resolve(Context context, Object updater, RadarSource source) throws Exception {
        source.check();
        // se9.e is the native radar's area resolver. r99.m tries Yahoo's stored area,
        // then its permission-aware geolocation/geocoder if no usable area is cached.
        Object resolver = RadarSource.field(updater, "e");
        Object current = null;
        try {
            current = source.await(resolver, "m");
        } catch (Exception failure) {
            rethrowCancellation(failure);
        }
        source.check();
        RadarArea area = current == null ? null : parse((String) RadarSource.field(current, "e"),
                (String) RadarSource.field(current, "f"), (String) RadarSource.field(current, "d"),
                (String) RadarSource.field(current, "c"));
        boolean permitted = (Boolean) Class.forName("yb6").getMethod("a", Context.class).invoke(null, context);
        Location device = permitted ? recentDeviceLocation(context) : null;
        File cache = new File(context.getFilesDir(), "datastore/CurrentGeolocationAddress.preferences_pb");
        long age = System.currentTimeMillis() - cache.lastModified();
        boolean fresh = cache.isFile() && age >= 0 && age < LOCATION_WINDOW;
        if (permitted && area != null && (!fresh || moved(area, device)) && claimRefresh(context)) {
            // Unlike r99.m's cache, the 11.39.0 kv9 path requests a location and reverse-geocodes it.
            // It shares the native DataStore. Bound attempts when permissions or radios change.
            source.check();
            try {
                Object provider = RadarSource.field(resolver, "c");
                Object locator = provider.getClass().getMethod("get").invoke(provider);
                Object result = source.await(locator, "a");
                if (result != null) {
                    RadarArea updated = parse((String) RadarSource.field(result, "a"), (String) RadarSource.field(result, "b"),
                            (String) RadarSource.field(result, "d"), "");
                    if (updated != null) { area = updated; fresh = true; }
                }
            } catch (Exception failure) {
                rethrowCancellation(failure);
            }
            source.check();
        }
        if (device != null) {
            String city = area == null || moved(area, device) || area.label.isEmpty() ? "現在地" : area.label;
            return new RadarArea(device.getLatitude(), device.getLongitude(), city);
        }
        if (area != null) {
            if (fresh) return area;
            String label = area.label.isEmpty() ? "前回の地点" : area.label + "（前回）";
            return new RadarArea(area.latitude, area.longitude, label);
        }

        // Use the app's singleton. Constructing another DetailUiRecord DataStore for the
        // same file while the first instance is active would fail on a real device.
        String selectedId = null;
        try {
            Object provider = RadarSource.field(context.getApplicationContext(), "w");
            Object detail = provider.getClass().getMethod("get").invoke(provider);
            Object record = source.await(detail, "b");
            selectedId = (String) RadarSource.field(record, "a");
        } catch (Exception failure) {
            rethrowCancellation(failure);
        }
        source.check();
        if (selectedId != null && !selectedId.isEmpty() && !"current".equals(selectedId)) {
            RadarArea selected = registered(context, selectedId);
            if (selected != null) return selected;
        }
        RadarArea first = registered(context, null);
        if (first == null) throw new IllegalStateException("Yahoo!天気で地点を設定してください");
        return first;
    }

    private static synchronized boolean claimRefresh(Context context) {
        long now = SystemClock.elapsedRealtime();
        SharedPreferences state = context.getSharedPreferences("hiro_radar_location", Context.MODE_PRIVATE);
        long then = state.getLong("lastAttempt", -1);
        if (then >= 0 && now >= then && now - then < LOCATION_WINDOW) return false;
        state.edit().putLong("lastAttempt", now).apply();
        return true;
    }

    // Reads the system's existing fixes without starting a listener or waking the GPS.
    private static Location recentDeviceLocation(Context context) {
        LocationManager service = context.getSystemService(LocationManager.class);
        if (service == null) return null;
        Location best = null;
        long now = SystemClock.elapsedRealtimeNanos();
        for (String provider : new String[] {LocationManager.PASSIVE_PROVIDER, LocationManager.NETWORK_PROVIDER,
                LocationManager.GPS_PROVIDER, "fused"}) {
            try {
                Location location = service.getLastKnownLocation(provider);
                if (location == null || !location.hasAccuracy() || location.getAccuracy() > 2000) continue;
                long at = location.getElapsedRealtimeNanos();
                if (at <= 0 || at > now || now - at > 15L * 60 * 1_000_000_000) continue;
                if (!Double.isFinite(location.getLatitude()) || Math.abs(location.getLatitude()) > 85.05112878 ||
                        !Double.isFinite(location.getLongitude()) || Math.abs(location.getLongitude()) > 180) continue;
                if (best == null || at > best.getElapsedRealtimeNanos() ||
                        (at == best.getElapsedRealtimeNanos() && location.getAccuracy() < best.getAccuracy())) best = location;
            } catch (IllegalArgumentException | SecurityException unavailable) {
                // Providers differ across devices; keep any fix from another available provider.
            }
        }
        return best;
    }

    private static boolean moved(RadarArea cached, Location location) {
        if (location == null) return false;
        float[] distance = new float[1];
        Location.distanceBetween(cached.latitude, cached.longitude, location.getLatitude(), location.getLongitude(), distance);
        return distance[0] > Math.max(1000f, location.getAccuracy());
    }

    private static void rethrowCancellation(Exception failure) throws Exception {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof CancellationException || cause instanceof OperationCanceledException ||
                    cause instanceof InterruptedException) throw (Exception) cause;
        }
    }

    private static RadarArea registered(Context context, String id) {
        File file = context.getDatabasePath("registered_area.db");
        if (!file.isFile()) return null;
        String selection = id == null ? null : "id=?";
        String[] args = id == null ? null : new String[] {id};
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(file.getPath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor cursor = db.query("registered_area", new String[] {"latitude", "longitude", "city_name", "display_name"},
                     selection, args, null, null, "ordinal ASC")) {
            while (cursor.moveToNext()) {
                RadarArea area = parse(cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getString(3));
                if (area != null) {
                    String label = area.label.isEmpty() ? "登録地点" : area.label + "（登録地点）";
                    return new RadarArea(area.latitude, area.longitude, label);
                }
            }
        } catch (SQLiteException unavailable) {
            // Room may still be creating or migrating the app's place database on first launch.
        }
        return null;
    }

    static RadarArea parse(String lat, String lon, String municipality, String displayName) {
        if (lat == null || lon == null) return null;
        try {
            double latitude = Double.parseDouble(lat);
            double longitude = Double.parseDouble(lon);
            if (!Double.isFinite(latitude) || Math.abs(latitude) > 85.05112878 ||
                    !Double.isFinite(longitude) || Math.abs(longitude) > 180) return null;
            String name = municipality == null ? "" : municipality.trim();
            if (name.isEmpty() && displayName != null) name = displayName.trim();
            return new RadarArea(latitude, longitude, name);
        } catch (NumberFormatException invalidCoordinate) {
            return null;
        }
    }
}
