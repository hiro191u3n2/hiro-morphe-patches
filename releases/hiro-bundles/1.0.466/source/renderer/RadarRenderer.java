package app.hiro.yradar;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import android.util.AtomicFile;
import android.util.Log;
import android.view.View;
import android.widget.RemoteViews;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class RadarRenderer {
    private static final String TAG = "HiroRainRadar";
    private static final ZoneId JAPAN = ZoneId.of("Asia/Tokyo");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.JAPAN);
    private static final DateTimeFormatter DATED = DateTimeFormatter.ofPattern("M/d HH:mm", Locale.JAPAN);

    private RadarRenderer() { }

    public static void update(Context context, int[] ids, CancellationSignal signal) throws Exception {
        if (ids.length == 0) return;
        check(context, signal);
        try (RadarSource source = new RadarSource(context, signal)) {
            Object updater = source.updater();
            RadarArea area = RadarArea.resolve(context, updater, source);
            Object frame = source.observedFrame(updater);
            LocalDateTime observation = (LocalDateTime) RadarSource.field(RadarSource.field(frame, "b"), "a");
            // The map and radar pixels come from a single snapshot at the exact observed frame.
            Bundle options = AppWidgetManager.getInstance(context).getAppWidgetOptions(ids[0]);
            int widthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 160);
            int heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 76);
            if (widthDp < 60 || heightDp < 26) { widthDp = 160; heightDp = 76; }
            float ratio = Math.min(3f, context.getResources().getDisplayMetrics().density);
            float scale = Math.min(ratio, Math.min(640f / widthDp, 420f / heightDp));
            int width = Math.max(64, Math.round(widthDp * scale));
            int height = Math.max(36, Math.round(heightDp * scale));
            Bitmap map = source.snapshot(frame, area, width, height, scale);
            source.check();
            Bitmap annotated = annotate(map, area.label);
            publish(context, ids, annotated, observation, area, signal);
        } catch (OperationCanceledException canceled) {
            throw canceled;
        } catch (Exception | LinkageError unavailable) {
            check(context, signal);
            // Log the class only. Native errors may include tile URLs or a user's location.
            Log.w(TAG, "Radar update unavailable (" + unavailable.getClass().getSimpleName() + ")");
            failure(context, ids, signal);
        }
    }

    private static Bitmap annotate(Bitmap source, String label) {
        Bitmap output = source.isMutable() ? source : source.copy(Bitmap.Config.ARGB_8888, true);
        Canvas canvas = new Canvas(output);
        float width = output.getWidth(), height = output.getHeight();
        float radius = 1.25f * Math.max(2.5f, Math.min(width / 42, height / 21));
        float x = width / 2, y = height / 2;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(x, y, radius, paint);
        paint.setColor(0xFFE8233B);
        canvas.drawCircle(x, y, radius * .73f, paint);
        if (label.isEmpty()) return output;
        paint.setColor(Color.WHITE);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        paint.setTextSize(Math.max(11f, Math.min(height * .115f, width * .07f)));
        paint.setShadowLayer(2f, 0, 1, Color.BLACK);
        float textWidth = paint.measureText(label);
        float left = x + radius * 1.6f;
        float baseline = y - (paint.ascent() + paint.descent()) * .5f;
        if (left + textWidth > width - radius) {
            if (textWidth > width * .93f) {
                paint.setTextSize(paint.getTextSize() * width * .93f / textWidth);
            }
            left = (width - paint.measureText(label)) / 2;
            baseline = y + radius * 1.4f - paint.ascent();
        }
        canvas.drawText(label, left, baseline, paint);
        return output;
    }

    private static void check(Context context, CancellationSignal signal) {
        signal.throwIfCanceled();
        if (!RadarSchedule.screenOn(context)) throw new OperationCanceledException();
    }

    private static int resource(Context context, String type, String name) {
        int id = context.getResources().getIdentifier(name, type, context.getPackageName());
        if (id == 0) throw new IllegalStateException("Missing radar resource " + name);
        return id;
    }

    static synchronized void publish(Context context, int[] ids, Bitmap map, LocalDateTime observation, RadarArea area, CancellationSignal signal) {
        check(context, signal);
        CachedFrame previous = cachedFrame(context);
        if (previous != null && previous.latitude == area.latitude && previous.longitude == area.longitude
                && observation.isBefore(previous.observation)) {
            show(context, ids, previous.map, previous.observation, previous.label, signal);
            return;
        }
        if (show(context, ids, map, observation, area.label, signal) == 0) return;
        // Commit coordinates, observed time and pixels together, after a successful host update.
        AtomicFile cache = cache(context, 3);
        FileOutputStream file = null;
        try {
            check(context, signal);
            file = cache.startWrite();
            DataOutputStream data = new DataOutputStream(file);
            data.writeUTF(observation.toString());
            data.writeUTF(area.label);
            data.writeDouble(area.latitude);
            data.writeDouble(area.longitude);
            if (!map.compress(Bitmap.CompressFormat.PNG, 100, data)) throw new IOException("Map compression failed");
            data.flush();
            check(context, signal);
            cache.finishWrite(file);
            cache(context, 2).delete();
        } catch (IOException | RuntimeException unavailable) {
            if (file != null) cache.failWrite(file);
            check(context, signal);
        }
    }

    static synchronized void failure(Context context, int[] ids, CancellationSignal signal) {
        check(context, signal);
        CachedFrame previous = cachedFrame(context);
        if (previous != null) {
            show(context, ids, previous.map, previous.observation, previous.label, signal);
            return;
        }
        check(context, signal);
        show(context, ids, null, null, "", signal);
    }

    private static AtomicFile cache(Context context, int version) {
        return new AtomicFile(new File(context.getCacheDir(), "hiro_radar_latest_v" + version));
    }

    private static CachedFrame cachedFrame(Context context) {
        // v1 contains the old white credit strip. v2 is a usable map whose coordinates were not recorded.
        cache(context, 1).delete();
        CachedFrame frame = readFrame(cache(context, 3), true);
        return frame != null ? frame : readFrame(cache(context, 2), false);
    }

    private static CachedFrame readFrame(AtomicFile cache, boolean coordinatesStored) {
        try (DataInputStream data = new DataInputStream(new BufferedInputStream(cache.openRead()))) {
            LocalDateTime observation = LocalDateTime.parse(data.readUTF());
            String label = data.readUTF();
            double latitude = coordinatesStored ? data.readDouble() : Double.NaN;
            double longitude = coordinatesStored ? data.readDouble() : Double.NaN;
            Bitmap map = BitmapFactory.decodeStream(data);
            return map == null ? null : new CachedFrame(observation, label, latitude, longitude, map);
        } catch (IOException | RuntimeException missingFrame) {
            return null;
        }
    }

    private static final class CachedFrame {
        final LocalDateTime observation;
        final String label;
        final double latitude;
        final double longitude;
        final Bitmap map;

        CachedFrame(LocalDateTime observation, String label, double latitude, double longitude, Bitmap map) {
            this.observation = observation;
            this.label = label;
            this.latitude = latitude;
            this.longitude = longitude;
            this.map = map;
        }
    }

    private static int show(Context context, int[] ids, Bitmap map, LocalDateTime observation, String area, CancellationSignal signal) {
        int imageId = resource(context, "id", "hiro_radar_map");
        int timeId = resource(context, "id", "hiro_radar_time");
        int statusId = resource(context, "id", "hiro_radar_status");
        int root = resource(context, "id", "hiro_radar_root");
        int creditId = resource(context, "id", "hiro_radar_credit");
        RemoteViews views = new RemoteViews(context.getPackageName(), resource(context, "layout", "hiro_radar_widget"));
        if (map != null) {
            String time = (observation.toLocalDate().equals(LocalDate.now(JAPAN)) ? TIME : DATED).format(observation);
            views.setViewVisibility(imageId, View.VISIBLE);
            views.setImageViewBitmap(imageId, map);
            views.setTextViewText(timeId, time);
            views.setViewVisibility(statusId, View.GONE);
            Intent credits = new Intent(Intent.ACTION_VIEW, Uri.parse("https://map.yahoo.co.jp/promo/app/license/attribution.html"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            views.setOnClickPendingIntent(creditId, PendingIntent.getActivity(context, 0x485253, credits,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            views.setViewVisibility(creditId, View.VISIBLE);
            views.setContentDescription(imageId, area + "の雨雲　" + time + "観測");
        } else {
            views.setImageViewBitmap(imageId, null);
            views.setViewVisibility(imageId, View.INVISIBLE);
            views.setContentDescription(imageId, "");
            views.setTextViewText(timeId, "");
            views.setOnClickPendingIntent(creditId, null);
            views.setViewVisibility(creditId, View.GONE);
            views.setViewVisibility(statusId, View.VISIBLE);
            views.setTextViewText(statusId, "雨雲を取得できません\nタップして天気を開く");
        }
        Intent radar = new Intent(Intent.ACTION_VIEW, Uri.parse("yjweather://zoomradar"))
                .setPackage(context.getPackageName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        views.setOnClickPendingIntent(root, PendingIntent.getActivity(context, 0x485252, radar,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        AppWidgetManager widgets = AppWidgetManager.getInstance(context);
        int sent = 0;
        for (int id : ids) {
            check(context, signal);
            try {
                widgets.updateAppWidget(id, views);
                sent++;
            } catch (RuntimeException updateError) {
                Log.w(TAG, "Host did not accept radar update");
            }
        }
        return sent;
    }
}
