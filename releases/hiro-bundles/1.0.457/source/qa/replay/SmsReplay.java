import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37, manifest=Config.NONE)
public class SmsReplay {
  // Synthetic SMS-DELIVER, UCS-2 encoded message body; UDH for concatenated segments.
  static byte[] pdu(String body, int count, int segment) {
    byte[] text=body.getBytes(StandardCharsets.UTF_16BE);
    ByteArrayOutputStream b=new ByteArrayOutputStream();
    b.write(0); b.write(count==1?0:64);
    b.writeBytes(new byte[]{4,(byte)0x81,0x21,0x43,0,8,0x62,0x21,0x50,0x21,0,0,0});
    b.write(text.length+(count==1?0:6));
    if (count!=1) b.writeBytes(new byte[]{5,0,3,32,(byte)count,(byte)segment});
    b.writeBytes(text); return b.toByteArray();
  }
  static String replay(String... fragments) throws Exception {
    Context context=RuntimeEnvironment.getApplication();
    Object[] pdus=new Object[fragments.length];
    for (int i=0;i<pdus.length;i++) pdus[i]=pdu(fragments[i],pdus.length,i+1);
    Intent incoming=new Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION);
    incoming.putExtra("format","3gpp").putExtra("pdus",pdus);
    SmsMessage[] decoded=Telephony.Sms.Intents.getMessagesFromIntent(incoming);
    assertEquals(fragments.length,decoded.length);
    Map<String,String> origins=new LinkedHashMap<>();
    for(int i=0;i<decoded.length;i++){
      assertEquals(fragments[i],decoded[i].getMessageBody());
      assertEquals("1234",decoded[i].getDisplayOriginatingAddress());
      origins.merge(decoded[i].getDisplayOriginatingAddress(),decoded[i].getMessageBody(),String::concat);
    }
    Class<?> engine=Class.forName("n.f3"), defaults=Class.forName("p7.d");
    Object extractor=engine.getConstructor(List.class,List.class,List.class).newInstance(
      defaults.getField("a").get(null),defaults.getField("d").get(null),defaults.getField("e").get(null));
    Object ignoredMatcher=engine.getField("f").get(extractor);
    Method ignores=Class.forName("p8.f").getMethod("a",CharSequence.class);
    for(String full:origins.values()){
      if((boolean)ignores.invoke(ignoredMatcher,full)) continue;
      String cleaned=(String)engine.getMethod("a",String.class).invoke(extractor,full);
      String found=(String)engine.getMethod("b",String.class,boolean.class).invoke(extractor,cleaned,false);
      if(found!=null && !found.isEmpty()){
        Class<?> writer=Class.forName("app.hiro.copysms.ClipboardWrite");
        assertTrue((boolean)writer.getMethod("write",Context.class,String.class,boolean.class,boolean.class).invoke(null,context,found,true,false));
        ClipData clip=context.getSystemService(ClipboardManager.class).getPrimaryClip();
        assertTrue(clip.getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE"));
        return clip.getItemAt(0).getText().toString();
      }
    }
    return null;
  }
  @Test public void japanese() throws Exception { assertEquals("123456",replay("認証コード：123456")); }
  @Test public void multipart() throws Exception { assertEquals("123456",replay("認証コード：12","3456")); }
  @Test public void ignored() throws Exception {
    assertNull(replay("discount code: 123456"));
    assertNull(RuntimeEnvironment.getApplication().getSystemService(ClipboardManager.class).getPrimaryClip());
  }
  @Test public void noCode() throws Exception { assertNull(replay("メッセージが届きました。")); }
}
