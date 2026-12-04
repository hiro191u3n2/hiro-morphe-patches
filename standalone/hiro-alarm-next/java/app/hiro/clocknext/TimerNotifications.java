package app.hiro.clocknext;

import android.app.*;
import android.content.Context;
import android.content.Intent;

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
        Intent open = TimerSettingsActivity.open(c);
        return new Notification.Builder(c, channelId)
                .setSmallIcon(R.drawable.hourglass).setContentTitle("カウントダウン中")
                .setContentText("タップしてタイマー設定を開く").setShowWhen(false)
                .setContentIntent(PendingIntent.getActivity(c, 0, open, Timetable.FLAGS))
                .setOngoing(true).setOnlyAlertOnce(true).build();
    }

    static boolean lockedOrAsleep(Context c) {
        if(AlarmScreenWake.asleep(c))return true;
        try{return c.getSystemService(KeyguardManager.class).isKeyguardLocked();}
        catch(RuntimeException unavailable){return false;}
    }

    // Existing channels keep their vibration settings on upgrade. Use a quiet variant
    // when an occurrence asks for no vibration and its normal channel would buzz.
    static String channelForVibration(Context c, String id, boolean vibrate) {
        if (vibrate) return id;
        try {
            NotificationManager manager = c.getSystemService(NotificationManager.class);
            NotificationChannel original = manager.getNotificationChannel(id);
            if (original == null || !original.shouldVibrate() || original.getImportance() == NotificationManager.IMPORTANCE_NONE)
                return id;
            String quietId = id + "_no_vibration";
            NotificationChannel quiet = new NotificationChannel(quietId, original.getName() + "（振動なし）", original.getImportance());
            quiet.enableVibration(false);
            quiet.setSound(null, null);
            quiet.setLockscreenVisibility(original.getLockscreenVisibility());
            quiet.setShowBadge(original.canShowBadge());
            quiet.setGroup(original.getGroup());
            try {
                manager.createNotificationChannel(quiet);
            } catch (RuntimeException refused) {
                NotificationChannel existing = manager.getNotificationChannel(quietId);
                if (existing == null || existing.getImportance() > original.getImportance() ||
                        !java.util.Objects.equals(existing.getGroup(), original.getGroup()))return id;
            }
            return quietId;
        } catch (RuntimeException unavailable) {
            // The base channel is already registered. An optional quiet category must not stop the alarm.
            return id;
        }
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
        Notification.Builder n = new Notification.Builder(c, channelForVibration(c, FINISHED_CHANNEL, timer.vibrate))
                .setSmallIcon(R.drawable.hourglass).setContentTitle("カウントダウン終了")
                .setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message))
                .setContentIntent(stop).addAction(new Notification.Action.Builder(null, "停止", stop).build())
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .setVisibility(Notification.VISIBILITY_PUBLIC).setCategory(Notification.CATEGORY_ALARM)
                .setOngoing(true).setOnlyAlertOnce(true);
        if (timer.wakeScreen && timer.soundSince!=Alarm.WAITING_FOR_SPEAKER && lockedOrAsleep(c)) {
            // A previously queued popup may already exist with the same notification ID.
            n.setOnlyAlertOnce(false).setFullScreenIntent(RingService.fullScreen(c,timer),true);
        }
        return n.build();
    }
}
