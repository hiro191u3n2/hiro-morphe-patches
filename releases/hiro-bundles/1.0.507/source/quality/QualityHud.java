package app.hiro.mxplay;

import android.app.Activity;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.concurrent.Callable;

/** A passive, activity-local playback readout. All access is on the UI thread. */
final class QualityHud extends TextView implements Runnable {
    // Leave room for the comparison legend and a wrapped detail line on portrait screens.
    private static final int MAX_LINES=9;
    private static WeakReference<QualityHud> active = new WeakReference<>(null);
    private final Activity owner;
    private final int margin;
    private Callable<String> reader;
    private String previous;
    private boolean ticking;

    private QualityHud(Activity screen) {
        super(screen);
        owner = screen;
        float dp = getResources().getDisplayMetrics().density;
        margin = Math.round(10 * dp);
        GradientDrawable plate = new GradientDrawable();
        plate.setColor(0xB8000000);
        plate.setCornerRadius(7 * dp);
        setBackground(plate);
        int x = Math.round(9 * dp), y = Math.round(6 * dp);
        setPadding(x, y, x, y);
        setGravity(Gravity.TOP | Gravity.LEFT);
        setTextDirection(TEXT_DIRECTION_LTR);
        setTextColor(0xFFF4F6FA);
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        setIncludeFontPadding(false);
        setLineSpacing(dp, 1f);
        setMaxLines(MAX_LINES);
        setEllipsize(TextUtils.TruncateAt.END);
        setAutoLinkMask(0);
        setTextIsSelectable(false);
        setClickable(false);
        setLongClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
        setSaveEnabled(false);
        setVisibility(INVISIBLE);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) { return false; }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) { return false; }

    static void update(Activity owner, boolean enabled, Callable<String> reader) {
        if (owner == null || Looper.myLooper() != Looper.getMainLooper()) return;
        QualityHud hud = active.get();
        try {
            if (!enabled || reader == null || owner.isFinishing() || owner.isDestroyed()) {
                if (hud != null && hud.owner == owner) hud.release();
                return;
            }
            View root = owner.getWindow().getDecorView();
            if (!(root instanceof FrameLayout)) return;
            if (hud != null && (hud.owner != owner || hud.getParent() != root)) {
                hud.release();
                hud = null;
            }
            if (hud == null) {
                hud = new QualityHud(owner);
                active = new WeakReference<>(hud);
                FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP | Gravity.LEFT);
                ((FrameLayout) root).addView(hud, params);
            }
            hud.reader = reader;
            hud.start();
        } catch (RuntimeException | LinkageError ignored) {
            if (hud != null && hud.owner == owner) hud.release();
        }
    }

    private void start() {
        if (!ticking && reader != null && isAttachedToWindow() && getWindowVisibility() == VISIBLE) {
            ticking = true;
            if (!post(this)) release();
        }
    }

    private void suspend() {
        ticking = false;
        removeCallbacks(this);
        setVisibility(INVISIBLE);
    }

    private void release() {
        if (active.get() == this) active.clear();
        reader = null;
        try {
            suspend();
            if (getParent() instanceof ViewGroup) ((ViewGroup)getParent()).removeView(this);
        } catch (RuntimeException | LinkageError ignored) {
            // A window in teardown can already be removing its children.
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        start();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) start();
        else suspend();
    }

    @Override protected void onDetachedFromWindow() {
        reader = null;
        suspend();
        super.onDetachedFromWindow();
    }

    // Read insets on the same tick as the stats. The host owns its insets listener.
    private void position() {
        WindowInsets insets = getRootWindowInsets();
        Insets edge = insets == null ? Insets.NONE : insets.getInsets(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams)getLayoutParams();
        int left = margin + edge.left, top = margin + edge.top;
        int right = margin + edge.right, bottom = margin + edge.bottom;
        if (p.leftMargin != left || p.topMargin != top ||
                p.rightMargin != right || p.bottomMargin != bottom) {
            p.setMargins(left, top, right, bottom);
            setLayoutParams(p);
        }
    }

    private static SpannableString color(String text) {
        SpannableString result = new SpannableString(text);
        int from = 0;
        for (int n = 0; n < MAX_LINES && from < text.length(); ++n) {
            int end = text.indexOf('\n', from);
            if (end < 0) end = text.length();
            boolean thermal = text.startsWith("温度制限　", from);
            if (n>=2 && !thermal) { from=end+1; continue; }
            String line = text.substring(from, end);
            int rgb = thermal ? (line.endsWith("高温") ? 0xFFFF9A93 :
                    line.endsWith("中程度") ? 0xFFFFD288 :
                    line.endsWith("軽度") ? 0xFFA8DDFF : 0xFFD1D7DF) :
                    line.contains("停止") ? 0xFFFF9A93 :
                    line.contains("待機") || line.contains("計測中") ? 0xFFFFD288 :
                    line.contains("オフ") ? 0xFFD1D7DF :
                    line.contains("有効") || line.contains("動作中") ? 0xFF8EEDB2 : 0;
            if (rgb != 0) result.setSpan(new ForegroundColorSpan(rgb), from, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            from = end + 1;
        }
        return result;
    }

    @Override public void run() {
        if (!ticking || reader == null) return;
        try {
            if (active.get() != this || owner.isFinishing() || owner.isDestroyed() ||
                    owner.isInPictureInPictureMode() || !isAttachedToWindow()) {
                release();
                return;
            }
            String text = reader.call();
            if (!ticking || reader == null || active.get() != this) return;
            if (text == null || text.isEmpty()) {
                release();
                return;
            }
            position();
            if (!text.equals(previous)) {
                setText(color(text));
                previous = text;
            }
            setVisibility(VISIBLE);
            if (!postDelayed(this, 1000L)) release();
        } catch (Exception | LinkageError ignored) {
            release();
        }
    }
}
