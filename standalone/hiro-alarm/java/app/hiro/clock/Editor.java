package app.hiro.clock;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.Gravity;
import android.widget.*;

public final class Editor extends Page {
    Alarm a; EditText playlist; CheckBox[] checks=new CheckBox[7];
    NumberPicker hours,minutes; Switch enabled;
    MusicChoice choice; MusicPicker picker; String draft; TextView selectedLabel;
    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        String id=getIntent().getStringExtra("id");
        a=id==null?Alarm.fresh():Timetable.load(this,id);
        if(a==null){finish();return;}
        choice=a.choice;
        draft=b==null?java.util.UUID.randomUUID().toString():b.getString("draft");
        if(b!=null && b.containsKey("pendingChoice")){
            choice=null;
            if(b.getBoolean("pendingChoice"))try{
                String json=new String(java.nio.file.Files.readAllBytes(draftFile()),java.nio.charset.StandardCharsets.UTF_8);
                choice=MusicChoice.parse(new org.json.JSONObject(json));
            }catch(Exception ignored){}
        }
        LinearLayout actions=new LinearLayout(this);
        actions.setPadding(dp(16),dp(4),dp(16),dp(8));
        actions.addView(actionButton("キャンセル",false,this::finish),new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(new Space(this),dp(8),1);
        actions.addView(actionButton("保存",true,()->save(id)),new LinearLayout.LayoutParams(0,-2,1));
        page(id==null?"アラームを追加":"アラームを編集",actions);
        body.setFocusableInTouchMode(true);body.requestFocus();
        LinearLayout wheels=new LinearLayout(this);wheels.setGravity(Gravity.CENTER);
        body.addView(wheels,-1,-2);
        hours=timeWheel("時",23,b==null?a.hour:b.getInt("h"));
        minutes=timeWheel("分",59,b==null?a.minute:b.getInt("m"));
        wheels.addView(hours,dp(90),dp(158));
        TextView separator=label(":",36,WHITE);separator.setGravity(Gravity.CENTER);
        separator.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        wheels.addView(separator,dp(24),-2);
        wheels.addView(minutes,dp(90),dp(158));
        space(8);body.addView(label("繰り返し",17,WHITE));
        LinearLayout days=new LinearLayout(this);body.addView(days,-1,-2);
        int mask=b==null?a.days:b.getInt("days");
        for(int n=0;n<7;n++){
            LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);col.setGravity(Gravity.CENTER);
            days.addView(col,new LinearLayout.LayoutParams(0,-2,1));
            String day=String.valueOf("月火水木金土日".charAt(n));col.addView(label(day,14,GRAY));
            CheckBox ck=new CheckBox(this);ck.setChecked((mask & (1<<n))!=0);ck.setContentDescription(day+"曜日");checks[n]=ck;col.addView(ck);
            col.setOnClickListener(v->ck.toggle());
        }
        note("曜日を選ばない場合は1回だけ鳴ります。");space(6);
        body.addView(label("Apple Musicのプレイリスト名",17,WHITE));
        playlist=new EditText(this);playlist.setSingleLine(true);playlist.setTextColor(WHITE);playlist.setHint("通常のアラーム音");
        playlist.setText(b==null?a.playlist:b.getString("playlist",""));body.addView(playlist,-1,-2);
        selectedLabel=label("",14,GRAY);body.addView(selectedLabel);updateLabel();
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
            if(song==null){message("通知へのアクセスを許可し、Apple Musicで曲を再生してから押してください");return;}
            selected(song);
        });
        button("Apple Musicで試聴",false,()->{
            String name=playlist.getText().toString().trim();
            if(name.isEmpty()){playlist.setError("プレイリスト名を入力してください");return;}
            try{
                WakeAudio.userPreview();
                if(choice!=null && WakeAudio.hasAccess(this)){
                    for(android.media.session.MediaController player:getSystemService(android.media.session.MediaSessionManager.class)
                       .getActiveSessions(new ComponentName(this,PlaybackAccess.class))){
                        if(AppleMusicRequest.PLAYER.equals(player.getPackageName()) && choice.sendId(player,0,true,()->true))return;
                    }
                }
                startActivity(choice==null?AppleMusicRequest.playlist(name):AppleMusicRequest.song(choice.tracks.get(0)));
            }
            catch(ActivityNotFoundException e){message("Apple Musicをインストールしてサインインしてください");}
        });
        enabled=new Switch(this);enabled.setText("アラームをオン");enabled.setMinHeight(dp(48));enabled.setChecked(b==null?a.enabled:b.getBoolean("on"));body.addView(enabled);
        if(id!=null)button("削除",false,()->new AlertDialog.Builder(this).setMessage(a.time()+" のアラームを削除しますか？")
                .setNegativeButton("キャンセル",null).setPositiveButton("削除",(d,w)->{Timetable.delete(this,a);finish();}).show());
    }
    private NumberPicker timeWheel(String label,int max,int value){
        NumberPicker wheel=new NumberPicker(this);
        wheel.setMinValue(0);wheel.setMaxValue(max);wheel.setWrapSelectorWheel(true);
        wheel.setFormatter(n->String.format(java.util.Locale.ROOT,"%02d",n));
        wheel.setValue(value);wheel.setContentDescription(label);
        float size=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,36,getResources().getDisplayMetrics());
        wheel.setTextSize(size);wheel.setTextColor(WHITE);return wheel;
    }
    private void save(String id){
        if(id!=null && Timetable.load(this,id)==null){message("このアラームは削除されました");finish();return;}
        hours.clearFocus();minutes.clearFocus();
        a.hour=hours.getValue();a.minute=minutes.getValue();a.days=mask();
        a.playlist=playlist.getText().toString().trim();a.enabled=enabled.isChecked();a.choice=choice;
        Timetable.save(this,a);setResult(RESULT_OK,new Intent().putExtra("id",a.id));finish();
    }
    void selected(MusicChoice value){choice=value;playlist.setText(value.label);updateLabel();}
    void updateLabel(){selectedLabel.setText(choice==null?"名前で検索します。曲を確実に指定するには、下から選んでください。":"登録済み · "+choice.tracks.size()+"曲");}
    private java.nio.file.Path draftFile(){return new java.io.File(getCacheDir(),"music-"+draft).toPath();}
    @Override protected void onDestroy(){if(picker!=null)picker.close();if(isFinishing()&&draft!=null)draftFile().toFile().delete();super.onDestroy();}
    int mask(){int v=0;for(int n=0;n<7;n++)if(checks[n].isChecked())v|=1<<n;return v;}
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("draft",draft);
        if(choice!=a.choice){
            try{if(choice!=null)java.nio.file.Files.write(draftFile(),choice.json().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                b.putBoolean("pendingChoice",choice!=null);
            }catch(Exception ignored){}
        }
        hours.clearFocus();minutes.clearFocus();b.putInt("h",hours.getValue());b.putInt("m",minutes.getValue());b.putInt("days",mask());b.putBoolean("on",enabled.isChecked());b.putString("playlist",playlist.getText().toString());}
}
