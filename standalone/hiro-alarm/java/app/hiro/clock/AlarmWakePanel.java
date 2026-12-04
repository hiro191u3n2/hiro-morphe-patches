package app.hiro.clock;

import android.content.Context;
import android.graphics.PixelFormat;
import android.view.ContextThemeWrapper;
import android.hardware.display.DisplayManager;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;

/** Short-lived wake screen for a sleeping display whose full-screen notification did not open. */
final class AlarmWakePanel {
    private final WindowManager windows;
    private final WakeFace panel;

    private AlarmWakePanel(WindowManager windows, WakeFace panel) {
        this.windows = windows;
        this.panel = panel;
    }

    @SuppressWarnings("deprecation") // turnScreenOn on an Activity cannot apply to a service-owned window.
    static AlarmWakePanel show(RingService service, Alarm alarm, java.util.function.Consumer<Boolean> onAction) {
        Display display = service.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        if (display == null) return null;
        int type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        Context context = service.createDisplayContext(display).createWindowContext(type, null);
        WindowManager windows = context.getSystemService(WindowManager.class);
        Context themed = new ContextThemeWrapper(context, R.style.ClockTheme);
        WakeFace panel = new WakeFace(themed, alarm, onAction, () -> {
            if (RingService.active(alarm.id, alarm.ringing)) service.retryMusic(alarm.id, alarm.ringing);
        });
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON |
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.CENTER;
        params.setTitle("アラームの停止");
        windows.addView(panel, params);
        AlarmWakePanel result = new AlarmWakePanel(windows, panel);
        result.refresh(alarm, service.sound);
        return result;
    }

    void refresh(Alarm alarm, WakeAudio sound) {
        panel.setMinutes(alarm.snoozeMinutes);
        panel.setMusicFailure(sound != null && sound.state == WakeAudio.Result.TONE ? sound.fallbackReason : null);
    }

    void close() {
        try { windows.removeViewImmediate(panel); }
        catch (IllegalArgumentException alreadyRemoved) { /* Permission or display may have gone away. */ }
    }
}
