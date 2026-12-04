package app.hiro.clock;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Short-lived alarm controls for a sleeping display whose full-screen notification did not open. */
final class AlarmWakePanel {
    private final WindowManager windows;
    private final LinearLayout panel;

    private AlarmWakePanel(WindowManager windows, LinearLayout panel) {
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
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * context.getResources().getDisplayMetrics().density);
        panel.setPadding(pad, pad, pad, pad);
        GradientDrawable card = new GradientDrawable();
        card.setColor(Page.DARK);
        card.setCornerRadius(pad);
        panel.setBackground(card);

        TextView title = new TextView(context);
        title.setText(alarm.time() + " のアラーム");
        title.setTextSize(24);
        title.setTextColor(Page.WHITE);
        title.setGravity(Gravity.CENTER);
        panel.addView(title);
        LinearLayout actions = new LinearLayout(context);
        panel.addView(actions);
        addButton(actions, "停止", () -> onAction.accept(false));
        addButton(actions, "5分スヌーズ", () -> onAction.accept(true));

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON |
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.CENTER;
        params.setTitle("アラームの停止");
        windows.addView(panel, params);
        return new AlarmWakePanel(windows, panel);
    }

    private static void addButton(LinearLayout actions, String label, Runnable action) {
        Button button = new Button(actions.getContext());
        button.setText(label);
        button.setTextColor(Page.WHITE);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff26534d));
        button.setOnClickListener(v -> action.run());
        actions.addView(button);
    }

    void close() {
        try { windows.removeViewImmediate(panel); }
        catch (IllegalArgumentException alreadyRemoved) { /* Permission or display may have gone away. */ }
    }
}
