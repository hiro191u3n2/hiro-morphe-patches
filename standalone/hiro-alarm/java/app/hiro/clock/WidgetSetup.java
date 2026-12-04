package app.hiro.clock;
import android.appwidget.*;
import android.content.*;
import android.os.*;
public final class WidgetSetup extends Page {
    int widget;
    @Override protected void onCreate(Bundle b){
        super.onCreate(b);setResult(RESULT_CANCELED);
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
        button("＋  アラームを作成",true,()->startActivityForResult(new Intent(this,Editor.class),1));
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
        setResult(RESULT_OK,new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widget));finish();
    }
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);if(req==1&&result==RESULT_OK&&data!=null)select(data.getStringExtra("id"));
    }
}
