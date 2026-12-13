package app.hiro.tiktokfeed4813.runtime;

import android.view.View;
import android.view.ViewParent;

/**
 * Keep the feed overlay in place while the bottom tab clearance is lost for a frame.
 * The XML and the generated inflater both create this container before assigning its ID.
 */
public final class FeedPosition implements View.OnLayoutChangeListener, View.OnAttachStateChangeListener, Runnable {
    private static final int AREA = 0x7f0aa168;
    private static final int INFO = 0x7f0a8b4c;
    private final View overlay;
    private View lastParent;
    private int lastHeight, lastWidth, lastBottom, windowHeight;
    private int held;

    private FeedPosition(View view) { overlay = view; }

    public static void bind(View view) {
        FeedPosition state = new FeedPosition(view);
        view.addOnLayoutChangeListener(state);
        view.addOnAttachStateChangeListener(state);
    }

    // The optional transparent bar can remember an old negative adjustment
    // after the app has reset the recycled widget. Discard that stale entry before
    // the original writer checks it, so it can apply the requested lift immediately.
    public static void reconcile(java.util.Map<?,?> offsets, View layer, float wanted) {
        if (layer == null || offsets == null || !(wanted < 0f) || layer.getTranslationY() != 0f) return;
        Object previous = offsets.get(layer);
        if (previous instanceof Float && ((Float)previous).floatValue() == wanted) offsets.remove(layer);
    }

    @Override public void onLayoutChange(View v, int left, int top, int right, int bottom,
            int oldLeft, int oldTop, int oldRight, int oldBottom) {
        ViewParent owner = v.getParent();
        if (v.getId() != INFO || !(owner instanceof View) || ((View) owner).getId() != AREA) {
            reset();
            return;
        }
        View parent = (View) owner;
        int height = parent.getHeight(), width = parent.getWidth();
        boolean same = lastParent == parent && lastWidth == width && lastHeight == height;
        int window = v.getRootView().getHeight();
        // A temporary change to the widget root's own bottom margin also
        // moves its contents. Accept it only within the same video and window.
        boolean rootGrew = lastParent == parent && lastWidth == width && height > lastHeight
                && window > 0 && windowHeight == window
                && parent.getParent() instanceof View && ((View)parent.getParent()).getId() == 0x7f0a9ebb
                && Math.abs((height - lastHeight) - (bottom - oldBottom)) <= 1;
        int previous = lastBottom;
        windowHeight = window;
        lastParent = parent;
        lastHeight = height;
        lastWidth = width;
        lastBottom = bottom;
        // Duplicate layouts during the transient state must not rearm the timeout.
        if (held != 0) {
            if (same && bottom == previous && top == oldTop && left == oldLeft && right == oldRight) return;
            release();
            return;
        }
        if (!(same || rootGrew) || width <= 0 || height <= width || left != oldLeft || right != oldRight
                || top != oldTop || oldBottom != previous || oldBottom <= oldTop
                || v.getVisibility() != View.VISIBLE || v.getTranslationY() != 0f
                || v.getAnimation() != null || !v.isAttachedToWindow()) return;
        int drop = bottom - oldBottom;
        if (drop <= 0) return;
        float dp = v.getResources().getDisplayMetrics().density;
        // The normal tab gap is 47dp. Use measured displacement and allow for
        // display scaling and the small progress strip. Never impose a fixed inset.
        // Losing just the system navigation inset leaves the app's own
        // bottom tabs and sometimes a small strip above them.
        int gap = height - bottom;
        boolean nearEdge = Math.abs(gap) <= 10f * dp;
        boolean aboveTabs = gap >= 37f * dp && gap <= 60f * dp;
        if (drop < 34f * dp || drop > 62f * dp || !(nearEdge || aboveTabs)) return;
        held = drop;
        v.setTranslationY(-drop);
        v.postOnAnimationDelayed(this, 20L);
    }

    private void release() {
        if (held == 0) return;
        overlay.removeCallbacks(this);
        if (overlay.getTranslationY() == -held) overlay.setTranslationY(0f);
        held = 0;
    }

    private void reset() {
        release();
        lastParent = null;
        lastWidth = lastHeight = lastBottom = 0;
    }

    @Override public void run() { release(); }
    @Override public void onViewDetachedFromWindow(View v) { reset(); }
    @Override public void onViewAttachedToWindow(View v) { reset(); }
}
