import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowNotificationManager;
import static org.junit.Assert.*;

/** The Robolectric manager records every notify even for blocked channels. Model Android's silent drop. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,manifest=Config.NONE,shadows=BlockedNotificationReplay.ChannelPolicy.class)
public class BlockedNotificationReplay {
 static boolean appBlocked, channelBlocked;
 @Implements(NotificationManager.class)
 public static class ChannelPolicy extends ShadowNotificationManager {
  @Implementation protected boolean areNotificationsEnabled() { return !appBlocked; }
  @Implementation protected NotificationChannel getNotificationChannel(String id) {
   if(channelBlocked)return new NotificationChannel(id,"fixture", NotificationManager.IMPORTANCE_NONE);
   return super.getNotificationChannel(id);
  }
  @Implementation protected void notify(String tag,int id,Notification value) {
   if(!appBlocked && !channelBlocked)super.notify(tag,id,value);
  }
 }
 @After public void reset(){appBlocked=channelBlocked=false;}
 @Test public void retryAfterReenablingCodeChannelPostsWithoutCopyingAgain()throws Exception { checkRetry(true); }
 @Test public void retryAfterReenablingAppNotificationsPostsWithoutCopyingAgain()throws Exception { checkRetry(false); }
 void checkRetry(boolean channel)throws Exception {
  OrderReplay app=new OrderReplay();app.reset();app.setup();
  Object work=app.receive("認証コード：123456");
  channelBlocked=channel;appBlocked=!channel;
  app.runDetection(work,true,true);assertEquals("123456",app.clipboard());
  assertEquals(0,app.manager.getActiveNotifications().length);
  app.context.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("","manual"));
  channelBlocked=appBlocked=false;
  app.runDetection(work,true,true);assertEquals("manual",app.clipboard());
  assertEquals(Boolean.getBoolean("channel.old")?0:1,app.manager.getActiveNotifications().length);
 }
}
