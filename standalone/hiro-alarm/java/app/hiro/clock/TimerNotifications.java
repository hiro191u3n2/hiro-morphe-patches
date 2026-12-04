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
    static boolean galaxyLiveSettings() {
        return android.os.Build.VERSION.SDK_INT >= 36 && "samsung".equalsIgnoreCase(android.os.Build.MANUFACTURER);
    }

    static boolean channelPreventsLiveUpdates(NotificationManager manager) {
        NotificationChannel channel = manager.getNotificationChannel(RUNNING_CHANNEL);
        return channel != null && channel.getImportance() <= NotificationManager.IMPORTANCE_MIN;
    }

    static String promotionStatus(Context c) {
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) return "アプリの通知がオフです。「通知設定」で通知を許可してください。";
        if (channelPreventsLiveUpdates(manager))
            return "通知カテゴリ「カウントダウン中」がオフ、または重要度が最小です。「通知設定」でこのカテゴリの設定を変更してください。";
        if (Build.VERSION.SDK_INT < 36) return "このAndroidでは通知パネルに残り時間を表示します。";

        Notification posted = postedRunning(manager);
        boolean allowed = manager.canPostPromotedNotifications();
        if (posted == null) {
            if (!allowed) return "Androidのライブ通知は未許可です。「通知設定」でアラームのライブ通知を許可してください。";
            return Countdown.read(c).phase == Countdown.RUNNING ?
                    "計測中ですが、Androidにカウントダウン通知が見つかりません。通知パネルも確認してください。" :
                    "ライブ通知は許可されています。カウントダウンを開始し、計測中にここを開いてください。";
        }
        boolean promoted = (posted.flags & Notification.FLAG_PROMOTED_ONGOING) != 0;
        boolean eligible = posted.hasPromotableCharacteristics();
        String result;
        if (promoted) {
            result = "Androidは計測中の通知をライブ通知として受理しました。Galaxy側でステータスバーに表示したかどうかは、アプリから確認できません。"
                    + "表示されない場合は、Galaxyの「ロック画面とAOD」→「Now bar」→ ライブ通知の「全て表示」で「アラーム」をオンにしてください。"
                    + "一覧にない場合は、カウントダウン欄の「通知アイコンに残り分数を表示」も使えます。";
        } else if (!allowed) {
            result = "Androidのライブ通知は未許可です。「通知設定」でアラームのライブ通知を許可してください。";
        } else if (!eligible) {
            result = "Androidが計測中の通知をライブ通知の対象外と判定しました。";
        } else {
            result = "通知の形式と許可は有効ですが、Androidは通常通知として配信しています。"
                    + "Galaxyのライブ通知設定を確認してください。一覧にない場合は、カウントダウン欄の「通知アイコンに残り分数を表示」も使えます。";
        }
        NotificationChannel running = manager.getNotificationChannel(RUNNING_CHANNEL);
        if (running != null && running.getImportance() == NotificationManager.IMPORTANCE_LOW) {
            try {
                if (manager.shouldHideSilentStatusBarIcons())
                    result += "\n\nこの端末ではサイレント通知のアイコンが非表示です。数字を出す場合は「計測中の通知カテゴリ」で通知方法を変更してください。";
            } catch (SecurityException unavailable) {
                // Some versions expose this preference only to enabled notification listeners.
            }
        }
        return result + "\n\nライブ通知の許可　" + (allowed ? "あり" : "なし")
                + "\n通知形式の条件　" + (eligible ? "適合" : "対象外")
                + "\n配信された通知　" + (promoted ? "ライブ通知" : "通常通知");
    }

    private static Notification postedRunning(NotificationManager manager) {
        for (android.service.notification.StatusBarNotification entry : manager.getActiveNotifications()) {
            Notification notice = entry.getNotification();
            if (entry.getId() == RUNNING_ID && RUNNING_CHANNEL.equals(notice.getChannelId())) return notice;
        }
        return null;
    }

    static void refreshStatusIcon(Context c) {
        if (!TimerStatusIcon.enabled(c) || postedRunning(c.getSystemService(NotificationManager.class)) == null) {
            TimerStatusIcon.schedule(c, 0, 0);
            return;
        }
        updateRunning(c, Countdown.read(c));
    }

    static void registerRunningChannel(Context c) {
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        if (manager.getNotificationChannel(RUNNING_CHANNEL) != null) return;
        NotificationChannel channel = new NotificationChannel(RUNNING_CHANNEL, "カウントダウン中",
                NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null, null);
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    static void updateRunning(Context c, Countdown timer) {
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        long left = timer.left();
        if (timer.phase != Countdown.RUNNING || left == 0) {
            TimerStatusIcon.schedule(c, 0, 0);
            manager.cancel(RUNNING_ID);
            return;
        }
        registerRunningChannel(c);
        Intent list = new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        String endTime = android.text.format.DateFormat.getTimeFormat(c).format(new java.util.Date(timer.wallDeadline));
        Notification.Builder builder = new Notification.Builder(c, RUNNING_CHANNEL)
                .setSmallIcon(R.drawable.hourglass).setContentTitle("カウントダウン中")
                .setContentText("終了予定 " + endTime)
                .setContentIntent(PendingIntent.getActivity(c, 0, list, Timetable.FLAGS))
                .setWhen(timer.wallDeadline).setShowWhen(true)
                .setUsesChronometer(true).setChronometerCountDown(true)
                .setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_STOPWATCH);
        // Use Android's live countdown template on Galaxy too. A static chip label takes precedence over the timer.
        if (Build.VERSION.SDK_INT >= 36 && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1) {
            builder.setRequestPromotedOngoing(true);
        } else {
            Bundle extras = new Bundle();
            extras.putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, true);
            builder.addExtras(extras);
        }
        boolean numberIcon = TimerStatusIcon.enabled(c) && manager.areNotificationsEnabled()
                && !channelPreventsLiveUpdates(manager);
        if (numberIcon) builder.setSmallIcon(TimerStatusIcon.icon(left));
        manager.notify(RUNNING_ID, builder.build());
        TimerStatusIcon.schedule(c, timer.deadline, numberIcon ? left : 0);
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
