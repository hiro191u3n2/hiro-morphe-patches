import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Telephony;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,manifest=Config.NONE)
public class OrderReplay extends OwnActionReplay {
 Object receive(String... parts)throws Exception {
  var captured=QueueReplay.class.getDeclaredField("request"); captured.setAccessible(true);captured.set(null,null);
  Object[] pdus=new Object[parts.length];
  for(int i=0;i<parts.length;i++)pdus[i]=SmsReplay.pdu(parts[i],parts.length,i+1);
  Intent incoming=new Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION);
  incoming.putExtra("format","3gpp").putExtra("pdus",pdus);
  Class<?> defs=cl("p7.d"), engine=cl("n.f3");
  Object extractor=engine.getConstructor(List.class,List.class,List.class).newInstance(
    defs.getField("a").get(null),defs.getField("d").get(null),defs.getField("e").get(null));
  Context app=RuntimeEnvironment.getApplication();
  org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.RECEIVE_SMS, android.Manifest.permission.READ_SMS);
  Object settings=allocate("h7.a"), holder=allocate("h7.d"), ignored=allocate("j7.d");
  lastSettings=settings;lastHolder=holder;lastIgnored=ignored;
  set(settings,"h7.a","d",dismiss);set(settings,"h7.a","e",read);
  set(settings,"h7.a","b",new CountDownLatch(0));set(settings,"h7.a","c",extractor);set(settings,"h7.a","f",cl("a7.t").getField("f").get(null));
  String rn="io.github.jd1378.otphelper.SmsListener";
  BroadcastReceiver receiver=(BroadcastReceiver)cl(rn).getConstructor().newInstance();
  set(receiver,rn,"a",true);set(receiver,rn,"c",settings);set(receiver,rn,"d",holder);set(receiver,rn,"e",ignored);
  Object wm=allocate("c6.w");
  set(null,"c6.w","p",wm);set(null,"c6.w","o",wm);
  receiver.onReceive(app,incoming);

  Object work=captured.get(null);assertNotNull(work);
  return get(get(work,"b"),"e");
 }
 void runDetection(Object data, boolean copy,boolean post)throws Exception {
   runDetection(data, copy, post, true);
 }
 void runDetection(Object data, boolean copy, boolean post, boolean smsMode)throws Exception {
   Context app=context; Object ignored=lastIgnored,holder=lastHolder;
  Object cfg=cl("a7.d0").getConstructor().newInstance();
  set(cfg,"a7.d0","modeOfOperation_",smsMode?1:0);
   set(cfg,"a7.d0","isAutoCopyEnabled_",copy);set(cfg,"a7.d0","isHistoryDisabled_",true); set(cfg,"a7.d0","isPostNotifEnabled_",post);
  Object prefs=Proxy.newProxyInstance(cl("j7.e").getClassLoader(),new Class<?>[]{cl("j7.e")},(p,m,args)->{
   if(m.getName().equals("k"))return cfg;throw new UnsupportedOperationException(m.toString());
  });
  String wn="io.github.jd1378.otphelper.worker.CodeDetectedWorker";
  Object worker=allocate(wn),params=allocate("androidx.work.WorkerParameters");
  set(params,"androidx.work.WorkerParameters","b",data);
  set(worker,"b6.y","a",app);set(worker,"b6.y","b",params);
  set(worker,wn,"h",prefs);set(worker,wn,"i",ignored);set(worker,wn,"j",holder);
  Object result=cl(wn).getMethod("c",cl("w7.c")).invoke(worker,new Object[]{null});
  assertEquals("b6.w",result.getClass().getName());

 }
 String clipboard(){
   var clip=context.getSystemService(ClipboardManager.class).getPrimaryClip();return clip==null?null:clip.getItemAt(0).getText().toString();
 }
 @Test public void oldestWorkerFinishingLastCannotOverwriteLatestUserFacingState()throws Exception {
   setup();
   Object a=receive("認証コード：111111");
   Object b=receive("認証コード：222222");
   runDetection(b,true,true);runDetection(a,true,true);
   String expected=Boolean.getBoolean("order.old")?"111111":"222222";
   assertEquals(expected,clipboard());assertEquals(expected,manager.getActiveNotifications()[0].getNotification().extras.getString("code"));
 }
 @Test public void successfulRetryPreservesTextSubsequentlyCopiedByUser()throws Exception {
   setup();Object a=receive("認証コード：111111");runDetection(a,true,true);
   context.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("","fixture user text"));
   runDetection(a,true,true);assertEquals(Boolean.getBoolean("order.old")?"111111":"fixture user text",clipboard());
 }
 @Test public void inputWithoutOrderCompletesUntilNewerStampedWorkIsPresented()throws Exception {
   if(Boolean.getBoolean("order.old"))return;
   setup();Object legacy=receive("認証コード：111111"), recent=receive("認証コード：222222");
   ((Map<?,?>)get(legacy,"a")).remove("hiro.display.order");
   runDetection(legacy,true,true);assertEquals("111111",clipboard());
   runDetection(recent,true,true);runDetection(legacy,true,true);assertEquals("222222",clipboard());
 }
 @Test public void workerRetriesClipboardAfterMissingSystemService()throws Exception {
   setup();Object a=receive("認証コード：111111");Context working=context;
   context=new ContextWrapper(working){@Override public Object getSystemService(String name){return Context.CLIPBOARD_SERVICE.equals(name)?null:super.getSystemService(name);}};
   runDetection(a,true,false);context=working;assertNull(clipboard());
   runDetection(a,true,false);assertEquals("111111",clipboard());
 }
 @Test public void stampFitsRealWorkManagerDataAtTheSizeBoundary()throws Exception {
   if(Boolean.getBoolean("order.old"))return;
   setup();
   Class<?> helper=cl("app.hiro.copysms.CopyOrder"),writer=cl("i5.x");
   var fit=helper.getMethod("fit",Map.class,Context.class);
   var serialize=writer.getDeclaredMethod("X",cl("b6.j"));
   java.util.LinkedHashMap<String,Object> fields=new java.util.LinkedHashMap<>();
   fields.put("is_sms",true);fields.put("code","123456");fields.put("smsOrigin","1234");
   fields.put("packageName","sms.test");
   fields.put("text","文".repeat(3520)+" 認証コード：123456");
   fit.invoke(null,fields,context);
   assertTrue(fields.get("hiro.display.order") instanceof String);
   assertTrue(((String)fields.get("text")).contains("123456"));
   Object data=cl("b6.j").getConstructor(java.util.LinkedHashMap.class).newInstance(fields);
   byte[] wire=(byte[])serialize.invoke(null,data);assertTrue(wire.length<=10240);assertTrue(wire.length>=10220);
 }
 @Test public void unavailablePrivatePreferencesStillAllowTheNewestPermittedWorker()throws Exception {
   if(Boolean.getBoolean("order.old"))return;
   setup();Object a=receive("認証コード：111111"),b=receive("認証コード：222222");
   Context working=context;
   context=new ContextWrapper(working){
     @Override public SharedPreferences getSharedPreferences(String name,int mode){
       if(name.equals("hiro_display_order"))throw new IllegalStateException("fixture storage unavailable");
       return super.getSharedPreferences(name,mode);
     }
   };
   runDetection(b,true,true);runDetection(a,true,true);
   assertEquals("222222",clipboard());
 }
 @Test public void restoredWorkerUsesPersistedHighWaterWithoutSavingSmsContent()throws Exception {
   if(Boolean.getBoolean("order.old"))return;
   setup();Object a=receive("認証コード：111111"),b=receive("認証コード：222222");
   runDetection(b,true,true);
   java.lang.reflect.Field last=cl("app.hiro.copysms.CopyOrder").getDeclaredField("owner");
   last.setAccessible(true);last.set(null,null);
   runDetection(a,true,true);
   assertEquals("222222",clipboard());
   for(Object v:context.getSharedPreferences("hiro_display_order",0).getAll().values())assertTrue(v instanceof Long);
 }
 @Test public void retryCannotResurrectExplicitlyDismissedDetectionNotification()throws Exception {
   setup();Object data=receive("認証コード：111111");runDetection(data,true,true);
   assertEquals(1,manager.getActiveNotifications().length);
   manager.cancel(ID);assertEquals(0,manager.getActiveNotifications().length);
   runDetection(data,true,true);
   assertEquals(Boolean.getBoolean("order.old")?1:0,manager.getActiveNotifications().length);
 }
 @Test public void missedNotificationPermissionCanRecoverOnNewAttempt()throws Exception {
   setup();Object data=receive("認証コード：111111");
   Shadows.shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
   runDetection(data,true,true);assertEquals(0,manager.getActiveNotifications().length);
   Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
   runDetection(data,true,true);assertEquals(1,manager.getActiveNotifications().length);
 }
 @Test public void explicitCopyOffStillHonored()throws Exception {
   setup();Object a=receive("認証コード：111111");Object b=receive("認証コード：222222");
   runDetection(a,true,true);runDetection(b,false,true);
   assertEquals("111111",clipboard());assertEquals("222222",manager.getActiveNotifications()[0].getNotification().extras.getString("code"));
 }
}
