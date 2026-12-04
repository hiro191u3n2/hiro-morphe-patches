package app.hiro.clock;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.PowerManager;

final class TimerNotifications {
    static final String RUNNING_CHANNEL = "timer_running_v1", FINISHED_CHANNEL = "timer_finished_v1";
    static final int RUNNING_ID = 731, FINISHED_ID = 732;
    // Public Notification.EXTRA_REQUEST_PROMOTED_ONGOING, also usable with older compile SDKs.
    static final String REQUEST_PROMOTION = "android.requestPromotedOngoing";

    static boolean galaxyLiveSettings() {
        return android.os.Build.VERSION.SDK_INT >= 36 && "samsung".equalsIgnoreCase(android.os.Build.MANUFACTURER);
    }

    static String promotionStatus(Context c) {
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        if(!manager.areNotificationsEnabled())return "アプリの通知がオフです。";
        NotificationChannel channel=manager.getNotificationChannel(RUNNING_CHANNEL);
        if(channel!=null && channel.getImportance()<=NotificationManager.IMPORTANCE_MIN)
            return "「カウントダウン中」の通知がオフ、または最小に設定されています。";
        // Read the public Android 16 API on devices that implement it.
        try {
            boolean allowed=(Boolean)NotificationManager.class.getMethod("canPostPromotedNotifications").invoke(manager);
            if(!allowed)return "Androidのライブ通知は未許可です。";
            for(android.service.notification.StatusBarNotification n:manager.getActiveNotifications()){
                if(n.getId()!=RUNNING_ID)continue;
                int promoted=Notification.class.getField("FLAG_PROMOTED_ONGOING").getInt(null);
                return (n.getNotification().flags & promoted)!=0?"Androidは計測中の通知をライブ通知として処理しています。":
                        "Androidは計測中の通知を通常の通知として表示しています。";
            }
            return "Androidのライブ通知は許可されています。";
        }catch(ReflectiveOperationException | RuntimeException unavailable){
            return "Androidのライブ通知の状態を取得できませんでした。";
        }
    }

    static void registerRunningChannel(Context c) {
        NotificationChannel channel = new NotificationChannel(RUNNING_CHANNEL, "カウントダウン中",
                NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null, null);
        channel.setShowBadge(false);
        c.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    static void updateRunning(Context c, Countdown timer) {
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        if (timer.phase != Countdown.RUNNING || timer.left() == 0) {
            manager.cancel(RUNNING_ID);
            return;
        }
        registerRunningChannel(c);
        Intent list = new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Bundle extras = new Bundle();
        extras.putBoolean(REQUEST_PROMOTION, true);
        if(galaxyLiveSettings()){
            extras.putInt("android.ongoingActivityNoti.style",1);
            extras.putString("android.ongoingActivityNoti.primaryInfo","カウントダウン中");
            extras.putString("android.ongoingActivityNoti.nowbarPrimaryInfo","カウントダウン中");
            extras.putParcelable("android.ongoingActivityNoti.chipIcon",
                    android.graphics.drawable.Icon.createWithResource(c,R.drawable.hourglass));
        }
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
