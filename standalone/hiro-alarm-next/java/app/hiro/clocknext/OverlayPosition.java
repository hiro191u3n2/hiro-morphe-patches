package app.hiro.clocknext;

import android.content.SharedPreferences;
import android.graphics.Insets;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.WindowMetrics;

/** Right and top offsets are relative to the area available to the entire floating timer. */
final class OverlayPosition extends GestureDetector.SimpleOnGestureListener implements View.OnTouchListener {
    private static final String RIGHT = "timer_overlay_right", TOP = "timer_overlay_top";
    private final View view;
    private final WindowManager windows;
    private final WindowManager.LayoutParams layout;
    private final GestureDetector gestures;
    private final SharedPreferences prefs;
    private final int defaultRight, defaultTop;
    private int maxRight, maxTop, initialRight, initialTop;
    private float downX, downY;
    private boolean dragging, cancelled;

    OverlayPosition(View view, WindowManager windows, WindowManager.LayoutParams layout) {
        this.view = view;
        this.windows = windows;
        this.layout = layout;
        this.defaultRight = layout.x;
        this.defaultTop = layout.y;
        prefs = Timetable.prefs(view.getContext());
        gestures = new GestureDetector(view.getContext(), this);
        gestures.setOnDoubleTapListener(null);
        view.setOnTouchListener(this);
        view.addOnLayoutChangeListener((v,l,t,r,b,oldL,oldT,oldR,oldB) -> {
            if ((r-l != oldR-oldL || b-t != oldB-oldT) && !dragging) restore();
        });
    }

    private void readBounds() {
        WindowMetrics area = windows.getCurrentWindowMetrics();
        Insets insets = area.getWindowInsets().getInsetsIgnoringVisibility(layout.getFitInsetsTypes());
        maxRight = Math.max(0, area.getBounds().width() - insets.left - insets.right - view.getWidth());
        maxTop = Math.max(0, area.getBounds().height() - insets.top - insets.bottom - view.getHeight());
    }

    private void restore() {
        readBounds();
        java.util.Map<String,?> saved=prefs.getAll();
        moveTo(offset(saved.get(RIGHT), maxRight, defaultRight), offset(saved.get(TOP), maxTop, defaultTop));
    }

    private static int offset(Object value, int maximum, int fallback) {
        if (!(value instanceof Float)) return fallback;
        float fraction=(Float)value;
        return fraction >= 0 && fraction <= 1 ? Math.round(fraction * maximum) : fallback;
    }

    private void moveTo(int right, int top) {
        right = Math.max(0, Math.min(maxRight, right));
        top = Math.max(0, Math.min(maxTop, top));
        if (layout.x == right && layout.y == top) return;
        layout.x = right;
        layout.y = top;
        windows.updateViewLayout(view, layout);
    }

    @Override public boolean onDown(MotionEvent event) {
        readBounds();
        initialRight = layout.x;
        initialTop = layout.y;
        downX = event.getRawX();
        downY = event.getRawY();
        return true;
    }

    @Override public void onLongPress(MotionEvent event) {
        if (!view.isShown() || !view.isAttachedToWindow()) return;
        dragging = true;
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    @Override public boolean onSingleTapUp(MotionEvent event) {
        return view.performClick();
    }

    @Override public boolean onTouch(View v, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            dragging = false;
            cancelled = false;
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            gestures.onTouchEvent(cancel);
            cancel.recycle();
            if (dragging) restore();
            dragging = false;
            cancelled = true;
        }
        if (cancelled) return true;
        gestures.onTouchEvent(event);
        if (dragging && (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP)) {
            moveTo(initialRight - Math.round(event.getRawX() - downX),
                    initialTop + Math.round(event.getRawY() - downY));
            if (action == MotionEvent.ACTION_UP) {
                prefs.edit().putFloat(RIGHT, maxRight == 0 ? 0 : (float)layout.x / maxRight)
                        .putFloat(TOP, maxTop == 0 ? 0 : (float)layout.y / maxTop).apply();
                dragging = false;
            }
        } else if (dragging && action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            restore();
        }
        return true;
    }
}
