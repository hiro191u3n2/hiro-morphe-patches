package app.hiro.clock;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;

/** Remaining time in the ordinary notification icon when the system doesn't draw a live chip. */
final class TimerStatusIcon {
    static final String UPDATE = "app.hiro.clock.TIMER_STATUS_ICON";
    static final String PREFERENCE = "timer_status_icon";
    static final long MINUTE = 60_000L;
    private static final long HOUR = 60 * MINUTE;

    static boolean enabled(Context context) {
        return Timetable.prefs(context).getBoolean(PREFERENCE, false);
    }

    // Up to 99 minutes use minutes. For longer timers show whole hours rounded up.
    static String label(long left) {
        if (left > 99 * MINUTE) return ((left + HOUR - 1) / HOUR) + "h";
        return Long.toString((left + MINUTE - 1) / MINUTE);
    }

    static Icon icon(long left) {
        String text = label(left);
        Bitmap bitmap = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        paint.setColor(Color.WHITE);
        paint.setTextSize(72);
        Rect bounds = new Rect();
        paint.getTextBounds(text, 0, text.length(), bounds);
        paint.setTextSize(72 * Math.min(68f / bounds.width(), 60f / bounds.height()));
        paint.getTextBounds(text, 0, text.length(), bounds);
        new Canvas(bitmap).drawText(text, 36 - bounds.exactCenterX(), 36 - bounds.exactCenterY(), paint);
        return Icon.createWithBitmap(bitmap);
    }

    // This uses elapsed time like the countdown. Updating the icon never wakes a sleeping device.
    static void schedule(Context context, long deadline, long left) {
        long threshold = 0;
        if (left > 99 * MINUTE) threshold = Math.max(99 * MINUTE, (left - 1) / HOUR * HOUR);
        else if (left > MINUTE) threshold = (left - 1) / MINUTE * MINUTE;
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        Intent update = new Intent(context, Reconcile.class).setAction(UPDATE);
        if (threshold > 0) {
            manager.setExact(AlarmManager.ELAPSED_REALTIME, deadline - threshold,
                    PendingIntent.getBroadcast(context, 0, update, Timetable.FLAGS));
        } else {
            PendingIntent old = PendingIntent.getBroadcast(context, 0, update,
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (old != null) {
                manager.cancel(old);
                old.cancel();
            }
        }
    }
}
