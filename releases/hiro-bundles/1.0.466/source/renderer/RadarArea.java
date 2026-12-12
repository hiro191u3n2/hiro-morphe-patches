package app.hiro.yradar;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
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
    private static final long FIX_MAX_AGE = 60_000L;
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
        Object resolver = RadarSource.field(updater, "e");
        boolean permitted = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        Location nativeFix = null;
        if (permitted) {
            try {
                Object provider = RadarSource.field(resolver, "c");
                Object locator = provider.getClass().getMethod("get").invoke(provider);
                Object geolocation = RadarSource.field(RadarSource.field(locator, "a"), "b");
                // y44.c asks the native provider for a current fix before its last-known fallback.
                // bb6 retains Location.getTime(), unlike the municipality/geocoder result.
                Object result = source.awaitBounded(geolocation, "c", 6000);
                nativeFix = nativeFix(result);
            } catch (Exception failure) {
                rethrowCancellation(failure);
            }
            source.check();
        }
        // Sample system fixes after the request. A pre-request GPS cache must not move a
        // freshly resolved location back to the old position.
        Location device = permitted ? recentDeviceLocation(context) : null;
        Location current = newer(nativeFix, device);
        RadarArea cached = null;
        try {
            Object result = source.awaitBounded(resolver, "m", 1500);
            if (result != null) cached = parse((String) RadarSource.field(result, "e"),
                    (String) RadarSource.field(result, "f"), (String) RadarSource.field(result, "d"),
                    (String) RadarSource.field(result, "c"));
        } catch (Exception failure) {
            rethrowCancellation(failure);
        }
        source.check();
        if (current != null) {
            String city = cached == null || moved(cached, current) || cached.label.isEmpty() ? "現在地" : cached.label;
            return new RadarArea(current.getLatitude(), current.getLongitude(), city);
        }
        if (cached != null) {
            String label = cached.label.isEmpty() ? "前回の地点" : cached.label + "（前回）";
            return new RadarArea(cached.latitude, cached.longitude, label);
        }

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

    private static Location nativeFix(Object response) throws Exception {
        if (response == null) return null;
        Object point = RadarSource.field(response, "a");
        double latitude = (Double) RadarSource.field(point, "a");
        double longitude = (Double) RadarSource.field(point, "b");
        if (parse(Double.toString(latitude), Double.toString(longitude), "", "") == null) return null;
        long at = (Long) RadarSource.field(response, "c");
        long age = System.currentTimeMillis() - at;
        if (at <= 0 || age < 0 || age > FIX_MAX_AGE) return null;
        Location location = new Location("Yahoo current location");
        location.setLatitude(latitude);
        location.setLongitude(longitude);
        location.setTime(at);
        return location;
    }

    private static Location newer(Location nativeFix, Location device) {
        if (nativeFix == null) return device;
        if (device == null || nativeFix.getTime() >= device.getTime()) return nativeFix;
        return device;
    }

    // Reads fixes already known to Android. Approximate permission may produce kilometre-scale accuracy.
    private static Location recentDeviceLocation(Context context) {
        LocationManager service = context.getSystemService(LocationManager.class);
        if (service == null) return null;
        Location best = null;
        long now = SystemClock.elapsedRealtimeNanos();
        long wall = System.currentTimeMillis();
        for (String provider : new String[] {LocationManager.PASSIVE_PROVIDER, LocationManager.NETWORK_PROVIDER,
                LocationManager.GPS_PROVIDER, "fused"}) {
            try {
                Location location = service.getLastKnownLocation(provider);
                if (location == null || !location.hasAccuracy() || !Float.isFinite(location.getAccuracy()) ||
                        location.getAccuracy() < 0 || location.getAccuracy() > 20000) continue;
                long at = location.getElapsedRealtimeNanos();
                if (at <= 0 || at > now || now - at > FIX_MAX_AGE * 1_000_000L) continue;
                if (parse(Double.toString(location.getLatitude()), Double.toString(location.getLongitude()), "", "") == null) continue;
                if (best == null || at > best.getElapsedRealtimeNanos() ||
                        (at == best.getElapsedRealtimeNanos() && location.getAccuracy() < best.getAccuracy())) {
                    best = new Location(location);
                    best.setTime(wall - (now - at) / 1_000_000L);
                }
            } catch (IllegalArgumentException | SecurityException unavailable) {
                // A missing provider or revoked permission does not discard another provider's fix.
            }
        }
        return best;
    }

    private static boolean moved(RadarArea cached, Location location) {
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
