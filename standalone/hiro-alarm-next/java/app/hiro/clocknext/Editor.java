package app.hiro.clocknext;
import android.app.*;
import android.content.*;
import android.os.*;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.view.Gravity;
import android.widget.*;

public final class Editor extends Page {
    Alarm a; EditText playlist; CheckBox[] checks=new CheckBox[7];
    NumberPicker hours,minutes; Switch enabled, vibration;
    MusicChoice choice; MusicPicker picker; String draft; TextView selectedLabel;
    private long openedSwitchRevision;
    private boolean enabledEdited;
    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        if(!AlarmWidget.editTargetIsCurrent(this,getIntent())){finish();return;}
        String id=getIntent().getStringExtra("id");
        a=id==null?Alarm.fresh():Timetable.load(this,id);
        if(a==null){finish();return;}
        openedSwitchRevision=b==null?a.switchRevision:b.getLong("openedSwitchRevision",a.switchRevision);
        enabledEdited=b!=null && b.containsKey("on");
        choice=a.choice;
        draft=b==null?java.util.UUID.randomUUID().toString():b.getString("draft");
        boolean missingChoice=false;
        // Older drafts of a typed playlist only contain the text. Its source is a name search.
        if(b!=null && (b.containsKey("pendingChoice") || b.containsKey("playlist"))){
            if(!b.getBoolean("pendingChoice"))choice=null;
            else if(b.getBoolean("draftWriteFailed"))missingChoice=true;
            else try{
                String json=new String(java.nio.file.Files.readAllBytes(draftFile()),java.nio.charset.StandardCharsets.UTF_8);
                choice=MusicChoice.parse(new org.json.JSONObject(json));
            }catch(Exception unreadable){missingChoice=true;}
        }
        LinearLayout actions=new LinearLayout(this);
        actions.setPadding(dp(16),dp(4),dp(16),dp(8));
        actions.addView(actionButton("キャンセル",false,this::finish),new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(new Space(this),dp(8),1);
        actions.addView(actionButton("保存",true,()->save(id)),new LinearLayout.LayoutParams(0,-2,1));
        page(id==null?"アラームを追加":"アラームを編集",actions);
        body.setFocusableInTouchMode(true);body.requestFocus();
        android.content.res.Configuration config=getResources().getConfiguration();
        boolean landscape=config.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int wheelHeight=landscape?196:Math.max(236,Math.min(320,Math.round(config.screenHeightDp*0.35f)));
        int digitSize=landscape || config.screenWidthDp<340?48:54;
        LinearLayout wheels=new LinearLayout(this);
        wheels.setGravity(Gravity.CENTER);wheels.setBaselineAligned(false);
        LinearLayout.LayoutParams wheelArea=new LinearLayout.LayoutParams(config.screenWidthDp>520?dp(480):-1,dp(wheelHeight));
        wheelArea.gravity=Gravity.CENTER_HORIZONTAL;
        body.addView(wheels,wheelArea);
        hours=timeWheel("時",23,b==null?a.hour:b.getInt("h",a.hour),digitSize);
        minutes=timeWheel("分",59,b==null?a.minute:b.getInt("m",a.minute),digitSize);
        hours.setSelectionDividerHeight(0);minutes.setSelectionDividerHeight(0);
        wheels.addView(new Space(this),new LinearLayout.LayoutParams(0,1,9));
        wheels.addView(hours,new LinearLayout.LayoutParams(0,-1,37));
        TextView separator=label(":",digitSize,WHITE);separator.setGravity(Gravity.CENTER);
        separator.setIncludeFontPadding(false);
        separator.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        wheels.addView(separator,new LinearLayout.LayoutParams(0,-1,8));
        wheels.addView(minutes,new LinearLayout.LayoutParams(0,-1,37));
        wheels.addView(new Space(this),new LinearLayout.LayoutParams(0,1,9));
        space(8);body.addView(label("繰り返し",17,WHITE));
        LinearLayout days=new LinearLayout(this);body.addView(days,-1,-2);
        int mask=a.days;
        if(b!=null && b.containsKey("days"))mask=mergeDays(a.days,b.getInt("days"),b.getInt("changedDays",127));
        for(int n=0;n<7;n++){
            LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);col.setGravity(Gravity.CENTER);
            days.addView(col,new LinearLayout.LayoutParams(0,-2,1));
            String day=String.valueOf("月火水木金土日".charAt(n));col.addView(label(day,14,GRAY));
            CheckBox ck=new CheckBox(this);ck.setChecked((mask & (1<<n))!=0);ck.setContentDescription(day+"曜日");checks[n]=ck;col.addView(ck);
            col.setOnClickListener(v->ck.toggle());
        }
        note("曜日を選ばない場合は今回のみです。停止後も5分おきに最大10回鳴ります。");space(6);
        enabled=new Switch(this);
        enabled.setText("アラームをオン");
        enabled.setTextColor(WHITE);
        enabled.setMinHeight(dp(48));
        // A fresh edit defaults to on. Preserve newer schedule changes when restoring an untouched draft.
        enabled.setChecked(enabledEdited?b.getBoolean("on"):a.switchRevision==openedSwitchRevision || a.enabled);
        enabled.setOnCheckedChangeListener((button,checked)->enabledEdited=true);
        body.addView(enabled,-1,-2);
        vibration=vibrationSwitch(b==null?a.vibrate:b.getBoolean("vibrate",a.vibrate));
        body.addView(vibration,-1,-2);
        body.addView(label("Apple Musicのプレイリスト名",17,WHITE));
        playlist=new EditText(this);playlist.setSingleLine(true);playlist.setTextColor(WHITE);playlist.setHint("通常のアラーム音");
        playlist.setText(b==null || missingChoice?a.playlist:b.getString("playlist",a.playlist));body.addView(playlist,-1,-2);
        selectedLabel=label("",14,GRAY);body.addView(selectedLabel);updateLabel();
        if(missingChoice)message("編集中の曲を復元できませんでした。曲を変更する場合はもう一度選んでください。");
        playlist.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                if(choice!=null && !choice.label.contentEquals(s)){choice=null;updateLabel();}
            }
            public void afterTextChanged(android.text.Editable text){}
        });
        button("Apple Musicのリストから選ぶ",false,()->{if(picker!=null)picker.close();picker=new MusicPicker(this);picker.open();});
        button("再生中の曲を登録",false,()->{
            MusicChoice song=MusicPicker.currentTrack(this);
            if(song==null){message("Apple Musicに登録したい曲が表示され、再生が始まってから押してください。通知へのアクセスも必要です。");return;}
            selected(song);
        });
        button("Apple Musicで試聴",false,()->{
            String name=playlist.getText().toString().trim();
            if(name.isEmpty()){playlist.setError("プレイリスト名を入力してください");return;}
            try{
                WakeAudio.userPreview();
                if(choice!=null && WakeAudio.hasAccess(this)){
                    try{
                        if(previewOnHandset(getSystemService(MediaSessionManager.class)
                                .getActiveSessions(new ComponentName(this,PlaybackAccess.class))))return;
                    }catch(RuntimeException disconnected){/* The handset may still expose a media notification. */}
                    if(previewOnHandset(PlaybackAccess.players()))return;
                }
                startActivity(choice==null?AppleMusicRequest.playlist(name):AppleMusicRequest.song(choice.tracks.get(0)));
            }
            catch(ActivityNotFoundException | SecurityException e){message("Apple Musicをインストールしてサインインしてください");}
        });
        if(id!=null)button("削除",false,()->new AlertDialog.Builder(this).setMessage(a.time()+" のアラームを削除しますか？")
                .setNegativeButton("キャンセル",null).setPositiveButton("削除",(d,w)->{if(Timetable.delete(this,a))finish();}).show());
    }
    private boolean previewOnHandset(java.util.List<MediaController> players){
        for(MediaController player:players){
            try{
                if(AppleMusicRequest.PLAYER.equals(player.getPackageName()) && !AppleSessions.remote(player) &&
                        choice.sendId(player,0,false,()->true))return true;
            }catch(RuntimeException disconnected){/* Try the next available handset session. */}
        }
        return false;
    }
    private void save(String id){
        if(isFinishing())return;
        boolean creating=id==null;
        Alarm latest=creating?new Alarm(a.id):Timetable.load(this,id);
        if(latest==null){message("このアラームは削除されました");finish();return;}
        hours.clearFocus();minutes.clearFocus();
        if(creating || hours.getValue()!=a.hour)latest.hour=hours.getValue();
        if(creating || minutes.getValue()!=a.minute)latest.minute=minutes.getValue();
        int checkedDays=mask();
        latest.days=mergeDays(latest.days,checkedDays,creating?127:checkedDays^a.days);
        if(creating || enabledEdited || latest.switchRevision==openedSwitchRevision)latest.enabled=enabled.isChecked();
        if(creating || vibration.isChecked()!=a.vibrate)latest.vibrate=vibration.isChecked();
        if(creating || musicEdited()){latest.playlist=playlist.getText().toString().trim();latest.choice=choice;}
        if(!Timetable.save(this,latest))return;
        setResult(RESULT_OK,new Intent().putExtra("id",latest.id));finish();
    }
    private static int mergeDays(int latest,int checked,int changed){
        return (latest & ~changed) | (checked & changed);
    }
    private boolean musicEdited(){return choice!=a.choice || !a.playlist.contentEquals(playlist.getText());}
    void selected(MusicChoice value){choice=value;playlist.setText(value.label);updateLabel();}
    void updateLabel(){selectedLabel.setText(choice==null?"名前で検索します。曲を確実に指定するには、下から選んでください。":"登録済み · "+choice.tracks.size()+"曲");}
    private java.nio.file.Path draftFile(){return new java.io.File(getCacheDir(),"music-"+draft).toPath();}
    @Override protected void onDestroy(){if(picker!=null)picker.close();if(isFinishing()&&draft!=null)draftFile().toFile().delete();super.onDestroy();}
    int mask(){int v=0;for(int n=0;n<7;n++)if(checks[n].isChecked())v|=1<<n;return v;}
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);
        if(hours==null)return;
        b.putString("draft",draft);
        if(choice!=a.choice){
            b.putBoolean("pendingChoice",choice!=null);
            try{if(choice!=null)java.nio.file.Files.write(draftFile(),choice.json().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }catch(Exception unreadable){b.putBoolean("draftWriteFailed",true);}
        }
        hours.clearFocus();minutes.clearFocus();
        boolean creating=getIntent().getStringExtra("id")==null;
        if(creating || hours.getValue()!=a.hour)b.putInt("h",hours.getValue());
        if(creating || minutes.getValue()!=a.minute)b.putInt("m",minutes.getValue());
        int checkedDays=mask();
        if(creating || checkedDays!=a.days){
            b.putInt("days",checkedDays);
            b.putInt("changedDays",creating?127:checkedDays^a.days);
        }
        if(creating || vibration.isChecked()!=a.vibrate)b.putBoolean("vibrate",vibration.isChecked());
        b.putLong("openedSwitchRevision",openedSwitchRevision);
        if(enabledEdited)b.putBoolean("on",enabled.isChecked());
        if(creating || musicEdited())b.putString("playlist",playlist.getText().toString());
    }
}
