package app.hiro.clocknext;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.TextView;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class LockAlarmWidget extends AppWidgetProvider {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final String OFF = "OFF";
    private static Caption lastCaption;

    private static final class Caption {
        final String label;
        final Configuration configuration;
        final int densityDpi, baseHeight;
        final Bitmap bitmap;

        Caption(Context context, String label, Configuration configuration, int densityDpi) {
            this.label = label;
            this.configuration = new Configuration(configuration);
            this.densityDpi = densityDpi;
            // Preserve the clock icon's space when the off caption switches scripts.
            String lineReference = OFF.equals(label) ? context.getString(R.string.hiro_clock_off) : label;
            TextView original = previousCaption(context, lineReference);
            baseHeight = original.getMeasuredHeight();
            bitmap = captionBitmap(original, label);
        }
    }

    private static synchronized Caption caption(Context context, String label) {
        Configuration configuration = context.getResources().getConfiguration();
        int densityDpi = context.getResources().getDisplayMetrics().densityDpi;
        if (lastCaption == null || !label.equals(lastCaption.label) || densityDpi != lastCaption.densityDpi ||
                !configuration.equals(lastCaption.configuration)) {
            lastCaption = new Caption(context, label, configuration, densityDpi);
        }
        return lastCaption;
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        update(context, manager, ids);
    }

    static void refresh(Context context) {
        update(context, null, null);
    }

    private static TextView previousCaption(Context context, String label) {
        TextView text = new TextView(context);
        // The 12sp XML textSize in v46 was resolved to a whole pixel by TextView.
        float size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12,
                context.getResources().getDisplayMetrics());
        text.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(1, Math.round(size)));
        text.setTypeface(text.getTypeface(), Typeface.BOLD);
        text.setMaxLines(1);
        text.setIncludeFontPadding(false);
        text.setText(label);
        int unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        text.measure(unspecified, unspecified);
        return text;
    }

    static Bitmap captionBitmap(Context context, String label) {
        return caption(context, label).bitmap;
    }

    private static Bitmap captionBitmap(TextView reference, String label) {
        TextPaint paint = new TextPaint(reference.getPaint());
        paint.setTextSize(reference.getTextSize() * 3f);
        paint.setColor(Color.WHITE);
        Rect bounds = new Rect();
        paint.getTextBounds(label, 0, label.length(), bounds);
        // Include the advance and font metrics so fallback fonts and overhangs
        // survive rasterization. The extra space is removed before host sizing.
        int left = Math.min(0, bounds.left) - 2;
        int right = Math.max((int)Math.ceil(paint.measureText(label)), bounds.right) + 2;
        int top = Math.min(paint.getFontMetricsInt().top, bounds.top) - 2;
        int bottom = Math.max(paint.getFontMetricsInt().bottom, bounds.bottom) + 2;
        int width = right - left, height = bottom - top;
        DisplayMetrics metrics = reference.getResources().getDisplayMetrics();
        Bitmap source = Bitmap.createBitmap(metrics, width, height, Bitmap.Config.ARGB_8888);
        new Canvas(source).drawText(label, -left, -top, paint);

        int[] pixels = new int[width * height];
        source.getPixels(pixels, 0, width, 0, 0, width, height);
        int minX = width, minY = height, maxX = -1, maxY = -1;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (Color.alpha(pixels[y * width + x]) == 0) continue;
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
            }
        }
        if (maxX < minX) return source;
        // One transparent pixel on all four edges protects antialiasing under
        // the host's fitXY transform when a narrow slot compresses a label.
        Bitmap result = Bitmap.createBitmap(metrics, maxX - minX + 3, maxY - minY + 3, Bitmap.Config.ARGB_8888);
        new Canvas(result).drawBitmap(source, 1 - minX, 1 - minY, null);
        return result;
    }

    private static void update(Context context, AppWidgetManager manager, int[] ids) {
        try {
            if (manager == null) manager = context.getSystemService(AppWidgetManager.class);
            if (manager == null) return;
            if (ids == null) ids = manager.getAppWidgetIds(new ComponentName(context, LockAlarmWidget.class));
            if (ids.length == 0) return;

            long now = System.currentTimeMillis();
            long next = Long.MAX_VALUE;
            boolean ringing = false, waiting = false;
            for (Alarm alarm : Timetable.all(context)) {
                if (!alarm.enabled || Countdown.ID.equals(alarm.id)) continue;
                if (alarm.ringing > 0) {
                    if (RingService.active(alarm.id, alarm.ringing)) ringing = true;
                    else waiting = true;
                } else if (alarm.due > now) {
                    next = Math.min(next, alarm.due);
                }
            }
            String label;
            float captionScale = 1f;
            if (next != Long.MAX_VALUE) {
                label = CLOCK.format(Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault()));
                captionScale = 0.85f;
            } else if (ringing) {
                label = "鳴動中";
            } else if (waiting) {
                label = "待機中";
            } else {
                label = OFF;
                captionScale = 0.70f;
            }

            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_lock_alarm_v49);
            Caption caption = caption(context, label);
            views.setViewLayoutHeight(R.id.lock_alarm_caption_area, caption.baseHeight, TypedValue.COMPLEX_UNIT_PX);
            views.setImageViewBitmap(R.id.lock_alarm_caption, caption.bitmap);
            views.setFloat(R.id.lock_alarm_caption, "setScaleX", captionScale);
            views.setFloat(R.id.lock_alarm_caption, "setScaleY", captionScale);
            views.setContentDescription(R.id.lock_alarm_face, "アラーム、" + label);
            Intent open = Intent.makeMainActivity(new ComponentName(context, MainActivity.class));
            views.setOnClickPendingIntent(R.id.lock_alarm_face,
                    PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE));
            manager.updateAppWidget(ids, views);
        } catch (RuntimeException unavailable) {
            Log.w("LockAlarmWidget", "Widget update deferred", unavailable);
        }
    }
}
