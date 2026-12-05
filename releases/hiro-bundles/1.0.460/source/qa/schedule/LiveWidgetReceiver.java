package jp.co.yahoo.android.weather.feature.widget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import java.lang.reflect.InvocationTargetException;

/** Controlled manifest receiver mirroring the patched onReceive entry. DEX audit covers real APK. */
public class LiveWidgetReceiver extends BroadcastReceiver {
    public static int receives, consumed;
    @Override public void onReceive(Context ctx,Intent intent){
        receives++;
        try{
            java.lang.reflect.Method call=Class.forName("HiroLiveSchedule").getDeclaredMethod("receive",BroadcastReceiver.class,Context.class,Intent.class);
            call.setAccessible(true);if(Boolean.TRUE.equals(call.invoke(null,this,ctx,intent)))consumed++;
        }catch(InvocationTargetException ex){throw new AssertionError(ex.getCause());}
        catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }
}
