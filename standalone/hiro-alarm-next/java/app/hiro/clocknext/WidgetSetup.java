package app.hiro.clocknext;
import android.appwidget.*;
import android.content.*;
import android.os.*;
public final class WidgetSetup extends Page {
    int widget;
    private boolean creatingAlarm;
    private String bindingBeforeCreate;
    @Override protected void onCreate(Bundle b){
        super.onCreate(b);setResult(RESULT_CANCELED);
        if(b!=null){
            creatingAlarm=b.getBoolean("creatingAlarm");
            bindingBeforeCreate=b.getString("bindingBeforeCreate");
        }
        widget=getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID);
    }
    private boolean stillBound(){
        AppWidgetProviderInfo info=getSystemService(AppWidgetManager.class).getAppWidgetInfo(widget);
        return info!=null && new ComponentName(this,AlarmWidget.class).equals(info.provider);
    }
    @Override protected void onResume(){
        super.onResume();
        if(!stillBound()){finish();return;}
        showChoices();
    }
    private void showChoices(){
        page("表示するアラーム");
        for(Alarm a:Timetable.all(this))button(a.time()+"   "+a.pattern()+(a.playlist.isEmpty()?"":"   "+a.playlist),false,()->select(a.id));
        button("＋  アラームを作成",true,()->{
            if(creatingAlarm)return;
            bindingBeforeCreate=Timetable.string(this,AlarmWidget.key(widget),null);
            creatingAlarm=true;
            startActivityForResult(new Intent(this,Editor.class),1);
        });
    }
    void select(String id){
        if(!stillBound()){finish();return;}
        if(id==null || Timetable.load(this,id)==null){
            message("このアラームは削除されました");showChoices();return;
        }
        String key=AlarmWidget.key(widget),previous=Timetable.string(this,key,null);
        SharedPreferences prefs=Timetable.prefs(this);
        if(!prefs.edit().putString(key,id).commit()){
            // commit can change the in-process value even if the disk write failed.
            prefs.edit().putString(key,previous).commit();
            message("ウィジェットの設定を保存できませんでした");return;
        }
        AlarmWidget.updateWidgets(this,getSystemService(AppWidgetManager.class),new int[]{widget});
        finishConfigured();
    }
    private void finishConfigured(){
        setResult(RESULT_OK,new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widget));finish();
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        state.putBoolean("creatingAlarm",creatingAlarm);
        state.putString("bindingBeforeCreate",bindingBeforeCreate);
    }
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);
        if(req!=1 || isFinishing())return;
        boolean fromCreate=creatingAlarm;creatingAlarm=false;
        if(result!=RESULT_OK || data==null)return;
        if(!stillBound()){finish();return;}
        String current=Timetable.string(this,AlarmWidget.key(widget),null);
        if(fromCreate && current!=null && !current.equals(bindingBeforeCreate) && Timetable.load(this,current)!=null){
            // Another configuration screen already assigned this widget while the editor was open.
            message("別の画面で選んだアラームを表示します");finishConfigured();return;
        }
        select(data.getStringExtra("id"));
    }
}
