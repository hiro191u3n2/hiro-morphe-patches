package app.hiro.clock;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.PowerManager;
import android.view.Display;
import java.text.DateFormat;
import java.util.Date;

// Observe only the start of a timed alarm that rang while locked, off, or dozing.
final class AlarmScreenWake {
    static final String RESULT = "lastScreenWake";
    private final RingService service;
    private final Alarm alarm;
    private final NotificationManager manager;
    private final String timestamp;
    private final String initialDisplay;
    private String requests = "全画面通知を送信";
    private boolean watching;
    private boolean sawScreenOn;

    AlarmScreenWake(RingService service, Alarm alarm) {
        this.service = service;
        this.alarm = alarm;
        manager = service.getSystemService(NotificationManager.class);
        timestamp = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(new Date(alarm.ringing));
        initialDisplay = displayDescription();
    }

    private static int displayState(Context c) {
        Display display = c.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        return display == null ? Display.STATE_UNKNOWN : display.getState();
    }

    static boolean asleep(Context c) {
        if (!c.getSystemService(PowerManager.class).isInteractive()) return true;
        int state = displayState(c);
        return state == Display.STATE_OFF || state == Display.STATE_DOZE ||
                state == Display.STATE_DOZE_SUSPEND || state == Display.STATE_ON_SUSPEND;
    }

    private String displayDescription() {
        int state = displayState(service);
        boolean ambient = state == Display.STATE_DOZE || state == Display.STATE_DOZE_SUSPEND;
        String display = ambient ? "常時表示（AOD）" : asleep(service) ? "画面オフ" : "画面オン";
        boolean locked = service.getSystemService(KeyguardManager.class).isKeyguardLocked();
        return display + (locked ? "・ロック中" : "・ロック解除");
    }

    private final BroadcastReceiver displayChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                sawScreenOn = true;
                confirmVisible();
            } else if (sawScreenOn) {
                finish("点灯後に画面がオフになったため、再表示を終了");
            }
        }
    };

    void start(boolean checkLockScreen) {
        if (!checkLockScreen) {
            save("端末が画面オン・ロック解除と報告したため、点灯の再試行は対象外");
            return;
        }
        watching = true;
        sawScreenOn = !asleep(service);
        IntentFilter changes = new IntentFilter(Intent.ACTION_SCREEN_ON);
        changes.addAction(Intent.ACTION_SCREEN_OFF);
        service.registerReceiver(displayChanges, changes, Context.RECEIVER_NOT_EXPORTED);
        save("停止画面の表示を確認中");
        service.handler.postDelayed(retryNotification, 1500);
        service.handler.postDelayed(retryActivity, 3500);
        service.handler.postDelayed(deadline, 7500);
    }

    boolean watching() { return watching; }

    boolean confirmVisible() {
        if (!watching) return false;
        Page page = Page.foreground();
        if (page instanceof RingActivity && ((RingActivity)page).shows(alarm.id, alarm.ringing) && !asleep(service)) {
            finish("点灯した画面で停止ボタンの表示を確認");
            return true;
        }
        return false;
    }

    private String restriction() {
        if (!manager.areNotificationsEnabled()) return "アプリの通知がオフ";
        if (Build.VERSION.SDK_INT >= 34 && !manager.canUseFullScreenIntent()) return "全画面通知が未許可";
        NotificationChannel channel = manager.getNotificationChannel(RingService.CHANNEL);
        if (channel == null || channel.getImportance() < NotificationManager.IMPORTANCE_HIGH)
            return "アラームの通知カテゴリがオフ、または重要度が低い";
        if (channel.getLockscreenVisibility() == Notification.VISIBILITY_SECRET) return "ロック画面の通知が非表示";
        if (manager.getCurrentInterruptionFilter() == NotificationManager.INTERRUPTION_FILTER_NONE)
            return "サイレントモードですべての割り込みを停止中";
        return "";
    }

    private boolean needsRetry() {
        if (!watching || confirmVisible()) return false;
        Alarm live = Timetable.occurrence(service, alarm.id);
        if (service.current != alarm || live == null || live.ringing != alarm.ringing) {
            finish("アラームが終了");
            return false;
        }
        String reason = restriction();
        if (!reason.isEmpty()) {
            finish("停止画面の再表示を見送り（" + reason + "）");
            return false;
        }
        return true;
    }

    // SystemUI evaluates a new notification for full-screen presentation. A change to
    // the music status on the existing notification is just a silent update.
    private final Runnable retryNotification = this::requestNotification;
    private void requestNotification() {
        if (!needsRetry()) return;
        try {
            service.repostAlarmScreen();
            requests += " → 全画面通知を再送";
        } catch (RuntimeException failure) {
            requests += " → 通知再送に失敗（" + failure.getClass().getSimpleName() + "）";
        }
    }

    private final Runnable retryActivity = this::requestActivity;
    private void requestActivity() {
        if (!needsRetry() || !RingService.showOverApps(service) ||
                manager.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL) return;
        try {
            service.startActivity(RingService.ringIntent(service, alarm));
            requests += " → 停止画面の起動を要求";
        } catch (RuntimeException failure) {
            requests += " → 画面起動に失敗（" + failure.getClass().getSimpleName() + "）";
        }
    }

    private final Runnable deadline = () -> {
        if (needsRetry()) finish("7.5秒以内に停止画面の表示を確認できず");
    };

    void finish(String result) {
        if (!watching) return;
        watching = false;
        service.unregisterReceiver(displayChanges);
        service.handler.removeCallbacks(retryNotification);
        service.handler.removeCallbacks(retryActivity);
        service.handler.removeCallbacks(deadline);
        save(result);
        service.flushMusicNotice();
    }

    private String postedNotification() {
        try {
            for (android.service.notification.StatusBarNotification entry : manager.getActiveNotifications()) {
                if (entry.getId() == RingService.NOTICE || entry.getId() == RingService.RETRIED_NOTICE)
                    return entry.getNotification().fullScreenIntent == null ? "全画面指定なし" : "全画面指定あり";
            }
            return "通知を確認できず";
        } catch (RuntimeException unavailable) {
            return "取得できず";
        }
    }

    private String interruptionMode() {
        switch (manager.getCurrentInterruptionFilter()) {
            case NotificationManager.INTERRUPTION_FILTER_ALL: return "通常";
            case NotificationManager.INTERRUPTION_FILTER_ALARMS: return "アラームのみ";
            case NotificationManager.INTERRUPTION_FILTER_PRIORITY: return "優先のみ";
            case NotificationManager.INTERRUPTION_FILTER_NONE: return "割り込みなし";
            default: return "不明";
        }
    }

    private void save(String result) {
        String text = timestamp + "\n" + result + "\n\n鳴り始め　" + initialDisplay +
                "\n確認時　" + displayDescription() + "\n" + requests +
                "\nシステムの通知　" + postedNotification() + "\n通知モード　" + interruptionMode() +
                "\nアプリの上に表示　" + (RingService.showOverApps(service) ? "オン" : "オフ");
        Timetable.prefs(service).edit().putString(RESULT, text).apply();
    }
}
