package app.hiro.yahooforecastexpand.runtime;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** Called only by the home forecast observer, adapter and the card's existing UI-thread toggle. */
public final class HourlyState {
    private static final int FRAME = 0x7f0904cf;
    private static final int BUTTON = 0x7f090275;
    private static final int HINT = 0x7f0906ad;
    private static final int EXPANDED = 0x7f0704db;
    private static final int COLLAPSED = 0x7f0704d9;
    private static final int ARROW_UP = 0x7f08020f;
    private static final int ARROW_DOWN = 0x7f08020e;

    private static final WeakHashMap<Object, HourlyState> screens = new WeakHashMap<>();
    private static final WeakHashMap<View, HourlyState> cards = new WeakHashMap<>();

    private boolean expanded = true;
    private WeakReference<View> current;
    private WeakReference<ValueAnimator> running;

    private HourlyState() {}

    private static HourlyState find(Object adapter) {
        HourlyState state = screens.get(adapter);
        if (state == null) {
            state = new HourlyState();
            screens.put(adapter, state);
        }
        return state;
    }

    public static void attach(Object adapter, View card) {
        HourlyState state = find(adapter);
        HourlyState previous = cards.put(card, state);
        if (previous != null && previous != state && previous.owns(card)) {
            previous.cancel();
            previous.current = null;
        }
        if (!state.owns(card)) {
            state.cancel();
            state.current = new WeakReference<>(card);
        }
        ValueAnimator animation = state.running == null ? null : state.running.get();
        if (animation == null || !animation.isRunning()) state.apply(card);
    }

    public static void resume(Object adapter) {
        HourlyState state = find(adapter);
        state.expanded = true;
        state.cancel();
        View card = state.current == null ? null : state.current.get();
        if (card != null && cards.get(card) == state) state.apply(card);
    }

    public static void open(ValueAnimator animation, View card) {
        start(animation, card, true);
    }

    public static void close(ValueAnimator animation, View card) {
        start(animation, card, false);
    }

    private static void start(ValueAnimator animation, View card, boolean expanded) {
        HourlyState state = cards.get(card);
        if (state != null && state.owns(card)) {
            state.cancel();
            state.expanded = expanded;
            state.running = new WeakReference<>(animation);
        }
        animation.start();
    }

    private boolean owns(View card) {
        return current != null && current.get() == card;
    }

    private void cancel() {
        ValueAnimator previous = running == null ? null : running.get();
        running = null;
        if (previous != null && previous.isStarted()) previous.cancel();
    }

    private void apply(View card) {
        View frame = card.findViewById(FRAME);
        ImageView arrow = card.findViewById(BUTTON);
        if (frame == null || arrow == null) return;
        ViewGroup.LayoutParams params = frame.getLayoutParams();
        int height = frame.getResources().getDimensionPixelSize(expanded ? EXPANDED : COLLAPSED);
        if (params != null && params.height != height) {
            params.height = height;
            frame.setLayoutParams(params);
        }
        arrow.setImageResource(expanded ? ARROW_UP : ARROW_DOWN);
        if (expanded) {
            View hint = card.findViewById(HINT);
            if (hint != null) hint.setVisibility(View.GONE);
        }
    }
}
