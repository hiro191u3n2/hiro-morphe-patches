package hiro.berry;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.WebView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.WeakHashMap;

/**
 * UI-thread-only scheduling for Berry's plain-string loadUrl entry point.
 * Does not change WebView timers, process priority, media, requests or scripts.
 */
public final class TabPriority {
    private static final long MAX_DEFER_MS = 5000L;
    private static final long POLL_MS = 250L;
    private static final long RELEASE_SPACING_MS = 400L;
    private static final long BUSY_LIMIT_MS = 30000L;
    private static final String PENDING_KEY = "hiro.berry.priority.pending_get.v1";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<WebView, State> STATES = new WeakHashMap<WebView, State>();
    private static final ArrayList<Request> QUEUE = new ArrayList<Request>();
    private static WeakReference<WebView> foreground = new WeakReference<WebView>(null);
    private static boolean pumpScheduled;
    private static long lastBackgroundRelease;

    private TabPriority() {}

    /**
     * The join can be waiting for the first WebView access which would normally
     * happen AFTER the join. Post to the next main-loop turn so the coroutine can
     * suspend first. For an in-progress startup, give its own notification priority.
     */
    private static final class WebViewDeadline implements Runnable {
        static final WeakHashMap<StartupSignal, WebViewDeadline> current =
                new WeakHashMap<StartupSignal, WebViewDeadline>();
        private final WeakReference<StartupSignal> pending;
        // Keep both original recovery points measured from the initial suspension.
        private static final long EARLY_MS = 80L;
        private static final long SECOND_MS = 350L;
        private static final long DEADLINE_MS = 5000L;
        private final long deadline;
        private long secondCheck;
        private final Handler main;
        boolean retry;

        static void arm(StartupSignal owner, int phase, Handler main) {
            long now = SystemClock.uptimeMillis();
            WebViewDeadline next = new WebViewDeadline(owner, now + DEADLINE_MS, main);
            if (phase == 2 || phase == 3) next.secondCheck = now + SECOND_MS;
            WebViewDeadline old = current.put(owner, next);
            if (old != null) main.removeCallbacks(old);
            long first = phase == 4 ? now : now + EARLY_MS;
            if (!main.postAtTime(next, first)) current.remove(owner);
        }

        WebViewDeadline(StartupSignal owner, long deadline, Handler main) {
            pending = new WeakReference<StartupSignal>(owner);
            this.deadline = deadline;
            this.main = main;
        }

        @Override public void run() {
            StartupSignal owner = pending.get();
            if (owner == null || current.get(owner) != this) return;
            boolean early = SystemClock.uptimeMillis() < deadline;
            retry = false;
            owner.hiroReleaseWebViewWait(early);
            // The notification can synchronously resume and re-arm this same owner.
            if (current.get(owner) != this) return;
            if (early && retry) {
                // Only an unsuccessful probe may schedule another one. A delayed dispatch
                // or slow provider call can already have used the second check's time.
                long next = secondCheck;
                secondCheck = 0L;
                if (next > SystemClock.uptimeMillis() && main.postAtTime(this, next)) return;
                if (main.postAtTime(this, deadline)) return;
            }
            pending.clear();
            current.remove(owner);
        }
    }

    public static void watchWebViewWait(StartupSignal signal, int phase) {
        if (signal != null) WebViewDeadline.arm(signal, phase, MAIN);
    }

    /** Use the same provider entry point as Berry's cookie service. No cookie data is read. */
    public static boolean prepareWebView(StartupSignal owner) {
        WebViewDeadline ticket = WebViewDeadline.current.get(owner);
        if (ticket == null) return false;
        try {
            if (android.webkit.CookieManager.getInstance() != null)
                return WebViewDeadline.current.get(owner) == ticket;
        } catch (RuntimeException | LinkageError unavailable) {
            // Retry only at the remaining recovery points, never on a polling loop.
        }
        ticket.retry = true;
        return false;
    }

    private static final class State {
        boolean destroyed;
        boolean navigated;
        boolean loading;
        boolean requested;
        boolean touchDown;
        long loadStarted;
        long interaction;
    }

    private static final class Request {
        final WeakReference<WebView> view;
        final String url;
        final long queuedAt;
        Request(WebView view, String url, long now) {
            this.view = new WeakReference<WebView>(view);
            this.url = url;
            this.queuedAt = now;
        }
    }

    private static State state(WebView view) {
        State value = STATES.get(view);
        if (value == null) {
            value = new State();
            STATES.put(view, value);
        }
        return value;
    }

    private static boolean http(String url) {
        return url != null && (url.regionMatches(true, 0, "https://", 0, 8)
                || url.regionMatches(true, 0, "http://", 0, 7));
    }

    private static boolean empty(WebView view) {
        String current = view.getUrl();
        return current == null || current.length() == 0 || "about:blank".equals(current);
    }

    private static Request remove(WebView view) {
        Request found = null;
        for (Iterator<Request> it = QUEUE.iterator(); it.hasNext();) {
            Request request = it.next();
            WebView target = request.view.get();
            if (target == null || target == view) {
                it.remove();
                if (target == view) found = request;
            }
        }
        if (QUEUE.isEmpty() && pumpScheduled) {
            MAIN.removeCallbacks(PUMP);
            pumpScheduled = false;
        }
        return found;
    }

    private static boolean visible(WebView view) {
        return view != null && view.isAttachedToWindow() && view.isShown();
    }

    // A stale onResume callback alone does not prove that another tab is in front.
    private static boolean canWait(WebView view) {
        WebView active = foreground.get();
        return active != view && !visible(view) && visible(active) && foregroundBusy(view);
    }

    /** Defer only the first HTTP(S) navigation of a confirmed background tab. */
    public static void load(WebView view, String url) {
        State value = state(view);
        if (value.destroyed) return;
        // A script is not a replacement navigation. A later real navigation
        // still supersedes the queued GET through started() or the pump.
        if (url != null && url.regionMatches(true, 0, "javascript:", 0, 11)) {
            view.loadUrl(url);
            return;
        }
        value.navigated = true;
        Request previous = remove(view);
        // Never delay an existing document, JavaScript, internal page, or data URL.
        // A newly requested replacement supersedes the old queued URL.
        if (http(url) && canWait(view) && empty(view)) {
            long now = SystemClock.uptimeMillis();
            long enqueued = previous != null ? previous.queuedAt : now;
            QUEUE.add(new Request(view, url, enqueued));
            value.requested = true;
            schedule(POLL_MS);
            if (pumpScheduled) return;
            remove(view);
        }
        loadNow(view, url);
    }

    private static void loadNow(WebView view, String url) {
        State value = state(view);
        if (value.destroyed) return;
        value.requested = false;
        if (http(url)) {
            value.loading = true;
            value.loadStarted = SystemClock.uptimeMillis();
        }
        view.loadUrl(url);
    }

    /** Called after native onResume; selecting a queued tab starts it immediately. */
    public static void resumed(WebView view) {
        if (state(view).destroyed) return;
        foreground = new WeakReference<WebView>(view);
        Request request = remove(view);
        if (request != null) {
            state(view).requested = false;
            if (empty(view)) loadNow(view, request.url);
        }
        if (!QUEUE.isEmpty()) schedule(POLL_MS);
    }

    /** Called after native onPause; leaves playback and WebView timers untouched. */
    public static void paused(WebView view) {
        State value = state(view);
        value.touchDown = false;
        if (foreground.get() == view) foreground = new WeakReference<WebView>(null);
        if (!QUEUE.isEmpty()) schedule(POLL_MS);
    }

    /** Place at WebViewClient.onPageStarted entry. */
    public static void started(WebView view) {
        State value = state(view);
        if (value.destroyed) return;
        // Ignore a late about:blank callback from creation while a real URL is pending.
        if (pendingUrl(view) != null && empty(view)) return;
        // If a native navigation bypassed our entry point, it supersedes a pending GET.
        remove(view);
        value.requested = false;
        value.loading = true;
        value.loadStarted = SystemClock.uptimeMillis();
    }

    /** Place at WebViewClient.onPageFinished entry. */
    public static void finished(WebView view, String url) {
        State value = STATES.get(view);
        if (value != null && !value.destroyed) {
            String current = view.getUrl();
            if (url == null ? current == null : url.equals(current)) value.loading = false;
        }
        if (!QUEUE.isEmpty()) schedule(1L);
    }

    /** Place before stopLoading; prevents a deferred tab restarting after Stop. */
    public static void stopped(WebView view) {
        remove(view);
        State value = state(view);
        value.loading = false;
        value.requested = false;
        if (!QUEUE.isEmpty()) schedule(POLL_MS);
    }

    /** Place before destroy; requests hold weak references only. */
    public static void destroyed(WebView view) {
        remove(view);
        State value = state(view);
        value.destroyed = true;
        value.loading = false;
        value.requested = false;
        value.touchDown = false;
        if (foreground.get() == view) foreground = new WeakReference<WebView>(null);
        if (!QUEUE.isEmpty()) schedule(POLL_MS);
    }

    /** True while this Activity's active WebView is loading, touched or scrolling. */
    public static boolean foregroundBusy(WebView requester) {
        WebView active = foreground.get();
        if (active == null || requester == null || active.getContext() != requester.getContext()) return false;
        State value = STATES.get(active);
        if (value == null || value.destroyed) return false;
        long now = SystemClock.uptimeMillis();
        if (value.touchDown || (value.interaction > 0L && now - value.interaction < 650L)) return true;
        long elapsed = now - value.loadStarted;
        if (elapsed >= BUSY_LIMIT_MS) return false;
        // The small grace covers loadUrl returning before onPageStarted.
        if (value.loading && elapsed < 250L) return true;
        int progress = active.getProgress();
        return value.loading && progress >= 0 && progress < 100;
    }

    /** FrameLayout-based preview jobs use the active WebView in the same Activity. */
    public static boolean busyForPreview(View target) {
        WebView active = foreground.get();
        return target != null && active != null && target.getContext() == active.getContext()
                && foregroundBusy(active);
    }

    public static boolean isForeground(WebView view) {
        return foreground.get() == view;
    }

    /** Hook cx.dispatchTouchEvent before super; observes every touch without consuming it. */
    public static void touch(WebView view, MotionEvent event) {
        if (event == null) return;
        State value = state(view);
        value.interaction = SystemClock.uptimeMillis();
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) value.touchDown = true;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) value.touchDown = false;
    }

    /** Hook cx.onScrollChanged to cover flings after the finger has lifted. */
    public static void scroll(WebView view) {
        state(view).interaction = SystemClock.uptimeMillis();
    }

    public static long lastInteraction(WebView view) {
        State value = STATES.get(view);
        return value == null ? 0L : value.interaction;
    }

    public static boolean interacting(WebView view) {
        State value = STATES.get(view);
        return value != null && (value.touchDown || (value.interaction > 0L && SystemClock.uptimeMillis() - value.interaction < 650L));
    }

    public static String pendingUrl(WebView view) {
        for (Request request : QUEUE) if (request.view.get() == view) return request.url;
        return null;
    }

    /** Preserve a queued URL when Android saves/discards the native blank WebView. */
    public static void savePending(WebView view, Bundle bundle) {
        String pending = pendingUrl(view);
        if (pending == null) bundle.remove(PENDING_KEY);
        else bundle.putString(PENDING_KEY, pending);
    }

    /** Return true to skip native restoreState for a previously deferred plain GET. */
    public static boolean restorePending(WebView view, Bundle bundle) {
        if (bundle == null) return false;
        String pending;
        try { pending = bundle.getString(PENDING_KEY); }
        catch (RuntimeException invalidBundle) { return false; }
        if (!http(pending)) return false;
        // Returning false asks Berry to try native restore and then its older URL.
        // Never let that fallback replace a navigation chosen after this snapshot.
        State existing = state(view);
        if (existing.destroyed || existing.navigated || existing.loading || pendingUrl(view) != null || !empty(view)) return true;
        load(view, pending);
        return true;
    }

    /** Only after both of Berry's own restore paths failed and the tab has no URL. */
    public static boolean canRecoverEmpty(WebView view) {
        if (view == null) return false;
        State s = STATES.get(view);
        if (s != null && (s.destroyed || s.navigated || s.loading || s.requested)) return false;
        if (pendingUrl(view) != null) return false;
        try {
            String address = view.getUrl();
            return (address == null || address.length() == 0)
                    && view.getOriginalUrl() == null && !view.canGoBack() && !view.canGoForward();
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private static void schedule(long delay) {
        if (QUEUE.isEmpty() || pumpScheduled) return;
        pumpScheduled = MAIN.postDelayed(PUMP, delay);
    }

    private static final Runnable PUMP = new Runnable() {
        @Override public void run() {
            pumpScheduled = false;
            long now = SystemClock.uptimeMillis();
            Request release = null;
            WebView releaseView = null;
            for (Iterator<Request> it = QUEUE.iterator(); it.hasNext();) {
                Request request = it.next();
                WebView view = request.view.get();
                State value = view == null ? null : STATES.get(view);
                if (view == null || value == null || value.destroyed) {
                    it.remove();
                    continue;
                }
                // A navigation that bypassed load(String) supersedes the queued URL.
                if (!empty(view)) {
                    value.requested = false;
                    it.remove();
                    continue;
                }
                boolean selected = foreground.get() == view || visible(view);
                boolean eligible = selected || now - request.queuedAt >= MAX_DEFER_MS || !canWait(view);
                boolean spaced = selected || lastBackgroundRelease == 0L || now - lastBackgroundRelease >= RELEASE_SPACING_MS;
                if (eligible && spaced) {
                    it.remove();
                    release = request;
                    releaseView = view;
                    if (!selected) lastBackgroundRelease = now;
                    break;
                }
            }
            // Release outside iteration: loadUrl may synchronously invoke a client callback.
            if (release != null) loadNow(releaseView, release.url);
            if (!QUEUE.isEmpty()) schedule(POLL_MS);
        }
    };
}
