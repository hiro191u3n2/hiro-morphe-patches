package app.hiro.clock;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

final class TimerNotifications {
    static final String FINISHED_CHANNEL = "timer_finished_v1";
    static final int OVERLAY_ID = 733, FINISHED_ID = 732;

    static Notification overlayService(Context c) {
        // Reuse the existing countdown channel so that its user-selected settings still apply.
        String channelId = "timer_running_v1";
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        if (manager.getNotificationChannel(channelId) == null) {
            NotificationChannel channel = new NotificationChannel(channelId, "カウントダウン中", NotificationManager.IMPORTANCE_LOW);
            channel.setSound(null, null);
            channel.setShowBadge(false);
            manager.createNotificationChannel(channel);
        }
        Intent open = new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return new Notification.Builder(c, channelId)
                .setSmallIcon(R.drawable.hourglass).setContentTitle("カウントダウン中")
                .setContentText("タップしてタイマーを開く").setShowWhen(false)
                .setContentIntent(PendingIntent.getActivity(c, 0, open, Timetable.FLAGS))
                .setOngoing(true).setOnlyAlertOnce(true).build();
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
