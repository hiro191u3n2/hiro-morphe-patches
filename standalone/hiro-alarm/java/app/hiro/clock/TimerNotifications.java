package app.hiro.clock;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;

final class TimerNotifications {
    static final String RUNNING_CHANNEL = "timer_running_v1", FINISHED_CHANNEL = "timer_finished_v1";
    static final int RUNNING_ID = 731, FINISHED_ID = 732;
    // Public Notification.EXTRA_REQUEST_PROMOTED_ONGOING, also usable with older compile SDKs.
    static final String REQUEST_PROMOTION = "android.requestPromotedOngoing";

    static boolean needsLivePermission(NotificationManager manager) {
        if (Build.VERSION.SDK_INT < 36 || !manager.areNotificationsEnabled()) return false;
        try {
            return Boolean.FALSE.equals(NotificationManager.class.getMethod("canPostPromotedNotifications").invoke(manager));
        } catch (ReflectiveOperationException unavailable) {
            return false;
        }
    }

    static void updateRunning(Context c, Countdown timer) {
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        if (timer.phase != Countdown.RUNNING || timer.left() == 0) {
            manager.cancel(RUNNING_ID);
            return;
        }
        NotificationChannel channel = new NotificationChannel(RUNNING_CHANNEL, "カウントダウン中",
                NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null, null);
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
        Intent list = new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Bundle extras = new Bundle();
        extras.putBoolean(REQUEST_PROMOTION, true);
        Notification n = new Notification.Builder(c, RUNNING_CHANNEL)
                .setSmallIcon(R.drawable.hourglass).setContentTitle("カウントダウン中")
                .setContentIntent(PendingIntent.getActivity(c, 0, list, Timetable.FLAGS))
                .setWhen(timer.wallDeadline).setShowWhen(true)
                .setUsesChronometer(true).setChronometerCountDown(true)
                .setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_STOPWATCH).addExtras(extras).build();
        manager.notify(RUNNING_ID, n);
    }

    static boolean lockedOrAsleep(Context c) {
        return !c.getSystemService(PowerManager.class).isInteractive()
                || c.getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    static Notification finished(Context c, Alarm timer) {
        NotificationChannel channel = new NotificationChannel(FINISHED_CHANNEL, "カウントダウン終了",
                NotificationManager.IMPORTANCE_HIGH);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        channel.setSound(null, null); // RingService plays the alarm tone.
        channel.setVibrationPattern(new long[]{0, 180});
        c.getSystemService(NotificationManager.class).createNotificationChannel(channel);
        PendingIntent stop = PendingIntent.getService(c, 0,
                Timetable.identity(c, RingService.class, Timetable.STOP, timer.id, timer.ringing), Timetable.FLAGS);
        String message = "設定した時間になりました。タップして停止";
        Notification.Builder n = new Notification.Builder(c, FINISHED_CHANNEL)
                .setSmallIcon(R.drawable.hourglass).setContentTitle("カウントダウン終了")
                .setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message))
                .setContentIntent(stop).addAction(new Notification.Action.Builder(null, "停止", stop).build())
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .setVisibility(Notification.VISIBILITY_PUBLIC).setCategory(Notification.CATEGORY_ALARM)
                .setOngoing(true).setOnlyAlertOnce(true);
        if (lockedOrAsleep(c)) n.setFullScreenIntent(PendingIntent.getActivity(c, 0,
                RingService.ringIntent(c, timer), Timetable.FLAGS), true);
        return n.build();
    }
}
