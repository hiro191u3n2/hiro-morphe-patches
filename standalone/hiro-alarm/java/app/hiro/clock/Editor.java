package app.hiro.clock;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.Gravity;
import android.widget.*;

public final class Editor extends Page {
    Alarm a; EditText playlist; CheckBox[] checks=new CheckBox[7];
    int hour,minute; Switch enabled;
    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        String id=getIntent().getStringExtra("id");
        a=id==null?Alarm.fresh():Timetable.load(this,id);
        if(a==null){finish();return;}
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
        note("Apple Musicに保存した名前を入力してください。1曲を指定する場合は、その曲だけのプレイリストを使えます。");
        button("Apple Musicで試聴",false,()->{
            String name=playlist.getText().toString().trim();
            if(name.isEmpty()){playlist.setError("プレイリスト名を入力してください");return;}
            try{WakeAudio.userPreview();startActivity(AppleMusicRequest.playlist(name));}
            catch(ActivityNotFoundException e){message("Apple Musicをインストールしてサインインしてください");}
        });
        enabled=new Switch(this);enabled.setText("アラームをオン");enabled.setMinHeight(dp(48));enabled.setChecked(b==null?a.enabled:b.getBoolean("on"));body.addView(enabled);
        button("保存",true,()->{
            if(id!=null && Timetable.load(this,id)==null){message("このアラームは削除されました");finish();return;}
            a.hour=hour;a.minute=minute;a.days=mask();a.playlist=playlist.getText().toString().trim();a.enabled=enabled.isChecked();
            Timetable.save(this,a);setResult(RESULT_OK,new Intent().putExtra("id",a.id));finish();
        });
        if(id!=null)button("削除",false,()->new AlertDialog.Builder(this).setMessage(a.time()+" のアラームを削除しますか？")
                .setNegativeButton("キャンセル",null).setPositiveButton("削除",(d,w)->{Timetable.delete(this,a);finish();}).show());
    }
    String time(){return String.format(java.util.Locale.ROOT,"%02d:%02d",hour,minute);}
    int mask(){int v=0;for(int n=0;n<7;n++)if(checks[n].isChecked())v|=1<<n;return v;}
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putInt("h",hour);b.putInt("m",minute);b.putInt("days",mask());b.putBoolean("on",enabled.isChecked());b.putString("playlist",playlist.getText().toString());}
}
