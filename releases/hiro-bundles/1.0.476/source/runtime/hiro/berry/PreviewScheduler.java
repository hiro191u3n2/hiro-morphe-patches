package hiro.berry;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import java.util.WeakHashMap;

/** Schedules only Berry's automatic post-load thumbnail runnable, never user screenshots. */
public final class PreviewScheduler {
    private static final long INITIAL_DELAY_MS = 750;
    private static final long INPUT_QUIET_MS = 500;
    private static final long MAX_PENDING_MS = 20000;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<View, Pending> PENDING = new WeakHashMap<>();
    private static Runnable executing;
    private static long lastInteraction;
    private static boolean touching;

    private PreviewScheduler() {}

    public static void touch(MotionEvent event) {
        if (event == null) return;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) touching = true;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) touching = false;
        lastInteraction = SystemClock.uptimeMillis();
    }

    public static void scroll() {
        lastInteraction = SystemClock.uptimeMillis();
    }

    /** Called at the start of g60.run for its two thumbnail cases only. */
    public static boolean defer(View target, Runnable original) {
        if (executing == original) return false;
        if (target == null || original == null) return false;
        Pending previous = PENDING.remove(target);
        if (previous != null) previous.cancel();
        if (!target.isAttachedToWindow() || !target.isShown()) return true;
        Pending pending = new Pending(target, original);
        PENDING.put(target, pending);
        target.addOnAttachStateChangeListener(pending);
        MAIN.postDelayed(pending, INITIAL_DELAY_MS);
        return true;
    }

    private static final class Pending implements Runnable, View.OnAttachStateChangeListener {
        private View target;
        private Runnable original;
        private final long created = SystemClock.uptimeMillis();

        Pending(View target, Runnable original) {
            this.target = target;
            this.original = original;
        }

        void cancel() {
            MAIN.removeCallbacks(this);
            View view = target;
            if (view != null) {
                view.removeOnAttachStateChangeListener(this);
                if (PENDING.get(view) == this) PENDING.remove(view);
            }
            target = null;
            original = null;
        }

        @Override public void run() {
            View view = target;
            if (view == null) return;
            long now = SystemClock.uptimeMillis();
            if (!view.isAttachedToWindow() || !view.isShown() || !view.hasWindowFocus()
                    || now - created >= MAX_PENDING_MS) {
                cancel();
                return;
            }
            long remaining = INPUT_QUIET_MS - (now - lastInteraction);
            if (touching || remaining > 0 || TabPriority.busyForPreview(view)) {
                MAIN.postDelayed(this, Math.max(250, remaining));
                return;
            }
            Runnable task = original;
            cancel();
            executing = task;
            try {
                // Original w/Q checks and bitmap reuse are retained in the stock runnable.
                task.run();
            } finally {
                executing = null;
            }
        }

        @Override public void onViewAttachedToWindow(View view) {}
        @Override public void onViewDetachedFromWindow(View view) { cancel(); }
    }
}
