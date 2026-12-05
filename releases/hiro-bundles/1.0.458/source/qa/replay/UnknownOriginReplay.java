import android.app.*;
import android.content.*;
import android.content.res.*;
import android.os.*;
import android.provider.Telephony;
import android.service.notification.*;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.Locale;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,manifest=Config.NONE,shadows=ActionReplay.SmsDefaults.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class UnknownOriginReplay {
    private static final String TEXT = "認証コード：123456";
    private Context context;
    private final QueueReplay queue = new QueueReplay();

    private void localize(String locale) throws Exception {
        var app = RuntimeEnvironment.getApplication();
        var assets = AssetManager.class.getConstructor().newInstance();
        assertTrue((int)AssetManager.class.getMethod("addAssetPath",String.class)
                .invoke(assets,System.getProperty("source.apk")) > 0);
        var base = app.getResources();
        var conf = new Configuration(base.getConfiguration());
        conf.setLocale(Locale.forLanguageTag(locale));
        var resources = new Resources(assets,base.getDisplayMetrics(),conf);
        context = new ContextWrapper(app) { @Override public Resources getResources() { return resources; } };
        queue.reset(); queue.read = true; queue.dismiss = true;
    }

    private Intent unknownPdu() {
        byte[] numeric = SmsReplay.pdu(TEXT,1,1);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(numeric,0,2);
        out.write(0); out.write(0x81);
        out.write(numeric,6,numeric.length-6);
        Intent result = new Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)
                .putExtra("format","3gpp").putExtra("pdus",new Object[]{out.toByteArray()});
        assertEquals("",Telephony.Sms.Intents.getMessagesFromIntent(result)[0].getDisplayOriginatingAddress());
        return result;
    }

    private void verify(String language,String expectedFallback,String preview,boolean shouldAct) throws Exception {
        localize(language);
        int id = context.getResources().getIdentifier("unknown_sender","string","io.github.jd1378.otphelper");
        assertNotEquals(0,id);
        String label = context.getString(id);
        assertEquals(expectedFallback,label);
        assertEquals("123456",queue.runPdus(true,unknownPdu(),label,context));

        String type = "io.github.jd1378.otphelper.NotificationListener";
        var service=(NotificationListenerService)QueueReplay.cl(type).getConstructor().newInstance();
        QueueReplay.set(service,"android.content.ContextWrapper","mBase",context);
        QueueReplay.set(service,type,"g",queue.lastSettings);
        QueueReplay.set(service,type,"h",queue.lastHolder);
        QueueReplay.set(service,type,"j",queue.lastIgnored);
        String actionName = "fixture.MARK";
        PendingIntent read = PendingIntent.getBroadcast(context,77,new Intent(actionName)
                .setPackage(context.getPackageName()),PendingIntent.FLAG_IMMUTABLE);
        Notification notice = new Notification.Builder(context,"sms").setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(label).setContentText(preview).addAction(new Notification.Action.Builder(
                    0,"Mark as read",read).setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ).build()).build();
        var event = new StatusBarNotification("test.sms","test.sms",77,null,10012,0,notice,android.os.Process.myUserHandle(),null,10);
        Shadows.shadowOf(service).addActiveNotification(event);
        service.onNotificationPosted(event);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1601));
        assertEquals(shouldAct?1:0,Shadows.shadowOf(RuntimeEnvironment.getApplication())
                .getBroadcastIntents().stream().filter(i -> actionName.equals(i.getAction())).count());
        assertEquals(shouldAct?0:1,service.getActiveNotifications().length);
    }

    @Test public void japaneseFallbackIsNotEvidenceForCodeOnlyCard() throws Exception {
        verify("ja","差出人不明","123456",false);
    }
    @Test public void frenchFallbackIsNotEvidenceForCodeOnlyCard() throws Exception {
        verify("fr","Expéditeur inconnu","123456",false);
    }
    @Test public void unknownSenderStillCopiesAndHandlesFullMatchingJapaneseText() throws Exception {
        verify("ja","差出人不明",TEXT,true);
    }
}
