package app.hiro.clock;
import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.widget.RemoteViews;

public final class AlarmWidget extends AppWidgetProvider {
    static final String TOGGLE="app.hiro.clock.TOGGLE";
    static final String MINUTE="app.hiro.clock.WIDGET_MINUTE";
    private static final android.util.SparseLongArray shownMinutes=new android.util.SparseLongArray();
    static String key(int id){return "widget."+id;}
    static void refresh(Context c){
        AppWidgetManager m=c.getSystemService(AppWidgetManager.class);
        if(m==null)return;
        updateWidgets(c,m,m.getAppWidgetIds(new ComponentName(c,AlarmWidget.class)));
    }
    static void update(Context c,AppWidgetManager m,int w){
        Alarm a=Timetable.load(c,Timetable.string(c,key(w),""));
        long minutes=a==null?0:AlarmCard.minutesLeft(a.enabled,a.due,System.currentTimeMillis());
        RemoteViews view;
        if(a==null){
            view=new RemoteViews(c.getPackageName(),R.layout.widget_empty);
            Intent pick=new Intent(c,WidgetSetup.class).setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,w);
            view.setOnClickPendingIntent(R.id.hiro_alarm_choose,PendingIntent.getActivity(c,w,pick,Timetable.FLAGS));
        }else{
            Intent i=Timetable.identity(c,AlarmWidget.class,TOGGLE,a.id,w).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,w);
            i.setData(i.getData().buildUpon().appendPath(a.enabled?"off":"on").appendPath(Long.toString(a.switchRevision)).build());
            i.putExtra("enabled",!a.enabled).putExtra("revision",a.switchRevision);
            view=AlarmCard.withMinutes(c,a.hour,a.minute,a.enabled,a.vibrate,minutes,Timetable.editor(c,a.id),PendingIntent.getBroadcast(c,w,i,Timetable.FLAGS));
        }
        m.updateAppWidget(w,view);
        shownMinutes.put(w,minutes);
    }
    // One non-wakeup alarm shared by all widgets. Only the remaining-time label changes on a tick.
    static void scheduleMinutes(Context c,AppWidgetManager manager){
        long now=System.currentTimeMillis(), next=Long.MAX_VALUE;
        for(int w:manager.getAppWidgetIds(new ComponentName(c,AlarmWidget.class))){
            String id=Timetable.string(c,key(w),null);
            if(id==null)continue;
            Alarm a=Timetable.load(c,id);
            if(a==null)continue;
            long minutes=AlarmCard.minutesLeft(a.enabled,a.due,now);
            if(shownMinutes.get(w,-1)!=minutes){
                RemoteViews changes=new RemoteViews(c.getPackageName(),R.layout.widget_vibration_card);
                AlarmCard.setRemaining(c,changes,minutes);
                manager.partiallyUpdateAppWidget(w,changes);
                shownMinutes.put(w,minutes);
            }
            if(minutes>0)next=Math.min(next,a.due-(minutes-1)*60000);
        }
        AlarmManager alarms=c.getSystemService(AlarmManager.class);
        Intent tick=new Intent(c,AlarmWidget.class).setAction(MINUTE);
        if(next==Long.MAX_VALUE){
            PendingIntent old=PendingIntent.getBroadcast(c,0,tick,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_NO_CREATE);
            if(old!=null){alarms.cancel(old);old.cancel();}
        }else{
            PendingIntent operation=PendingIntent.getBroadcast(c,0,tick,Timetable.FLAGS);
            try{
                alarms.setExact(AlarmManager.RTC,next,operation);
            }catch(SecurityException | IllegalStateException exactUnavailable){
                try{alarms.set(AlarmManager.RTC,next,operation);}
                catch(SecurityException | IllegalStateException unavailable){
                    android.util.Log.w("AlarmWidget","Minute update deferred",unavailable);
                }
            }
        }
    }
    @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){
        updateWidgets(c,m,ids);
    }
    static void updateWidgets(Context c,AppWidgetManager m,int[] ids){
        for(int w:ids)update(c,m,w);
        scheduleMinutes(c,m);
    }
    @Override public void onDeleted(Context c,int[] ids){
        SharedPreferences.Editor e=Timetable.prefs(c).edit();
        for(int w:ids){e.remove(key(w));shownMinutes.delete(w);}
        e.apply();scheduleMinutes(c,AppWidgetManager.getInstance(c));
    }
    @Override public void onReceive(Context c,Intent i){
        if(MINUTE.equals(i.getAction())){scheduleMinutes(c,AppWidgetManager.getInstance(c));return;}
        if(!TOGGLE.equals(i.getAction())){super.onReceive(c,i);return;}
        int w=i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1);
        String id=i.getStringExtra("id");
        if(id==null || !id.equals(Timetable.string(c,key(w),"")))return;
        Alarm a=Timetable.load(c,id);
        if(a==null || i.getLongExtra("revision",a.switchRevision)!=a.switchRevision)return;
        boolean enabled=i.getBooleanExtra("enabled",!a.enabled);
        if(a.enabled!=enabled){a.enabled=enabled;Timetable.save(c,a);}
    }
}
