package app.hiro.volumeace;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.*;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.widget.RemoteViews;

public final class AmberWidget extends AppWidgetProvider {
    private static final String[] KEYS = {"ring", "notification", "media", "alarm", "voice", "system"};
    private static final String[] ACTIONS = {"ring", "notif", "music", "alarm", "voice", "system"};
    private static final int[] STREAMS = {2, 5, 3, 4, 0, 1};

    @Override public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        update(c,manager,ids);
    }
    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager manager, int id, Bundle opts) {
        update(c,manager,new int[]{id});
    }
    public static void refresh(Context c) {
        AppWidgetManager m=AppWidgetManager.getInstance(c);
        if (m!=null) update(c,m,m.getAppWidgetIds(new ComponentName(c,AmberWidget.class)));
    }
    // These calls originate at the stock big-widget broadcast sites, also when the big widget is absent.
    public static void forward(Context c, Intent original) {
        c.sendBroadcast(original);
        refresh(c);
    }
    static int id(Context c,String type,String name) {
        int id=c.getResources().getIdentifier("hiro_va_"+name,type,c.getPackageName());
        if (id==0) throw new IllegalStateException("Missing widget resource "+name);
        return id;
    }
    static void update(Context c, AppWidgetManager manager, int[] ids) {
        if (ids==null || ids.length==0) return;
        manager.updateAppWidget(ids,render(c));
    }
    static RemoteViews render(Context c) {
        AudioManager audio=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);
        RemoteViews views=new RemoteViews(c.getPackageName(),id(c,"layout","panel"));
        boolean timed=PreferenceManager.getDefaultSharedPreferences(c).getLong("timedProfileEnd",0L)>10000;
        for (int i=0;i<KEYS.length;i++) {
            int stream=STREAMS[i], volume=audio.getStreamVolume(stream), max=audio.getStreamMaxVolume(stream);
            boolean muted=volume==0 || (Build.VERSION.SDK_INT>=23 && audio.isStreamMute(stream))
                    || ((i==0 || i==1) && audio.getRingerMode()!=AudioManager.RINGER_MODE_NORMAL);
            int percent=muted || max<=0 ? 0 : Math.min(100,Math.round(volume*100f/max));
            String value=muted ? c.getString(id(c,"string","mute")) : percent+"%";
            String key=KEYS[i];
            views.setTextViewText(id(c,"id","value_"+key),value);
            views.setImageViewResource(id(c,"id","bar_"+key),id(c,"drawable","meter_"+Math.round(percent*16f/100)));
            int row=id(c,"id","row_"+key);
            views.setContentDescription(row,c.getString(id(c,"string",key))+" "+value);
            Intent open=new Intent().setClassName(c,"it.braincrash.volumeace."+(timed?"VolumeAce":"KnobActivity"));
            open.setAction(ACTIONS[i]).putExtra("volumeID",stream);
            views.setOnClickPendingIntent(row,PendingIntent.getActivity(c,stream,open,
                    PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT>=23 ? PendingIntent.FLAG_IMMUTABLE : 0)));
        }
        return views;
    }
}
