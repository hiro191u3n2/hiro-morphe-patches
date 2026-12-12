package hiro.berry;

import android.webkit.WebView;
import android.webkit.WebBackForwardList;
import android.webkit.WebHistoryItem;

/** A read-only test of the entries before the current one. Unknown state is never treated as a start page. */
public final class StartPageHistory {
    private StartPageHistory() {}
    private static final String START = "internal://start-page";

    private static boolean start(String url) {
        return START.equalsIgnoreCase(url) || (START + "/").equalsIgnoreCase(url);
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
            // Check every preceding entry. Never skip an ordinary page behind a start page.
            for (int i = current - 1; i >= 0; --i) {
                WebHistoryItem item = list.getItemAtIndex(i);
                if (item == null || !start(item.getUrl())) return false;
            }
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    /** Only a live, untouched start tab with no forward or back entries can stand in for an empty tab. */
    public static boolean emptyStart(WebView web) {
        if (web == null) return false;
        try {
            if (web.canGoBack() || web.canGoForward() || !start(web.getUrl())) return false;
            WebBackForwardList list = web.copyBackForwardList();
            return list != null && list.getSize() == 1 && list.getCurrentIndex() == 0
                    && list.getCurrentItem() != null && start(list.getCurrentItem().getUrl());
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
