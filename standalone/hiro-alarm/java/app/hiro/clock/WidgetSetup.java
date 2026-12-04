package app.hiro.clock;
import android.appwidget.*;
import android.content.*;
import android.os.*;
public final class WidgetSetup extends Page {
    int widget;
    @Override protected void onCreate(Bundle b){
        super.onCreate(b);setResult(RESULT_CANCELED);
        widget=getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID);
        AppWidgetProviderInfo info=getSystemService(AppWidgetManager.class).getAppWidgetInfo(widget);
        if(info==null||!new ComponentName(this,AlarmWidget.class).equals(info.provider)){finish();return;}
        page("表示するアラーム");
        for(Alarm a:Timetable.all(this))button(a.time()+"   "+a.pattern()+(a.playlist.isEmpty()?"":"   "+a.playlist),false,()->select(a.id));
        button("＋  アラームを作成",true,()->startActivityForResult(new Intent(this,Editor.class),1));
    }
    void select(String id){
        if(Timetable.load(this,id)==null)return;
        Timetable.prefs(this).edit().putString(AlarmWidget.key(widget),id).commit();
        AlarmWidget.updateWidgets(this,getSystemService(AppWidgetManager.class),new int[]{widget});
        setResult(RESULT_OK,new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widget));finish();
    }
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);if(req==1&&result==RESULT_OK&&data!=null)select(data.getStringExtra("id"));
    }
}
