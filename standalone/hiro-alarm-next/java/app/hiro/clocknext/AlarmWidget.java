package app.hiro.clocknext;
import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.widget.RemoteViews;

public final class AlarmWidget extends AppWidgetProvider {
    static final String TOGGLE="app.hiro.clocknext.TOGGLE";
    static final String MINUTE="app.hiro.clocknext.WIDGET_MINUTE";
    private static final android.util.SparseLongArray shownMinutes=new android.util.SparseLongArray();
    static String key(int id){return "widget."+id;}
    static boolean editTargetIsCurrent(Context c,Intent intent){
        if(!intent.hasExtra(AppWidgetManager.EXTRA_APPWIDGET_ID))return true;
        int widget=intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID);
        String assigned=Timetable.string(c,key(widget),null);
        return assigned!=null && assigned.equals(intent.getStringExtra("id"));
    }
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
            Intent edit=Timetable.identity(c,Editor.class,"edit",a.id,w)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,w);
            view=AlarmCard.withMinutes(c,a.hour,a.minute,a.enabled,a.vibrate,minutes,
                PendingIntent.getActivity(c,w,edit,Timetable.FLAGS),PendingIntent.getBroadcast(c,w,i,Timetable.FLAGS));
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
                RemoteViews changes=new RemoteViews(c.getPackageName(),R.layout.widget_voice_card);
                AlarmCard.setRemaining(c,changes,minutes,a.time());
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
        Reconcile.onOpen(c);
        updateWidgets(c,m,ids);
    }
    static void updateWidgets(Context c,AppWidgetManager m,int[] ids){
        for(int w:ids)update(c,m,w);
        scheduleMinutes(c,m);
    }
    private static String restoredFrom(int widget){return "widgetRestoredFrom."+widget;}
    @Override public void onRestored(Context c,int[] oldIds,int[] newIds){
        SharedPreferences prefs=Timetable.prefs(c);
        java.util.Set<Integer> destinations=new java.util.HashSet<>();
        for(int id:newIds)destinations.add(id);
        java.util.Map<String,String> changes=new java.util.LinkedHashMap<>();
        for(int i=0;i<newIds.length;i++){
            int old=oldIds[i],target=newIds[i];
            String source=Integer.toString(old);
            if(source.equals(Timetable.string(c,restoredFrom(target),null)))continue;
            if(!destinations.contains(old)){
                changes.put(key(old),null);changes.put(restoredFrom(old),null);
            }
            changes.put(key(target),Timetable.string(c,key(old),null));
            changes.put(restoredFrom(target),source);
        }
        if(!changes.isEmpty()){
            // Read the entire mapping before modifying it: IDs can overlap or swap.
            // Keep each replay marker in the same transaction as its new assignment.
            SharedPreferences.Editor move=prefs.edit(),undo=prefs.edit();
            for(java.util.Map.Entry<String,String> item:changes.entrySet()){
                String field=item.getKey();
                undo.putString(field,Timetable.string(c,field,null));
                move.putString(field,item.getValue());
            }
            if(!move.commit()){undo.commit();return;}
        }
        AppWidgetManager manager=AppWidgetManager.getInstance(c);
        android.os.Bundle done=new android.os.Bundle();
        done.putBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED,true);
        for(int id:oldIds)shownMinutes.delete(id);
        for(int id:newIds){
            shownMinutes.delete(id);
            if(!manager.getAppWidgetOptions(id).getBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED))
                manager.updateAppWidgetOptions(id,done);
        }
    }
    @Override public void onDeleted(Context c,int[] ids){
        SharedPreferences.Editor e=Timetable.prefs(c).edit();
        for(int w:ids){e.remove(key(w)).remove(restoredFrom(w));shownMinutes.delete(w);}
        e.apply();scheduleMinutes(c,AppWidgetManager.getInstance(c));
    }
    @Override public void onReceive(Context c,Intent i){
        if(MINUTE.equals(i.getAction())){scheduleMinutes(c,AppWidgetManager.getInstance(c));return;}
        if(!TOGGLE.equals(i.getAction())){super.onReceive(c,i);return;}
        int w=i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1);
        String id=i.getStringExtra("id");
        if(id==null || w<0)return;
        Reconcile.onOpen(c);
        Alarm a=id.equals(Timetable.string(c,key(w),""))?Timetable.load(c,id):null;
        if(a!=null && i.getLongExtra("revision",a.switchRevision)==a.switchRevision){
            boolean enabled=i.getBooleanExtra("enabled",!a.enabled);
            if(a.enabled!=enabled){a.enabled=enabled;if(Timetable.save(c,a))return;}
        }
        // A launcher can replay an old card after missing the update that replaced it.
        refresh(c);
    }
}
