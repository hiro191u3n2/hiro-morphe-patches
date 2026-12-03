package app.zipper.knot;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

final class ShortcutRegistration implements Application.ActivityLifecycleCallbacks {
    static final String ID = "knot_end_line_call";
    private static final String STORE = "knot_gesture_shortcut";
    private static final String TOKEN = CallShortcutActivity.TOKEN;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Runnable refresh = () -> {
        Context ctx = SettingsStore.getContext();
        if (ctx == null) return;
        try { publish(ctx, CallShortcut.enabled()); }
        catch (RuntimeException e) { Knot.log("Knot: could not update the call shortcut", e); }
    };
    private static Application attachedApplication;

    static void start() {
        // Knot may initialize during attachBaseContext, before getApplicationContext() is ready.
        main.postAtFrontOfQueue(() -> attach(0));
    }

    private static void attach(int attempt) {
        Context host = SettingsStore.getContext();
        Context app = host instanceof Application ? host : host == null ? null : host.getApplicationContext();
        if (app instanceof Application) {
            if (attachedApplication != app) {
                ((Application) app).registerActivityLifecycleCallbacks(new ShortcutRegistration());
                attachedApplication = (Application) app;
            }
            schedule();
        } else if (attempt < 10) {
            main.postDelayed(() -> attach(attempt + 1), 100);
        }
    }

    static void schedule() {
        main.removeCallbacks(refresh);
        main.postDelayed(refresh, 200);
    }

    static boolean authorized(Context ctx, Intent intent) {
        String token = ctx.getSharedPreferences(STORE, Context.MODE_PRIVATE).getString(TOKEN, null);
        return token != null && token.equals(intent.getStringExtra(TOKEN));
    }

    private static synchronized String token(Context ctx) {
        SharedPreferences store = ctx.getSharedPreferences(STORE, Context.MODE_PRIVATE);
        String token = store.getString(TOKEN, null);
        if (token != null) return token;
        token = UUID.randomUUID().toString();
        if (!store.edit().putString(TOKEN, token).commit()) throw new IllegalStateException("Shortcut could not be saved");
        return token;
    }

    private static ComponentName launcher(Context ctx) {
        Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
        return launch == null ? null : launch.getComponent();
    }

    static ShortcutInfo build(Context ctx) {
        Intent run = new Intent(CallShortcut.RUN).setClassName(ctx, CallShortcut.RUNNER)
                .putExtra(TOKEN, token(ctx)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                        | Intent.FLAG_ACTIVITY_NO_HISTORY | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        ShortcutInfo.Builder b = new ShortcutInfo.Builder(ctx, ID).setShortLabel(CallShortcut.label()).setRank(0)
                .setIcon(Icon.createWithResource(ctx, ctx.getApplicationInfo().icon)).setIntent(run);
        ComponentName activity = launcher(ctx);
        if (activity != null) b.setActivity(activity);
        return b.build();
    }

    static void publish(Context ctx, boolean enabled) {
        ShortcutManager manager = ctx.getSystemService(ShortcutManager.class);
        if (manager == null) return;
        List<String> ids = Collections.singletonList(ID);
        List<ShortcutInfo> dynamic = manager.getDynamicShortcuts();
        ShortcutInfo own = find(dynamic);
        ShortcutInfo pin = find(manager.getPinnedShortcuts());
        if (!enabled) {
            if (own != null) manager.removeDynamicShortcuts(ids);
            if (pin != null && pin.isEnabled()) manager.disableShortcuts(ids);
            return;
        }
        if (pin != null && !pin.isEnabled()) manager.enableShortcuts(ids);
        ComponentName activity = launcher(ctx);
        if (current(own, ctx, activity)) return;
        if (manager.isRateLimitingActive()) return;
        if (own == null && pin != null && !current(pin, ctx, activity))
            manager.updateShortcuts(Collections.singletonList(build(ctx)));
        // A pin can also be created when LINE has used all of its dynamic/manifest slots.
        if (own == null) {
            int used = 0;
            for (ShortcutInfo item : dynamic) if (Objects.equals(activity, item.getActivity())) used++;
            for (ShortcutInfo item : manager.getManifestShortcuts()) if (Objects.equals(activity, item.getActivity())) used++;
            if (used >= manager.getMaxShortcutCountPerActivity()) return;
        }
        manager.addDynamicShortcuts(Collections.singletonList(build(ctx)));
    }

    private static boolean current(ShortcutInfo item, Context ctx, ComponentName activity) {
        return item != null && item.isEnabled() && Objects.equals(item.getActivity(), activity)
                && item.getShortLabel() != null && CallShortcut.label().contentEquals(item.getShortLabel())
                && item.getIntent() != null && authorized(ctx, item.getIntent());
    }

    private static ShortcutInfo find(List<ShortcutInfo> shortcuts) {
        for (ShortcutInfo s : shortcuts) if (ID.equals(s.getId())) return s;
        return null;
    }

    static void requestPin(Context ctx) {
        if (!CallShortcut.enabled()) {
            Toast.makeText(ctx, "先に「LINE通話を終了」をオンにしてください", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            ShortcutManager m = ctx.getSystemService(ShortcutManager.class);
            if (m != null && m.isRequestPinShortcutSupported()) {
                ShortcutInfo pin = find(m.getPinnedShortcuts());
                if (pin != null && !pin.isEnabled()) m.enableShortcuts(Collections.singletonList(ID));
                if (m.requestPinShortcut(build(ctx), null)) return;
            }
            Toast.makeText(ctx, "現在のホームアプリはショートカットの追加に対応していません", Toast.LENGTH_LONG).show();
        } catch (RuntimeException e) {
            Knot.log("Knot: could not request a pinned call shortcut", e);
            Toast.makeText(ctx, "ホーム画面に追加できませんでした。LINEを開き直してお試しください", Toast.LENGTH_LONG).show();
        }
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) {
        // Keep the stock NoDisplay Activity on its normal finish path if the host uses a custom Instrumentation.
        if (CallShortcut.RUNNER.equals(activity.getClass().getName()) && state == null
                && CallShortcut.RUN.equals(activity.getIntent().getAction()))
            CallShortcutActivity.runShortcut(activity);
    }
    @Override public void onActivityResumed(Activity a) { schedule(); }
    @Override public void onActivityStopped(Activity a) { schedule(); }
    @Override public void onActivityStarted(Activity a) { }
    @Override public void onActivityPaused(Activity a) { }
    @Override public void onActivitySaveInstanceState(Activity a, Bundle state) { }
    @Override public void onActivityDestroyed(Activity a) { }
}
