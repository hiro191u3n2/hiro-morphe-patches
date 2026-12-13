package hiro.berry;

import android.webkit.WebView;
import android.webkit.WebBackForwardList;
import android.webkit.WebHistoryItem;

/** Analyze a snapshot on the UI thread. Never clear history or manufacture a Back event. */
public final class StartPageHistory {
    private static final String START = "internal://start-page";
    private static final String BLANK = "about:blank";
    public final String url;
    public final int offset;

    private StartPageHistory(String url, int offset) {
        this.url = url;
        this.offset = offset;
    }

    public static boolean candidate(String url) {
        return START.equalsIgnoreCase(url) || (START + "/").equalsIgnoreCase(url)
                || BLANK.equalsIgnoreCase(url);
    }

    private static boolean start(WebHistoryItem item) {
        if (item == null) return false;
        String url = item.getUrl();
        if (!candidate(url)) return false;
        // A blocked request, a fragment and an ordinary URL redirected to a blank page are not home.
        if (!BLANK.equalsIgnoreCase(url)) return true;
        String original = item.getOriginalUrl();
        return original == null || BLANK.equalsIgnoreCase(original);
    }

    public static boolean atRoot(WebView web) {
        if (web == null) return false;
        try {
            boolean back = web.canGoBack();
            WebBackForwardList list = web.copyBackForwardList();
            if (list == null) return false;
            int current = list.getCurrentIndex();
            if (current < 0 || current >= list.getSize() || list.getCurrentItem() == null) return false;
            if (current == 0) return !back;
            for (int i = current - 1; i >= 0; --i) {
                if (!start(list.getItemAtIndex(i))) return false;
            }
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    /** Return a native relative navigation target only across a contiguous run of placeholders. */
    public static StartPageHistory previous(WebView web) {
        if (web == null) return null;
        try {
            WebBackForwardList list = web.copyBackForwardList();
            if (list == null) return null;
            int current = list.getCurrentIndex();
            if (current < 2 || current >= list.getSize() || list.getCurrentItem() == null) return null;
            for (int i = current - 1; i >= 0; --i) {
                WebHistoryItem item = list.getItemAtIndex(i);
                if (start(item)) continue;
                if (i == current - 1 || item == null) return null;
                String url = item.getUrl();
                int offset = i - current;
                if (url == null || !(url.regionMatches(true, 0, "https://", 0, 8)
                        || url.regionMatches(true, 0, "http://", 0, 7))
                        || !web.canGoBackOrForward(offset)) return null;
                return new StartPageHistory(url, offset);
            }
        } catch (RuntimeException unavailable) {
            return null;
        }
        return null;
    }

    public static boolean emptyStart(WebView web) {
        if (web == null) return false;
        try {
            if (web.canGoBack() || web.canGoForward() || !candidate(web.getUrl())) return false;
            WebBackForwardList list = web.copyBackForwardList();
            return list != null && list.getSize() == 1 && list.getCurrentIndex() == 0
                    && start(list.getCurrentItem());
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
