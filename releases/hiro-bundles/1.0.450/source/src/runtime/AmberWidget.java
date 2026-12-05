package app.hiro.volumeace;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.util.SparseArray;
import android.widget.RemoteViews;
import java.util.Locale;

public final class AmberWidget extends AppWidgetProvider {
    private static final String[] KEYS = {"ring", "notification", "media", "alarm", "voice", "system"};
    private static final String SLIDERS = "app.hiro.volumeace.OPEN_SLIDERS";
    // Previous releases used request 0 with SINGLE_TOP. PendingIntent reuse only replaces extras.
    private static final int SLIDER_REQUEST = 1;
    private static final SparseArray<int[]> lastValues = new SparseArray<>();
    private static Locale language;

    @Override public void onReceive(Context c, Intent intent) {
        if (WidgetRecovery.handleRetry(c,intent)) return;
        super.onReceive(c,intent);
    }
    @Override public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        bind(c,manager,ids);
    }
    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager manager, int id, Bundle opts) {
        bind(c,manager,new int[]{id});
    }
    private static void bind(Context c,AppWidgetManager manager,int[] ids) {
        if (ids==null || ids.length==0) return;
        WidgetRecovery.ensure(c);
        // A host rebind needs a complete snapshot, even if its last percentages still match.
        for (int id:ids) lastValues.remove(id);
        if (canRefresh(c)) update(c,manager,ids,true);
    }
    @Override public void onDeleted(Context c,int[] ids) {
        for (int id:ids) lastValues.remove(id);
    }
    @Override public void onRestored(Context c,int[] oldIds,int[] newIds) {
        // AppWidgetProvider calls onUpdate with the new IDs after delivering the mapping.
        for (int id:oldIds) lastValues.remove(id);
    }
    @Override public void onDisabled(Context c) {
        lastValues.clear();
        WidgetRecovery.removed(c);
    }
    public static void refresh(Context c) {
        AppWidgetManager m=AppWidgetManager.getInstance(c);
        if (m!=null) update(c,m,m.getAppWidgetIds(new ComponentName(c,AmberWidget.class)),false);
    }
    private static boolean canRefresh(Context c) {
        // Opted-out users still need one-shot stock actions and host binds. They have no wake monitor.
        return VolumeMonitor.screenVisible(c) || !VolumeMonitor.displayRequested(c);
    }
    public static void sendIfPlaced(Context c,Intent original) {
        if (canRefresh(c)) sendPlaced(c,original);
    }
    private static void sendPlaced(Context c,Intent original) {
        ComponentName provider=original.getComponent();
        AppWidgetManager m=AppWidgetManager.getInstance(c);
        if (provider!=null && m!=null && m.getAppWidgetIds(provider).length>0) c.sendBroadcast(original);
    }
    public static void forward(Context c,Intent original) {
        if (!canRefresh(c)) return;
        sendPlaced(c,original);
        refresh(c);
    }
    public static int layoutForLaunch(Activity a,int preferred) {
        Intent i=a.getIntent();
        return i!=null && SLIDERS.equals(i.getAction()) ? 0 : preferred;
    }
    static int id(Context c,String type,String name) {
        int id=c.getResources().getIdentifier("hiro_va_"+name,type,c.getPackageName());
        if (id==0) throw new IllegalStateException("Missing widget resource "+name);
        return id;
    }
    static void update(Context c,AppWidgetManager manager,int[] ids,boolean full) {
        if (ids!=null && ids.length>0) sample(c,manager,ids,full,VolumeLevels.ALL,new VolumeLevels());
    }
    static boolean sample(Context c,AppWidgetManager manager,int[] ids,boolean full,int requested,VolumeLevels levels) {
        Locale locale=c.getResources().getConfiguration().locale;
        if (!locale.equals(language)) {lastValues.clear();language=locale;}
        int mask=full || !levels.initialized ? VolumeLevels.ALL : requested;
        for(int widget:ids) if(lastValues.get(widget)==null) {mask=VolumeLevels.ALL;break;}
        boolean changed=levels.read(c,mask);
        for (int widget:ids) {
            int[] old=full ? null : lastValues.get(widget);
            int redraw=0;
            for(int i=0;i<KEYS.length;i++) {
                int bit=1<<i;
                if ((mask & bit)!=0 && (old==null || old[i]!=levels.percent[i])) redraw|=bit;
            }
            if (redraw==0) continue;
            RemoteViews changes=render(c,levels.percent,redraw,old==null);
            if (old==null) {
                manager.updateAppWidget(widget,changes);
                lastValues.put(widget,levels.percent.clone());
            } else {
                manager.partiallyUpdateAppWidget(widget,changes);
                for(int i=0;i<KEYS.length;i++) if ((redraw & (1<<i))!=0) old[i]=levels.percent[i];
            }
        }
        return changed;
    }
    static RemoteViews render(Context c,int[] values,int mask,boolean full) {
        RemoteViews views=new RemoteViews(c.getPackageName(),id(c,"layout","panel"));
        if (full) {
            Intent open=new Intent(SLIDERS).setClassName(c,"it.braincrash.volumeace.VolumeAce")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent tap=PendingIntent.getActivity(c,SLIDER_REQUEST,open,PendingIntent.FLAG_UPDATE_CURRENT |
                    (Build.VERSION.SDK_INT>=23 ? PendingIntent.FLAG_IMMUTABLE : 0));
            views.setOnClickPendingIntent(id(c,"id","root"),tap);
        }
        for (int i=0;i<KEYS.length;i++) {
            if ((mask & (1<<i))==0) continue;
            String key=KEYS[i];
            int percent=values[i];
            String value=percent>0 ? percent+"%" : "";
            String spoken=percent<0 ? c.getString(id(c,"string","mute")) : percent+"%";
            views.setTextViewText(id(c,"id","value_"+key),value);
            views.setImageViewResource(id(c,"id","bar_"+key),id(c,"drawable","meter_"+Math.round(Math.max(0,percent)*16f/100)));
            views.setContentDescription(id(c,"id","row_"+key),c.getString(id(c,"string",key))+" "+spoken);
        }
        return views;
    }
}
