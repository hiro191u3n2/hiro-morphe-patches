package app.hiro.clock;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

public final class MainActivity extends Page {
    boolean registered;
    CountdownPanel countdown;
    final BroadcastReceiver updates=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){
        if(i.getBooleanExtra(Countdown.ID,false))countdown.refresh(false);else draw();
    }};
    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        RingService.registerAlarmChannel(this);
        TimerNotifications.registerRunningChannel(this);
        countdown=new CountdownPanel(this,b==null?-1:b.getLong("timerDraft",-1));
    }
    @Override protected void onSaveInstanceState(Bundle b){
        super.onSaveInstanceState(b);b.putLong("timerDraft",countdown.draft());
    }
    @Override protected void onResume(){super.onResume();if(RingService.instance==null)new AlarmVolume(this).restore();restoreTimerNotice();draw();registerReceiver(updates,new IntentFilter("app.hiro.clock.CHANGED"),RECEIVER_NOT_EXPORTED);registered=true;}
    private void restoreTimerNotice(){
        Countdown timer=Countdown.read(this);
        if(timer.phase==Countdown.RUNNING)TimerNotifications.updateRunning(this,timer);
    }
    @Override protected void onPause(){countdown.hide();if(registered){unregisterReceiver(updates);registered=false;}super.onPause();}
    void draw(){
        page(getString(R.string.app_name));
        if(!getSystemService(NotificationManager.class).areNotificationsEnabled()){
            note("アラームの停止・スヌーズを通知に表示します。");
            button("アラーム通知を許可",false,()->{
                if(checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED &&
                    (!getPreferences(0).getBoolean("asked",false)||shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))){
                    getPreferences(0).edit().putBoolean("asked",true).apply();
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},1);
                }else launchSettings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
            });
        }
        if(Build.VERSION.SDK_INT>=34 && !getSystemService(NotificationManager.class).canUseFullScreenIntent()){
            note("ロック画面に停止ボタンを出すには、全画面通知を許可してください。");
            button("全画面通知の設定",false,()->launchSettings(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:"+getPackageName()))));
        }
        NotificationManager manager=getSystemService(NotificationManager.class);
        NotificationChannel alarmChannel=manager.getNotificationChannel(RingService.CHANNEL);
        if(manager.areNotificationsEnabled() && alarmChannel!=null && alarmChannel.getImportance()<NotificationManager.IMPORTANCE_HIGH){
            note("画面オフで停止画面を表示するには、通知カテゴリ「アラーム」の通知とポップアップを許可してください。");
            button("アラームの通知カテゴリ設定",false,()->launchSettings(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID,RingService.CHANNEL)));
        }
        java.util.List<Alarm> alarms=Timetable.all(this);
        for(Alarm ringing:alarms)if(RingService.active(ringing.id,ringing.ringing)){
            button(ringing.time()+" のアラームを停止",true,()->startService(Timetable.identity(this,RingService.class,Timetable.STOP,ringing.id,ringing.ringing)));
            button("5分スヌーズ",false,()->startService(Timetable.identity(this,RingService.class,Timetable.SNOOZE,ringing.id,ringing.ringing)));
        }
        if(alarms.isEmpty())note("最初のアラームを追加してください。");
        for(Alarm a:alarms){
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setBackground(bg(DARK,16));
            row.setPadding(dp(16),dp(8),dp(8),dp(8));body.addView(row,-1,-2);
            LinearLayout info=new LinearLayout(this);info.setOrientation(LinearLayout.VERTICAL);
            row.addView(info,new LinearLayout.LayoutParams(0,-2,1));info.addView(label(a.time(),32,a.enabled?WHITE:GRAY));
            info.addView(label(a.pattern()+(a.playlist.isEmpty()?"":"  ·  "+a.playlist)+(a.snoozed?"  ·  スヌーズ中":""),14,GRAY));
            row.setOnClickListener(v->startActivity(new Intent(this,Editor.class).putExtra("id",a.id)));
            Switch sw=new Switch(this);sw.setContentDescription(a.time()+"のアラーム");sw.setChecked(a.enabled);
            sw.setMinHeight(dp(48));sw.setOnCheckedChangeListener((v,on)->{a.enabled=on;Timetable.save(this,a);});row.addView(sw);space(8);
        }
        button("＋  アラームを追加",true,()->startActivity(new Intent(this,Editor.class)));
        Switch wakePanel=new Switch(this);
        wakePanel.setText("画面オフ時の点灯を補助");
        wakePanel.setTextColor(WHITE);wakePanel.setMinHeight(dp(48));
        wakePanel.setChecked(RingService.useWakePanel(this));
        wakePanel.setOnCheckedChangeListener((v,on)->{
            Timetable.prefs(this).edit().putBoolean(RingService.WAKE_PANEL,on).apply();
            if(on && !Settings.canDrawOverlays(this))
                launchSettings(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));
        });
        body.addView(wakePanel,-1,-2);
        note("全画面通知で画面が点かないときに「他のアプリの上に表示」の許可で停止ボタンを出します。");
        if(alarms.stream().anyMatch(a->!a.playlist.isEmpty())){
            Switch foreground=new Switch(this);
            foreground.setText("他のアプリ使用中もアラーム画面を開く");
            foreground.setTextColor(WHITE);foreground.setMinHeight(dp(48));
            foreground.setChecked(RingService.showOverApps(this));
            foreground.setOnCheckedChangeListener((v,on)->{
                Timetable.prefs(this).edit().putBoolean(RingService.OVER_APPS,on).apply();
                if(on && !Settings.canDrawOverlays(this))
                    launchSettings(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));
            });
            body.addView(foreground,-1,-2);
            note("音楽アラームの時刻に、ホームや他のアプリの上に停止画面を開きます。");
        }
        space(16);countdown.attach();
        if(Timetable.prefs(this).contains(AlarmScreenWake.RESULT)){
            button("前回の画面点灯結果",false,()->new AlertDialog.Builder(this)
                .setTitle("前回の画面点灯結果")
                .setMessage(Timetable.prefs(this).getString(AlarmScreenWake.RESULT,""))
                .setPositiveButton("閉じる",null).show());
        }
        String failure=Timetable.prefs(this).getString("lastMusicFailure","");
        if(!failure.isEmpty()){
            button("前回のApple Music接続結果",false,()->new AlertDialog.Builder(this)
                .setTitle("前回のApple Music接続結果").setMessage(failure)
                .setPositiveButton("閉じる",null).show());
        }
        if(!WakeAudio.hasAccess(this)){
            space(12);note("Apple Musicの再生確認と停止に「通知へのアクセス」を使います。通知本文は読み取りません。");
            button("Apple Musicの再生確認を許可",false,()->launchSettings(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        }
    }
    void showGalaxyLiveSettings(){
        new AlertDialog.Builder(this).setTitle("Galaxyのライブ通知")
            .setMessage(TimerNotifications.promotionStatus(this))
            .setPositiveButton("通知設定", (d,w)->openTimerNotifications())
            .setNeutralButton("計測中の通知カテゴリ",(d,w)->openTimerChannel())
            .setNegativeButton("閉じる",null).show();
    }
    void openTimerChannel(){
        launchSettings(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID,TimerNotifications.RUNNING_CHANNEL));
    }
    void openTimerNotifications(){
        NotificationManager manager=getSystemService(NotificationManager.class);
        if(manager.areNotificationsEnabled() && TimerNotifications.channelPreventsLiveUpdates(manager)){
            openTimerChannel();
            return;
        }
        if(Build.VERSION.SDK_INT>=36 && manager.areNotificationsEnabled()){
            Intent live=new Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName());
            try{startActivity(live);return;}catch(ActivityNotFoundException | SecurityException unavailable){}
        }
        launchSettings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
    }
    void launchSettings(Intent i){try{startActivity(i);}catch(ActivityNotFoundException | SecurityException e){message("端末の設定から許可してください");}}
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);restoreTimerNotice();draw();
    }
}
