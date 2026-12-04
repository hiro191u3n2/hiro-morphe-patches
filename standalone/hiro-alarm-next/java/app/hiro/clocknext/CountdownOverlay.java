package app.hiro.clocknext;

import android.app.Service;
import android.app.AppOpsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Floating countdown controls. Countdown owns the deadline and the ringing alarm. */
public final class CountdownOverlay extends Service {
    static final String PREFERENCE = "countdown_overlay";
    private static CountdownOverlay active;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::updateDisplay;
    private final AppOpsManager.OnOpChangedListener permissionChange=(op,pkg)->handler.post(()->{
        if (active==this && !enabled(this)) finishDisplay();
    });
    private boolean watchingPermission;
    private long deadline;
    private WindowManager windows;
    private LinearLayout pill;
    private TextView digits;
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { updateDisplay(); }
    };

    static boolean enabled(Context c) {
        return Timetable.flag(c,PREFERENCE, true) && Settings.canDrawOverlays(c);
    }

    static void sync(Context c, Countdown timer) {
        if (timer.phase != Countdown.RUNNING || timer.left() == 0 || !enabled(c)) {
            if (active != null) active.finishDisplay();
        } else if (active != null) {
            active.deadline = timer.deadline;
            active.updateDisplay();
        } else {
            try {
                c.startForegroundService(new Intent(c, CountdownOverlay.class));
            } catch (IllegalStateException | SecurityException restricted) {
                // A background restore may have to wait until MainActivity resumes.
                android.util.Log.w("CountdownOverlay", "Overlay service start deferred", restricted);
            }
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        IntentFilter events = new IntentFilter(Intent.ACTION_SCREEN_ON);
        events.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screen, events, RECEIVER_NOT_EXPORTED);
        try {
            getSystemService(AppOpsManager.class).startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                    getPackageName(),permissionChange);
            watchingPermission=true;
        } catch (RuntimeException unavailable) {
            android.util.Log.w("CountdownOverlay","Overlay permission listener unavailable",unavailable);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        Countdown timer = Countdown.read(this);
        // Promote promptly even if the user paused between the start request and service creation.
        try {
            startForeground(TimerNotifications.OVERLAY_ID, TimerNotifications.overlayService(this));
        } catch (IllegalStateException | SecurityException restricted) {
            android.util.Log.w("CountdownOverlay", "Overlay foreground start denied", restricted);
            stopSelfResult(startId);
            return START_NOT_STICKY;
        }
        active = this;
        deadline = timer.deadline;
        if (timer.phase != Countdown.RUNNING || timer.left() == 0 || !enabled(this)) {
            finishDisplay();
            return START_NOT_STICKY;
        }
        updateDisplay();
        return active == this ? START_STICKY : START_NOT_STICKY;
    }

    private void updateDisplay() {
        handler.removeCallbacks(tick);
        if (active != this) return;
        if (!watchingPermission && !enabled(this)) { finishDisplay(); return; }
        long left = deadline - SystemClock.elapsedRealtime();
        if (left <= 0) {
            finishDisplay();
            return;
        }
        if (!getSystemService(PowerManager.class).isInteractive()) {
            if (pill != null) pill.setVisibility(View.GONE);
            return;
        }
        if (pill == null) {
            try {
                if (!attachWindow()) { finishDisplay(); return; }
            } catch (WindowManager.BadTokenException | WindowManager.InvalidDisplayException | SecurityException unavailable) {
                android.util.Log.w("CountdownOverlay", "Overlay window unavailable", unavailable);
                finishDisplay();
                return;
            }
        }
        String time = Countdown.format(left);
        digits.setText(time.startsWith("00:") ? time.substring(3) : time);
        pill.setVisibility(View.VISIBLE);
        handler.postDelayed(tick, (left - 1) % 1000 + 1);
    }

    private boolean attachWindow() {
        Display display = getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        if (display == null) return false;
        int type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        Context ui = createDisplayContext(display).createWindowContext(type, null);
        windows = ui.getSystemService(WindowManager.class);
        LinearLayout row = new LinearLayout(ui);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(ui, 15), dp(ui, 5), dp(ui, 18), dp(ui, 5));
        row.setMinimumHeight(dp(ui, 57));
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(ui, 45));
        background.setColor(0xd0151c25);
        row.setBackground(background);

        ImageView icon = new ImageView(ui);
        icon.setImageResource(R.drawable.hourglass);
        icon.setColorFilter(0xff64f5cc);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(icon, dp(ui, 30), dp(ui, 30));
        TextView caption = new TextView(ui);
        caption.setText("残り");
        caption.setPadding(dp(ui, 8), 0, dp(ui, 9), 0);
        caption.setTextSize(19.5f);
        caption.setTextColor(Page.WHITE);
        row.addView(caption);
        digits = new TextView(ui);
        digits.setTextSize(31.5f);
        digits.setSingleLine();
        digits.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        digits.setFontFeatureSettings("tnum");
        digits.setTextColor(0xffffffff);
        row.addView(digits);

        WindowManager.LayoutParams p = new WindowManager.LayoutParams(-2, -2, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        p.setFitInsetsTypes(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        p.setFitInsetsIgnoringVisibility(true);
        p.gravity = Gravity.TOP | Gravity.RIGHT;
        p.x = dp(ui, 10);
        p.y = dp(ui, 6);
        row.setOnClickListener(v -> startActivity(TimerSettingsActivity.open(this)));
        new OverlayPosition(row, windows, p);
        p.setTitle("カウントダウンの残り時間");
        windows.addView(row, p);
        pill = row;
        return true;
    }

    private static int dp(Context c, int size) {
        return Math.round(size * c.getResources().getDisplayMetrics().density);
    }

    private void removeWindow() {
        handler.removeCallbacks(tick);
        if (pill != null) {
            try { windows.removeViewImmediate(pill); }
            catch (IllegalArgumentException alreadyRemoved) { /* Display or permission changed. */ }
        }
        pill = null;
        digits = null;
        windows = null;
    }

    private void finishDisplay() {
        if (active == this) active = null;
        removeWindow();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        removeWindow();
        updateDisplay();
    }

    @Override public void onDestroy() {
        if (active == this) active = null;
        if (watchingPermission) getSystemService(AppOpsManager.class).stopWatchingMode(permissionChange);
        unregisterReceiver(screen);
        removeWindow();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
