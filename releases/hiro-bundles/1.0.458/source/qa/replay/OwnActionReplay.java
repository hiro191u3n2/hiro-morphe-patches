import android.app.*;
import android.content.*;
import android.content.res.*;
import android.os.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37, manifest=Config.NONE)
public class OwnActionReplay extends QueueReplay {
 static final int ID=2131230793;
 Context context;
 NotificationManager manager;
 void setup()throws Exception{
   var app=RuntimeEnvironment.getApplication();
   Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
   AssetManager assets=AssetManager.class.getConstructor().newInstance();
   assertTrue((int)AssetManager.class.getMethod("addAssetPath",String.class).invoke(assets,System.getProperty("source.apk"))>0);
   Resources base=app.getResources();
   Resources resources=new Resources(assets,base.getDisplayMetrics(),base.getConfiguration());
   context=new ContextWrapper(app){@Override public Resources getResources(){return resources;}};
   manager=context.getSystemService(NotificationManager.class);
   manager.createNotificationChannel(new NotificationChannel(context.getString(2131558472),"codes",4));
 }
 Notification detect(String code,String origin)throws Exception {
   Bundle extras=new Bundle();
   extras.putString("code",code);extras.putString("packageName","sms.test");extras.putBoolean("is_sms",true);extras.putString("smsOrigin",origin);
   cl("c6.y").getMethod("Q",Context.class,Bundle.class,String.class,boolean.class).invoke(null,context,extras,code,false);
   assertEquals(1,manager.getActiveNotifications().length);
   return manager.getActiveNotifications()[0].getNotification();
 }
 Object click(PendingIntent tap)throws Exception {
   Intent intent=Shadows.shadowOf(tap).getSavedIntent();
   Class<?> type=cl("io.github.jd1378.otphelper.NotifActionReceiver");
   Object receiver=type.getConstructor().newInstance();
   set(receiver,type.getName(),"a",true);
   Object wm=allocate("c6.w");set(null,"c6.w","o",wm);set(null,"c6.w","p",wm);
   var queue=QueueReplay.class.getDeclaredField("request");queue.setAccessible(true);queue.set(null,null);
   ((BroadcastReceiver)receiver).onReceive(context,intent);
   Object captured=queue.get(null);
   assertNotNull(captured);
   return get(get(captured,"b"),"e");
 }
 void drain(Object data) throws Exception{
   Object cfg=cl("a7.d0").getConstructor().newInstance();
   Object prefs=java.lang.reflect.Proxy.newProxyInstance(cl("j7.e").getClassLoader(),new Class<?>[]{cl("j7.e")},(p,m,args)->cfg);
   String wn="io.github.jd1378.otphelper.worker.NotifActionWorker";
   Object worker=allocate(wn),params=allocate("androidx.work.WorkerParameters");
   set(params,"androidx.work.WorkerParameters","b",data);
   set(worker,"b6.y","a",context);set(worker,"b6.y","b",params);set(worker,wn,"g",prefs);
   assertEquals("b6.w",cl(wn).getMethod("c",cl("w7.c")).invoke(worker,new Object[]{null}).getClass().getName());
 }
 @Test public void staleActionNeverCopiesReplacement()throws Exception{
   setup();
   Notification first=detect("test-1111","1001");
   Object old=click(first.contentIntent);
   Notification second=detect("test-2222","1002");
   Object data=click(second.contentIntent);
   assertNull(context.getSystemService(ClipboardManager.class).getPrimaryClip());
   drain(old);
   if(Boolean.getBoolean("original")){
     assertEquals("test-2222",context.getSystemService(ClipboardManager.class).getPrimaryClip().getItemAt(0).getText().toString());
   }else{
     assertNull(context.getSystemService(ClipboardManager.class).getPrimaryClip());
     assertNotEquals(first.contentIntent,second.contentIntent);
     drain(data);
     assertEquals("test-2222",context.getSystemService(ClipboardManager.class).getPrimaryClip().getItemAt(0).getText().toString());
   }
 }
 @Test public void staleIgnoreNeverCancelsReplacement()throws Exception{
   if(Boolean.getBoolean("original"))return; // Original attempts to modify the ignored database on the wrong sender.
   setup();
   Notification first=detect("test-1111","1001");
   Object stale=click(first.actions[0].actionIntent);
   detect("test-2222","1002");
   drain(stale);
   assertEquals("1002",manager.getActiveNotifications()[0].getNotification().extras.getString("smsOrigin"));
 }
}
