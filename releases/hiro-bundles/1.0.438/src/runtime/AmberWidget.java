package app.hiro.volumeace;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.util.SparseArray;
import android.widget.RemoteViews;
import java.util.Locale;

public final class AmberWidget extends AppWidgetProvider {
    private static final String[] KEYS = {"ring", "notification", "media", "alarm", "voice", "system"};
    private static final int[] STREAMS = {2, 5, 3, 4, 0, 1};
    private static final String SLIDERS = "app.hiro.volumeace.OPEN_SLIDERS";
    private static final SparseArray<int[]> lastValues = new SparseArray<>();
    private static Locale language;

    @Override public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        update(c,manager,ids,true);
    }
    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager manager, int id, Bundle opts) {
        update(c,manager,new int[]{id},true);
    }
    @Override public void onDeleted(Context c,int[] ids) {
        for (int id:ids) lastValues.remove(id);
    }
    @Override public void onDisabled(Context c) {
        lastValues.clear();
    }
    public static void refresh(Context c) {
        AppWidgetManager m=AppWidgetManager.getInstance(c);
        if (m!=null) update(c,m,m.getAppWidgetIds(new ComponentName(c,AmberWidget.class)),false);
    }
    public static void sendIfPlaced(Context c,Intent original) {
        ComponentName provider=original.getComponent();
        AppWidgetManager m=AppWidgetManager.getInstance(c);
        if (provider!=null && m!=null && m.getAppWidgetIds(provider).length>0) c.sendBroadcast(original);
    }
    public static void forward(Context c,Intent original) {
        sendIfPlaced(c,original);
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
    static int[] readValues(Context c) {
        AudioManager audio=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);
        boolean quiet=audio.getRingerMode()!=AudioManager.RINGER_MODE_NORMAL;
        int[] values=new int[STREAMS.length];
        for (int i=0;i<STREAMS.length;i++) {
            int stream=STREAMS[i], volume=audio.getStreamVolume(stream), max=audio.getStreamMaxVolume(stream);
            boolean muted=volume==0 || (i<2 && quiet) || (Build.VERSION.SDK_INT>=23 && audio.isStreamMute(stream));
            values[i]=muted ? -1 : max<=0 ? 0 : Math.min(100,Math.round(volume*100f/max));
        }
        return values;
    }
    static void update(Context c,AppWidgetManager manager,int[] ids,boolean full) {
        if (ids==null || ids.length==0) return;
        Locale locale=c.getResources().getConfiguration().locale;
        if (!locale.equals(language)) {lastValues.clear();language=locale;}
        int[] values=readValues(c);
        for (int widget:ids) {
            int[] old=full ? null : lastValues.get(widget);
            int mask=0;
            for (int i=0;i<values.length;i++) if (old==null || old[i]!=values[i]) mask|=1<<i;
            if (mask==0) continue;
            RemoteViews changes=render(c,values,mask,old==null);
            if (old==null) manager.updateAppWidget(widget,changes);
            else manager.partiallyUpdateAppWidget(widget,changes);
            lastValues.put(widget,values);
        }
    }
    static RemoteViews render(Context c,int[] values,int mask,boolean full) {
        RemoteViews views=new RemoteViews(c.getPackageName(),id(c,"layout","panel"));
        if (full) {
            Intent open=new Intent(SLIDERS).setClassName(c,"it.braincrash.volumeace.VolumeAce")
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent tap=PendingIntent.getActivity(c,0,open,PendingIntent.FLAG_UPDATE_CURRENT |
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
