package app.hiro.copysms;

import android.app.Notification;
import android.app.Person;
import android.os.Bundle;
import android.os.Parcelable;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37, manifest=Config.NONE)
public class SmsMatchTest {
    static final String TEXT = "MyBank の認証コードは 123456 です。";
    static final String SOURCE = "+819012345678";
    static Notification basic(String title, String text) {
        Notification n = new Notification(); n.extras = new Bundle();
        n.extras.putCharSequence(Notification.EXTRA_TITLE, title);
        n.extras.putCharSequence(Notification.EXTRA_TEXT, text);
        return n;
    }
    static StatusBarNotification posted(Notification n) {
        return new StatusBarNotification("msg", "msg", 1, null, 0, 0, n, UserHandle.of(0), null, 0L);
    }
    static boolean matches(Notification n) { return SmsMatch.matches(posted(n),SOURCE,TEXT,"123456"); }
    static Person named(String s) { return new Person.Builder().setName(s).build(); }
    static Notification conversation(boolean outgoing, String latest) {
        Notification.MessagingStyle style = new Notification.MessagingStyle(named("Me"));
        style.addMessage(TEXT, 1, named(SOURCE));
        style.addMessage(latest, 2, outgoing ? null : named(SOURCE));
        return new Notification.Builder(RuntimeEnvironment.getApplication(), "messages")
                .setSmallIcon(android.R.drawable.ic_dialog_info).setStyle(style).build();
    }
    @Test public void matchingBodyAndLatestExpandedPreview() {
        assertTrue(matches(basic("Bank",TEXT)));
        Notification n = basic("Messages","MyBank の認証…");
        n.extras.putCharSequence(Notification.EXTRA_BIG_TEXT, TEXT);
        assertTrue(matches(n));
        n.extras.putCharSequence(Notification.EXTRA_TEXT, "朝ごはんの写真");
        assertFalse(matches(n));
        assertFalse(matches(basic("Other","receipt 123456")));
    }
    @Test public void formatPhoneAndLocalizedDigitsWithoutMatchingSuffixOnly() {
        assertTrue(matches(basic("０９０－１２３４－５６７８","１２３４５６")));
        assertTrue(matches(basic("+81 90-1234-5678","١٢٣-٤٥٦")));
        assertFalse(matches(basic("080-1234-5678", TEXT)));
        assertFalse(matches(basic("", "123456")));
        assertFalse(matches(basic(SOURCE, "1234567")));
        assertFalse(matches(basic(SOURCE, "0123456")));
        assertFalse(matches(basic(SOURCE, "123456-7")));
        assertFalse(matches(basic(SOURCE, "1-123456")));
        assertFalse(SmsMatch.matches(posted(basic("Unknown sender","123456")),"Unknown sender",TEXT,"123456"));
        assertFalse(matches(basic("Bank","予約確認 123456 号")));
    }
    @Test public void multipartLinesAndAlphanumericCodes() {
        Notification n=basic("Shop", "Shop の認証コードは\n12 34 56 です");
        assertTrue(SmsMatch.matches(posted(n), SOURCE, "Shop の認証コードは12 34 56 です", "123456"));
        Notification alnum=basic("Store", "Your code: AB12C9");
        assertTrue(SmsMatch.matches(posted(alnum), "Brand", "Your code: AB12C9", "AB12C9"));
        assertFalse(SmsMatch.matches(posted(alnum), "Brand", "Your code: AB12C9", "ab12c9"));
    }
    @Test public void latestMessagingEntryExcludesOldAndOutgoingEntries() {
        assertTrue(matches(conversation(false,TEXT)));
        Notification n = conversation(false,"New unrelated message");
        n.extras.putCharSequence(Notification.EXTRA_TEXT,TEXT);
        n.extras.putCharSequence(Notification.EXTRA_BIG_TEXT,TEXT);
        assertFalse(matches(n));
        assertFalse(matches(conversation(true,TEXT)));
        Parcelable[] msgs=n.extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        n.extras.putParcelableArray(Notification.EXTRA_MESSAGES,new Parcelable[]{msgs[0],new Bundle()});
        assertFalse(matches(n));
    }
    @Test public void inboxUsesLastEntryAndRefusesPlaceholders() {
        Notification n=basic(SOURCE,TEXT);
        n.extras.putCharSequenceArray(Notification.EXTRA_TEXT_LINES,new CharSequence[]{TEXT,"new message"});
        assertFalse(matches(n));
        n.extras.putCharSequenceArray(Notification.EXTRA_TEXT_LINES,new CharSequence[]{"old",TEXT});
        assertTrue(matches(n));
        n.extras.putCharSequence(Notification.EXTRA_TEXT,"プライベートな通知内容は表示されません");
        assertFalse(matches(n));
        n.extras.putCharSequence(Notification.EXTRA_TEXT,"Sensitive notification content hidden");
        assertFalse(matches(n));
    }

    private Notification author(String uri, String name, String text, Person local) {
        Person person = new Person.Builder().setName(name).setUri(uri).build();
        return new Notification.Builder(RuntimeEnvironment.getApplication(),"messages")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setStyle(new Notification.MessagingStyle(local).addMessage(text,10L,person)).build();
    }

    @Test public void perMessageTelephoneSenderChecksAcrossContactNames() {
        assertTrue(matches(author("tel:090-1234-5678","家族","123456",named("私"))));
        assertFalse(matches(author("tel:+818012345678","家族",TEXT,named("私"))));
        assertFalse(matches(author("tel:+819012345678","私",TEXT,
            new Person.Builder().setName("私").setUri("tel:+819012345678").build())));
    }

    @Test public void genericSharedWordsCannotOverrideConflictingSourceText() {
        assertFalse(SmsMatch.matches(posted(basic("メッセージ","別の銀行での認証コードは123456です。")),
            "05000000000","第一銀行での認証コードは123456です。","123456"));
        assertTrue(SmsMatch.matches(posted(basic("メッセージ","…での認証コードは123456です。")),
            "05000000000","第一銀行での認証コードは123456です。","123456"));
    }

    @Test public void canonicalJapaneseSeparatorsMatchAcrossSmsAndNotificationWithoutPartialGroup() {
        for(String separator:new String[]{"－","‐","‑"," - ","　"}){
            String original="認証コード：１２３"+separator+"４５６";
            assertTrue(SmsMatch.matches(posted(basic("銀行","認証コード：123‐456")),"Bank",original,"123456"));
            assertFalse(SmsMatch.matches(posted(basic(SOURCE,"９"+separator+"１２３４５６")),SOURCE,original,"123456"));
            assertFalse(SmsMatch.matches(posted(basic(SOURCE,"１２３４５６"+separator+"７")),SOURCE,original,"123456"));
        }
    }
}
