import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Telephony;
import android.service.notification.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37, manifest=Config.NONE, shadows=ActionReplay.SmsDefaults.class)
public class ActionReplay extends QueueReplay {
 @Implements(Telephony.Sms.class)
 public static class SmsDefaults {
   @Implementation protected static String getDefaultSmsPackage(Context context) { return "test.sms"; }
 }
 @Before public void newProcessState()throws Exception{
   for(String name:List.of("messages","posted","claims")){
     var f=cl("app.hiro.copysms.SmsEvents").getDeclaredField(name);f.setAccessible(true);
     Object value=f.get(null);if(value instanceof Map)m(value).clear();else ((Collection)value).clear();
   }
 }
 static Map m(Object o){return (Map)o;}
 int votes;
 boolean notificationFirst;
 static final String TEXT="認証コード：123456";
 String incomingText=TEXT;
 private void checkActions(boolean r,boolean d,String label,int semantic,String pkg,String text,boolean readExpected,boolean dismissExpected)throws Exception{
  read=r;dismiss=d;
  Context app=RuntimeEnvironment.getApplication();
  if(notificationFirst)assertNull(run(true,"お知らせ"));else assertEquals("123456",run(true,incomingText));
  String ln="io.github.jd1378.otphelper.NotificationListener";
  NotificationListenerService service=(NotificationListenerService)cl(ln).getConstructor().newInstance();
  set(service,"android.content.ContextWrapper","mBase",app);
  set(service,ln,"g",lastSettings);set(service,ln,"h",lastHolder);set(service,ln,"j",lastIgnored);
  Intent intent=new Intent("read.test.action").setPackage(app.getPackageName());
  BroadcastReceiver tapped=new BroadcastReceiver(){public void onReceive(Context c,Intent i){votes++;}};
  app.registerReceiver(tapped,new IntentFilter(intent.getAction()),Context.RECEIVER_NOT_EXPORTED);
  PendingIntent tap=PendingIntent.getBroadcast(app,23,intent,PendingIntent.FLAG_IMMUTABLE);
  var action=new Notification.Action.Builder(0,label,tap).setSemanticAction(semantic).build();
  var notice=new Notification.Builder(app,"sms").setSmallIcon(android.R.drawable.ic_dialog_info)
       .setContentTitle("1234").setContentText(text).addAction(action).build();
  var sbn=new StatusBarNotification(pkg,pkg,88,null,12121,0,notice,android.os.Process.myUserHandle(),null,System.currentTimeMillis());
  ShadowNotificationListenerService system=Shadows.shadowOf(service);
  system.addActiveNotification(sbn);
  service.onNotificationPosted(sbn);
  if(notificationFirst){ assertEquals(0,votes); assertEquals(1,service.getActiveNotifications().length); assertEquals("123456",run(true,incomingText)); }
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1600));
  app.unregisterReceiver(tapped);
  assertEquals("read PendingIntent deliveries",readExpected?1:0,votes);
  assertEquals("remaining SMS notification count",dismissExpected?0:1,service.getActiveNotifications().length);
 }
 @Test public void validityFieldAfterLineBreakDoesNotTurnIntoPartOfTheCode() throws Exception {
  incomingText="認証コード：１２３４５６\n１０分間有効です。";
  checkActions(true,true,"既読にする",0,"test.sms","認証コード：123456 10分間有効です。",true,true);
 }
 @Test public void arabicIndicDigitsInDeliveredBodyMatchVisibleAsciiCode() throws Exception {
  incomingText="verification code: ١٢٣٤٥٦";
  checkActions(true,true,"Mark as read",Notification.Action.SEMANTIC_ACTION_MARK_AS_READ,
    "test.sms","verification code: 123456",true,true);
 }
 @Test public void stockPersianHyphenatedCodeMatchesTheSameNotificationAfterSms() throws Exception {
  incomingText="verification code: ۱۲۳----۴۵۶";
  checkActions(true,true,"既読にする",0,"test.sms","verification code: 123----456",true,true);
 }
 @Test public void longerNumberWithRepeatedHyphensBeforeCopiedDigitsIsAnotherMessage() throws Exception {
  incomingText="verification code: 123456";
  checkActions(true,true,"Mark as read",2,"test.sms","٩----١٢٣٤٥٦",false,false);
 }
 @Test public void longerNumberWithRepeatedHyphensAfterCopiedDigitsIsAnotherMessage() throws Exception {
  incomingText="verification code: 123456";
  checkActions(true,true,"Mark as read",2,"test.sms","١٢٣٤٥٦----٩",false,false);
 }
 @Test public void unknownNumericSuffixIsNotTreatedAsAValidityField() throws Exception {
  incomingText="認証コード：１２３４５６。";
  checkActions(true,true,"既読にする",0,"test.sms","認証コード：123456 10",false,false);
 }
 @Test public void groupedFullWidthSmsIsCopiedAndMatchedToIndependentlyFormattedNotification()throws Exception{
  incomingText="本人確認用のコードは１２３‐４５６です。";
  checkActions(true,true,"既読にする",0,"test.sms","本人確認用のコードは１２３‑４５６です。",true,true);
 }
 @Test public void reverseEvents()throws Exception{notificationFirst=true;checkActions(true,true,"既読にする",0,"test.sms",TEXT,true,true);}
 @Test public void markOnlyJapanese()throws Exception{checkActions(true,false,"既読にする",0,"test.sms",TEXT,true,false);}
 @Test public void styledReadButtonResolvesAfterReceivingTheSms()throws Exception{
  checkActions(true,true,"\u2068既読にする\u2069",0,"test.sms",TEXT,true,true);
 }
 @Test public void explicitlyNonLocalButtonNeverReceivesReadWithTheSameLabelPrefix()throws Exception{
  checkActions(true,false,"\u200eすべて既読にする\u200e",Notification.Action.SEMANTIC_ACTION_MARK_AS_READ,"test.sms",TEXT,false,false);
 }
 @Test public void dismissOnly()throws Exception{checkActions(false,true,"既読にする",0,"test.sms",TEXT,false,true);}
 @Test public void bothEnglishSemanticAction()throws Exception{checkActions(true,true,"Read",Notification.Action.SEMANTIC_ACTION_MARK_AS_READ,"test.sms",TEXT,true,true);}
 @Test public void bothOff()throws Exception{checkActions(false,false,"既読にする",0,"test.sms",TEXT,false,false);}
 @Test public void unreadActionNeverSent()throws Exception{checkActions(true,true,"未読にする",0,"test.sms",TEXT,false,true);}
 @Test public void wrongSourcePreserved()throws Exception{checkActions(true,true,"既読にする",0,"unrelated.app",TEXT,false,false);}
 @Test public void contentsHiddenPreserved()throws Exception{checkActions(true,true,"既読にする",0,"test.sms","Sensitive notification content hidden",false,false);}
}
