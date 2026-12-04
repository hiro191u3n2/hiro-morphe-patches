package app.hiro.clock;
import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.widget.RemoteViews;

public final class AlarmWidget extends AppWidgetProvider {
    static final String TOGGLE="app.hiro.clock.TOGGLE";
    static String key(int id){return "widget."+id;}
    static void refresh(Context c){
        AppWidgetManager m=c.getSystemService(AppWidgetManager.class);
        if(m==null)return;
        for(int w:m.getAppWidgetIds(new ComponentName(c,AlarmWidget.class)))update(c,m,w);
    }
    static void update(Context c,AppWidgetManager m,int w){
        Alarm a=Timetable.load(c,Timetable.prefs(c).getString(key(w),""));
        RemoteViews view;
        if(a==null){
            view=new RemoteViews(c.getPackageName(),R.layout.widget_empty);
            Intent pick=new Intent(c,WidgetSetup.class).setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,w);
            view.setOnClickPendingIntent(R.id.hiro_alarm_choose,PendingIntent.getActivity(c,w,pick,Timetable.FLAGS));
        }else{
            Intent i=Timetable.identity(c,AlarmWidget.class,TOGGLE,a.id,w).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,w);
            view=AlarmCard.display(c,a.hour,a.minute,a.enabled,a.due,Timetable.editor(c,a.id),PendingIntent.getBroadcast(c,w,i,Timetable.FLAGS));
        }
        m.updateAppWidget(w,view);
    }
    @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){for(int w:ids)update(c,m,w);}
    @Override public void onDeleted(Context c,int[] ids){
        SharedPreferences.Editor e=Timetable.prefs(c).edit();for(int w:ids)e.remove(key(w));e.apply();
    }
    @Override public void onReceive(Context c,Intent i){
        if(!TOGGLE.equals(i.getAction())){super.onReceive(c,i);return;}
        int w=i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1);
        String id=i.getStringExtra("id");
        if(id==null || !id.equals(Timetable.prefs(c).getString(key(w),"")))return;
        Alarm a=Timetable.load(c,id);if(a!=null){a.enabled=!a.enabled;Timetable.save(c,a);}
    }
}
