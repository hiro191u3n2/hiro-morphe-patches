package app.hiro.clock;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.Gravity;
import android.widget.*;

public final class Editor extends Page {
    Alarm a; EditText playlist; CheckBox[] checks=new CheckBox[7];
    int hour,minute; Switch enabled;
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
        hour=b==null?a.hour:b.getInt("h");minute=b==null?a.minute:b.getInt("m");
        page(id==null?"アラームを追加":"アラームを編集");
        Button time=button("",false,()->{});
        time.setTextSize(36);time.setText(time());time.setOnClickListener(v->new TimePickerDialog(this,(p,h,m)->{
            hour=h;minute=m;time.setText(time());
        },hour,minute,true).show());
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
                        if(AppleMusicRequest.PLAYER.equals(player.getPackageName()) && choice.sendId(player,0,true,()->{}))return;
                    }
                }
                startActivity(choice==null?AppleMusicRequest.playlist(name):AppleMusicRequest.song(choice.tracks.get(0)));
            }
            catch(ActivityNotFoundException e){message("Apple Musicをインストールしてサインインしてください");}
        });
        enabled=new Switch(this);enabled.setText("アラームをオン");enabled.setMinHeight(dp(48));enabled.setChecked(b==null?a.enabled:b.getBoolean("on"));body.addView(enabled);
        button("保存",true,()->{
            if(id!=null && Timetable.load(this,id)==null){message("このアラームは削除されました");finish();return;}
            a.hour=hour;a.minute=minute;a.days=mask();a.playlist=playlist.getText().toString().trim();a.enabled=enabled.isChecked();a.choice=choice;
            Timetable.save(this,a);setResult(RESULT_OK,new Intent().putExtra("id",a.id));finish();
        });
        if(id!=null)button("削除",false,()->new AlertDialog.Builder(this).setMessage(a.time()+" のアラームを削除しますか？")
                .setNegativeButton("キャンセル",null).setPositiveButton("削除",(d,w)->{Timetable.delete(this,a);finish();}).show());
    }
    void selected(MusicChoice value){choice=value;playlist.setText(value.label);updateLabel();}
    void updateLabel(){selectedLabel.setText(choice==null?"名前で検索します。曲を確実に指定するには、下から選んでください。":"登録済み · "+choice.tracks.size()+"曲");}
    private java.nio.file.Path draftFile(){return new java.io.File(getCacheDir(),"music-"+draft).toPath();}
    @Override protected void onDestroy(){if(picker!=null)picker.close();if(isFinishing()&&draft!=null)draftFile().toFile().delete();super.onDestroy();}
    String time(){return String.format(java.util.Locale.ROOT,"%02d:%02d",hour,minute);}
    int mask(){int v=0;for(int n=0;n<7;n++)if(checks[n].isChecked())v|=1<<n;return v;}
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("draft",draft);
        if(choice!=a.choice){
            try{if(choice!=null)java.nio.file.Files.write(draftFile(),choice.json().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                b.putBoolean("pendingChoice",choice!=null);
            }catch(Exception ignored){}
        }
        b.putInt("h",hour);b.putInt("m",minute);b.putInt("days",mask());b.putBoolean("on",enabled.isChecked());b.putString("playlist",playlist.getText().toString());}
}
