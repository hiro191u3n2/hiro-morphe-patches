import android.content.*;
import android.provider.Telephony;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37, manifest=Config.NONE)
public class QueueReplay {
 public static boolean ignoreOrigin;
 private static Object request;
 public static void capture(Object work) { assertNull("Unexpected second work request", request);request=work; }
 boolean read, dismiss;
 Object lastSettings,lastHolder,lastIgnored,historyDb;
 boolean maskHistory;
 static Class<?> cl(String n)throws Exception{return Class.forName(n);}
 static Object allocate(String n)throws Exception {
  var unsafe=cl("sun.misc.Unsafe").getDeclaredField("theUnsafe");unsafe.setAccessible(true);
  return unsafe.getType().getMethod("allocateInstance",Class.class).invoke(unsafe.get(null),cl(n));
 }
 static void set(Object target, String owner, String name, Object value)throws Exception {
  var f=cl(owner).getDeclaredField(name);f.setAccessible(true);f.set(target,value);
 }
 static Object get(Object target,String name)throws Exception{return target.getClass().getField(name).get(target);}
 @Before public void reset(){request=null;ignoreOrigin=false;}
 String run(boolean copy, String...parts)throws Exception {
  Object[] pdus=new Object[parts.length];
  for(int i=0;i<parts.length;i++)pdus[i]=SmsReplay.pdu(parts[i],parts.length,i+1);
  Intent incoming=new Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION);
  incoming.putExtra("format","3gpp").putExtra("pdus",pdus);
  return runPdus(copy, incoming, "1234");
 }
 String runPdus(boolean copy, Intent incoming, String expectedOrigin)throws Exception {
  return runPdus(copy,incoming,expectedOrigin,RuntimeEnvironment.getApplication());
 }
 String runPdus(boolean copy, Intent incoming, String expectedOrigin, Context app)throws Exception {
  Class<?> defs=cl("p7.d"), engine=cl("n.f3");
  Object extractor=engine.getConstructor(List.class,List.class,List.class).newInstance(
    defs.getField("a").get(null),defs.getField("d").get(null),defs.getField("e").get(null));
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
  if(request==null)return null;
  Object spec=get(request,"b");
  assertEquals("io.github.jd1378.otphelper.worker.CodeDetectedWorker",get(spec,"c"));
  assertEquals(true,get(spec,"q"));
  Object data=get(spec,"e");
  Map<?,?> fields=(Map<?,?>)get(data,"a");assertEquals(expectedOrigin,fields.get("smsOrigin"));
  assertEquals(true,fields.get("is_sms"));
  Object cfg=cl("a7.d0").getConstructor().newInstance();
  set(cfg,"a7.d0","modeOfOperation_",1);
  set(cfg,"a7.d0","isAutoCopyEnabled_",copy);set(cfg,"a7.d0","isHistoryDisabled_",historyDb==null);
  if(historyDb!=null)set(cfg,"a7.d0","shouldReplaceCodeInHistory_",maskHistory);
  Object prefs=Proxy.newProxyInstance(cl("j7.e").getClassLoader(),new Class<?>[]{cl("j7.e")},(p,m,args)->{
   if(m.getName().equals("k"))return cfg;throw new UnsupportedOperationException(m.toString());
  });
  String wn="io.github.jd1378.otphelper.worker.CodeDetectedWorker";
  Object worker=allocate(wn),params=allocate("androidx.work.WorkerParameters");
  set(params,"androidx.work.WorkerParameters","b",data);
  set(worker,"b6.y","a",app);set(worker,"b6.y","b",params);
  if(historyDb!=null)set(worker,wn,"g",historyDb);
  set(worker,wn,"h",prefs);set(worker,wn,"i",ignored);set(worker,wn,"j",holder);
  Object result=cl(wn).getMethod("c",cl("w7.c")).invoke(worker,new Object[]{null});
  assertEquals("b6.w",result.getClass().getName());
  var clip=app.getSystemService(ClipboardManager.class).getPrimaryClip();
  if (clip==null)return null;
  assertEquals("",clip.getDescription().getLabel());assertTrue(clip.getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE"));
  return clip.getItemAt(0).getText().toString();
 }
 @Test public void deliveredSmsWithScreenOffAndHistoryDisabled() throws Exception {
  Context app=RuntimeEnvironment.getApplication();
  android.os.PowerManager power=app.getSystemService(android.os.PowerManager.class);
  android.app.KeyguardManager keyguard=app.getSystemService(android.app.KeyguardManager.class);
  Shadows.shadowOf(power).setIsInteractive(false);
  Shadows.shadowOf(keyguard).setIsDeviceLocked(true);
  assertFalse(power.isInteractive());
  assertTrue(keyguard.isDeviceLocked());
  assertEquals("123456", run(true, "認証番号：123456"));
  assertNotNull(request);
 }
 @Test public void singleJapanese()throws Exception{assertEquals("123456",run(true,"認証番号：123456"));assertNotNull(request);}
 @Test public void splitJapanese()throws Exception{assertEquals("123456",run(true,"認証コード：12","3456"));assertNotNull(request);}
 @Test public void ignoredPhrase()throws Exception{assertNull(run(true,"discount code: 123456"));assertNull(request);}
 @Test public void ignoredSender()throws Exception{ignoreOrigin=true;assertNull(run(true,"認証番号：123456"));assertNull(request);}
 @Test public void ordinaryText()throws Exception{assertNull(run(true,"お知らせです。"));assertNull(request);}
 @Test public void copyDisabled()throws Exception{assertNull(run(false,"認証番号：123456"));assertNotNull(request);}
}
