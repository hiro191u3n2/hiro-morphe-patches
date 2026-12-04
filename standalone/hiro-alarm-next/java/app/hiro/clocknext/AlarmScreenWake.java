package app.hiro.clocknext;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.PowerManager;
import android.view.Display;

// Retry presentation briefly, then observe screen dismissal until the occurrence ends.
final class AlarmScreenWake {
    static final String AUTOMATIC="automaticAlarmScreen";
    private static final String DISMISSED="dismissedAutomaticAlarmScreen";
    private final RingService service;
    private final Alarm alarm;
    private final NotificationManager manager;
    private boolean watching;
    private boolean sawScreenOn, receiverRegistered;
    private AlarmWakePanel panel;

    AlarmScreenWake(RingService service, Alarm alarm) {
        this.service = service;
        this.alarm = alarm;
        manager = service.getSystemService(NotificationManager.class);
    }

    private static int displayState(Context c) {
        Display display = c.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        return display == null ? Display.STATE_UNKNOWN : display.getState();
    }

    static boolean asleep(Context c) {
        try {
            if (!c.getSystemService(PowerManager.class).isInteractive()) return true;
            int state = displayState(c);
            return state == Display.STATE_OFF || state == Display.STATE_DOZE ||
                    state == Display.STATE_DOZE_SUSPEND || state == Display.STATE_ON_SUSPEND;
        } catch (RuntimeException unavailable) {
            android.util.Log.w("AlarmScreenWake","Display state unavailable",unavailable);
            return false;
        }
    }

    private final BroadcastReceiver displayChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            if (service.current!=alarm || RingService.instance!=service) return;
            if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                // The broadcast can arrive after the display has already returned to AOD.
                sawScreenOn = true;
                confirmVisible();
            } else if (Intent.ACTION_USER_PRESENT.equals(intent.getAction()) || sawScreenOn) {
                Timetable.prefs(service).edit().putString(DISMISSED,screenToken(alarm)).commit();
                try {
                    PendingIntent pending=PendingIntent.getActivity(service,1,RingService.ringIntent(service,alarm),
                        PendingIntent.FLAG_NO_CREATE|PendingIntent.FLAG_IMMUTABLE);
                    if(pending!=null)pending.cancel();
                } catch (RuntimeException unavailable) {
                    android.util.Log.w("AlarmScreenWake","Unable to cancel the pending wake screen",unavailable);
                }
                finish();
            }
        }
    };

    private static String screenToken(Alarm alarm){return alarm.id+"/"+alarm.ringing;}
    static boolean dismissed(Context c,Alarm alarm){
        return screenToken(alarm).equals(Timetable.string(c,DISMISSED,null));
    }

    void start() {
        if(dismissed(service,alarm))return;
        watching = true;
        sawScreenOn = !asleep(service);
        IntentFilter changes = new IntentFilter(Intent.ACTION_SCREEN_ON);
        changes.addAction(Intent.ACTION_SCREEN_OFF);
        changes.addAction(Intent.ACTION_USER_PRESENT);
        try {
            service.registerReceiver(displayChanges, changes, Context.RECEIVER_NOT_EXPORTED);
            receiverRegistered = true;
        } catch (RuntimeException unavailable) {
            android.util.Log.w("AlarmScreenWake","Screen receiver unavailable",unavailable);
        }
        service.handler.postDelayed(retryNotification, 1500);
        service.handler.postDelayed(retryActivity, 3500);
        service.handler.postDelayed(deadline, 7500);
    }

    boolean watching() { return watching; }

    void refreshPanel() {
        if (panel != null) panel.refresh(service.sound);
    }

    boolean confirmVisible() {
        if (!watching) return false;
        Page page = Page.foreground();
        if (page instanceof RingActivity && ((RingActivity)page).shows(alarm.id, alarm.ringing) && !asleep(service)) {
            sawScreenOn = true;
            endPresentation();
            return true;
        }
        return false;
    }

    private boolean restricted() {
        if (!manager.areNotificationsEnabled()) return true;
        if (Build.VERSION.SDK_INT >= 34 && !manager.canUseFullScreenIntent()) return true;
        NotificationChannel channel = manager.getNotificationChannel(service.alarmChannel());
        if (channel == null || channel.getImportance() < NotificationManager.IMPORTANCE_HIGH)
            return true;
        if (channel.getLockscreenVisibility() == Notification.VISIBILITY_SECRET) return true;
        if (manager.getCurrentInterruptionFilter() == NotificationManager.INTERRUPTION_FILTER_NONE)
            return true;
        return false;
    }

    private boolean needsRetry() {
        if (!watching || confirmVisible()) return false;
        Alarm live = Timetable.occurrence(service, alarm.id);
        if (service.current != alarm || live == null || live.ringing != alarm.ringing) {
            finish();
            return false;
        }
        boolean blocked;
        try { blocked=restricted(); } catch (RuntimeException unavailable) { blocked=true; }
        if (blocked) {
            endPresentation();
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
        } catch (RuntimeException unavailable) { /* The original alarm notification remains active. */ }
        if (asleep(service) && RingService.useWakePanel(service) && visualAlertAllowed()) {
            try {
                panel = AlarmWakePanel.show(service, alarm, this::onPanelStop);
            } catch (RuntimeException unavailable) { /* Continue with the scheduled activity retry. */ }
        }
    }

    private void onPanelStop() {
        if (!watching || !RingService.active(alarm.id, alarm.ringing)) return;
        finish();
        service.finishAlarm(false);
    }

    private final Runnable retryActivity = this::requestActivity;
    private void requestActivity() {
        if (!needsRetry() || !visualAlertAllowed()) return;
        boolean locked = TimerNotifications.lockedOrAsleep(service);
        boolean canUsePanel = panel != null && RingService.useWakePanel(service) && (asleep(service) || locked);
        if (!RingService.legacyWakeRetry(service) && !canUsePanel) return;
        try {
            service.startActivity(RingService.ringIntent(service, alarm).putExtra(AUTOMATIC,true));
        } catch (RuntimeException unavailable) { /* The original alarm notification remains active. */ }
    }

    private boolean visualAlertAllowed() {
        try {
            if (manager.getCurrentInterruptionFilter() == NotificationManager.INTERRUPTION_FILTER_ALL) return true;
        } catch (RuntimeException unavailable) { return false; }
        android.service.notification.StatusBarNotification notice = postedAlarm();
        return notice != null && PlaybackAccess.allowsAlarmScreen(notice.getKey());
    }

    private final Runnable deadline = this::checkDeadline;
    private void checkDeadline() {
        if (!needsRetry()) return;
        if (panel == null || asleep(service)) {
            endPresentation();
        } else {
            service.flushMusicNotice();
            service.handler.postDelayed(closePanel, 22_500);
        }
    }
    private final Runnable closePanel = this::endPresentation;

    void finish() {
        if(receiverRegistered){
            receiverRegistered=false;
            try { service.unregisterReceiver(displayChanges); }
            catch(RuntimeException unavailable){android.util.Log.w("AlarmScreenWake","Screen receiver already unavailable",unavailable);}
        }
        endPresentation();
    }
    private void endPresentation(){
        if(!watching)return;
        watching=false;
        service.handler.removeCallbacks(retryNotification);
        service.handler.removeCallbacks(retryActivity);
        service.handler.removeCallbacks(deadline);
        service.handler.removeCallbacks(closePanel);
        if (panel != null) {
            panel.close();
            panel = null;
        }
        service.flushMusicNotice();
    }

    private android.service.notification.StatusBarNotification postedAlarm() {
        try {
            for (android.service.notification.StatusBarNotification entry : manager.getActiveNotifications()) {
                if (entry.getId() == RingService.NOTICE || entry.getId() == RingService.RETRIED_NOTICE) return entry;
            }
        } catch (RuntimeException unavailable) {}
        return null;
    }

}
