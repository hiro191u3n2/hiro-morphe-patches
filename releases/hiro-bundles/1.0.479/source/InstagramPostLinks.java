package app.hiro.berry.links;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.verify.domain.DomainVerificationManager;
import android.content.pm.verify.domain.DomainVerificationUserState;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Pattern;

public final class InstagramPostLinks {
    private static final String INSTAGRAM = "com.instagram.android";
    private static final String GOOGLE = "www.google.com";
    private static final String SHARE = "share.google";
    private static final String SHARE_PREFIX = "https://share.google/";
    private static final String RELAY_PREFIX = "https://www.google.com/share.google";
    private static final WeakHashMap<WebView, PendingShare> pendingShares = new WeakHashMap<>();

    // Ordinary browsing should not compile Instagram or Google share patterns.
    private static final class InstagramPaths {
        static final Pattern POST = Pattern.compile("/(?:p|reel|tv)/[A-Za-z0-9_-]+/?");
        static final Pattern PROFILE = Pattern.compile("/[A-Za-z0-9._]{1,30}/?");
        static final Set<String> SITE_PATHS = new HashSet<>(Arrays.asList(
                "about", "accounts", "ads", "api", "audio", "challenge", "contact", "create",
                "developer", "developers", "direct", "directory", "download", "emails", "embed",
                "explore", "facebook", "graphql", "help", "legal", "linking", "nametag", "oauth",
                "p", "press", "privacy", "push", "qr", "reel", "reels", "session", "settings",
                "share", "static", "stories", "tags", "terms", "tv", "web", "_u", "robots.txt", "favicon.ico"));
    }

    private static final class ShareTokens {
        static final Pattern SHARE_TOKEN = Pattern.compile("[A-Za-z0-9_-]{1,256}");
        static final Pattern RESULT_TOKEN = Pattern.compile("[A-Za-z0-9_-]{1,4096}={0,2}");
    }

    private static final class PendingShare {
        final Uri source;
        final String token;
        final boolean relay;
        final long started = SystemClock.elapsedRealtime();

        PendingShare(Uri source, String token, boolean relay) {
            this.source = source;
            this.token = token;
            this.relay = relay;
        }
    }

    private InstagramPostLinks() {}

    private static boolean instagram(String authority) {
        return "www.instagram.com".equalsIgnoreCase(authority) || "instagram.com".equalsIgnoreCase(authority);
    }

    private static boolean google(String authority) {
        return GOOGLE.equalsIgnoreCase(authority) || "www.google.co.jp".equalsIgnoreCase(authority);
    }

    public static boolean allowsHandoff(WebView webView, WebResourceRequest request) {
        if (Build.VERSION.SDK_INT < 31 || !request.isForMainFrame()) return false;
        // Every main-frame navigation consumes old state, even a POST or unrelated URL.
        PendingShare pending = pendingShares.remove(webView);
        if (!"GET".equalsIgnoreCase(request.getMethod())) return false;
        Uri uri = request.getUrl();
        if (!request.isRedirect()) {
            if (!request.hasGesture()) return false;
            if (uri == null) return true; // selectedIntent will return null as before.
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            String authority = uri.getEncodedAuthority();
            if (instagram(authority)) return true;
            if (SHARE.equalsIgnoreCase(authority)) {
                rememberShare(webView, uri, authority);
                return true;
            }
            // This result only enables the optional Instagram fallback. Other hosts
            // cannot match instagramUrl(), so let Berry decide without a second pass.
            if (!google(authority)) return false;
            String path = uri.getEncodedPath();
            if ("/url".equals(path)) {
                String q = uri.getQueryParameter("q");
                if (q != null && ShareTokens.RESULT_TOKEN.matcher(q).matches()) {
                    pendingShares.put(webView, new PendingShare(uri, null, false));
                }
                return true;
            }
            if (GOOGLE.equalsIgnoreCase(authority) && "/share.google".equals(path)) {
                rememberShare(webView, uri, authority);
                return true;
            }
            return false;
        }
        if (pending != null && SystemClock.elapsedRealtime() - pending.started <= 60000L) {
            if (pending.token != null && !pending.relay && pending.token.equals(shareToken(uri, true))) {
                pendingShares.put(webView, new PendingShare(uri, pending.token, true));
                return false;
            }
            if (pending.token != null && googleImage(uri)) return instagramUrl(uri) != null;
            return uri != null && instagram(uri.getEncodedAuthority());
        }
        return request.hasGesture() && !googleImage(uri);
    }

    private static boolean googleImage(Uri uri) {
        return uri != null && "https".equalsIgnoreCase(uri.getScheme()) && google(uri.getEncodedAuthority())
                && "/imgres".equals(uri.getEncodedPath());
    }

    public static void browserLoad(WebView webView, String url) {
        pendingShares.remove(webView);
        // This cheap rejection never authorizes a handoff. The parsed URL and token must still match.
        if (url != null && (url.regionMatches(true, 0, SHARE_PREFIX, 0, SHARE_PREFIX.length())
                || url.regionMatches(true, 0, RELAY_PREFIX, 0, RELAY_PREFIX.length()))) {
            Uri uri = Uri.parse(url);
            rememberShare(webView, uri, uri.getEncodedAuthority());
        }
    }

    static Uri instagramUrl(Uri uri) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme())) return null;
        String authority = uri.getEncodedAuthority();
        if (google(authority)) {
            String path = uri.getEncodedPath();
            String target;
            if ("/imgres".equals(path)) {
                target = uri.getQueryParameter("imgrefurl");
            } else if ("/url".equals(path)) {
                target = uri.getQueryParameter("url");
                if (target == null) target = uri.getQueryParameter("q");
            } else {
                return null;
            }
            if (target == null) return null;
            uri = Uri.parse(target);
            if (!"https".equalsIgnoreCase(uri.getScheme())) return null;
            authority = uri.getEncodedAuthority();
        }
        if (!instagram(authority)) return null;
        String path = uri.getEncodedPath();
        if (path == null) return null;
        if (InstagramPaths.POST.matcher(path).matches()) return uri;
        if (!InstagramPaths.PROFILE.matcher(path).matches()) return null;
        String user = uri.getPathSegments().get(0);
        if (user.startsWith(".") || user.endsWith(".") || user.contains("..")
                || InstagramPaths.SITE_PATHS.contains(user.toLowerCase(Locale.ROOT))) return null;
        return uri;
    }

    public static void pageFinished(WebView webView, String url) {
        PendingShare pending = pendingShares.get(webView);
        if (pending == null || url == null) return;
        if (pending.source.toString().equals(url) ||
                (pending.token != null && pending.token.equals(shareToken(Uri.parse(url), pending.relay)))) {
            pendingShares.remove(webView);
        }
    }

    private static void rememberShare(WebView webView, Uri uri, String authority) {
        boolean relay = GOOGLE.equalsIgnoreCase(authority);
        if (!relay && !SHARE.equalsIgnoreCase(authority)) return;
        String token = shareToken(uri, relay);
        if (token != null) pendingShares.put(webView, new PendingShare(uri, token, relay));
    }

    private static String shareToken(Uri uri, boolean relay) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme())) return null;
        String authority = uri.getEncodedAuthority();
        String token;
        if (relay) {
            if (!GOOGLE.equalsIgnoreCase(authority) || !"/share.google".equals(uri.getEncodedPath())) return null;
            token = uri.getQueryParameter("q");
        } else {
            if (!SHARE.equalsIgnoreCase(authority)) return null;
            String path = uri.getEncodedPath();
            if (path == null || !path.startsWith("/")) return null;
            token = path.substring(1);
        }
        return token != null && ShareTokens.SHARE_TOKEN.matcher(token).matches() ? token : null;
    }

    public static void routeSelectedLink(Activity activity, Intent intent) {
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction())) return;
        ComponentName original = intent.getComponent();
        if (original != null ? !INSTAGRAM.equals(original.getPackageName())
                || !"com.instagram.url.UrlHandlerLauncherActivity".equals(original.getClassName())
                : !INSTAGRAM.equals(intent.getPackage())) return;
        try {
            Uri uri = instagramUrl(intent.getData());
            if (uri == null) return;
            PackageManager packages = activity.getPackageManager();
            if (!"456.0.0.53.78".equals(packages.getPackageInfo(INSTAGRAM, 0).versionName)) return;
            ComponentName target = new ComponentName(INSTAGRAM, "com.instagram.url.UrlHandlerActivity");
            // The explicit resolution already contains the target metadata. Never mutate the
            // original unless the system returns that exact public, unrestricted activity.
            Intent probe = new Intent(intent).setData(uri).setComponent(target);
            ResolveInfo resolved = packages.resolveActivity(probe, 0);
            ActivityInfo handler = resolved == null ? null : resolved.activityInfo;
            if (handler == null || !INSTAGRAM.equals(handler.packageName)
                    || !target.getClassName().equals(handler.name) || !handler.exported
                    || handler.permission != null || handler.applicationInfo == null
                    || !handler.applicationInfo.enabled) return;
            intent.setData(uri).setComponent(target);
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            // Leave Berry's original package or component in place.
        }
    }

    public static Intent selectedIntent(Activity activity, WebResourceRequest request, boolean allowed) {
        if (!allowed || Build.VERSION.SDK_INT < 31 || !"GET".equalsIgnoreCase(request.getMethod())
                || activity.isFinishing() || activity.isDestroyed()) return null;
        try {
            Uri uri = instagramUrl(request.getUrl());
            if (uri == null) return null;
            DomainVerificationManager domains = activity.getSystemService(DomainVerificationManager.class);
            if (domains == null) return null;
            DomainVerificationUserState state = domains.getDomainVerificationUserState(INSTAGRAM);
            if (state == null || !state.isLinkHandlingAllowed()) return null;
            Integer selected = state.getHostToStateMap().get(uri.getHost().toLowerCase(Locale.ROOT));
            if (selected == null || (selected != DomainVerificationUserState.DOMAIN_STATE_SELECTED
                    && selected != DomainVerificationUserState.DOMAIN_STATE_VERIFIED)) return null;
            Intent intent = new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
                    .setPackage(INSTAGRAM);
            ResolveInfo resolved = activity.getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (resolved != null && resolved.activityInfo != null && resolved.activityInfo.exported
                    && INSTAGRAM.equals(resolved.activityInfo.packageName)) return intent;
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            // Let Berry handle it.
        }
        return null;
    }
}
