package app.hiro.copysms;

import android.app.Notification;
import android.app.Person;
import android.os.Bundle;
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
public class SmsConversationTest {
    static final String OTP="認証コード：123456", BANK="090-1234-5678";
    static final Person SELF=person("私","self","tel:08011112222");
    static final Person PEER=person("銀行","bank","tel:+819012345678");
    static final Person OTHER=person("別の参加者","other","tel:07033334444");
    static Person person(String name,String key,String uri) {
        return new Person.Builder().setName(name).setKey(key).setUri(uri).build();
    }
    static Notification.MessagingStyle direct() {
        return new Notification.MessagingStyle(SELF).setGroupConversation(false);
    }
    static Notification notification(Notification.MessagingStyle style) {
        return new Notification.Builder(RuntimeEnvironment.getApplication(),"sms")
            .setSmallIcon(android.R.drawable.ic_dialog_info).setGroup("shade-group")
            .setStyle(style).build();
    }
    static boolean match(Notification notice) {
        StatusBarNotification event=new StatusBarNotification("test.sms","test.sms",10,null,1000,0,
            notice,UserHandle.of(0),null,10L);
        return SmsMatch.matches(event,BANK,OTP,"123456");
    }

    @Test public void groupRepostingExactDirectSmsIsNeverItsOneToOneThread() {
        assertFalse(match(notification(direct().setGroupConversation(true)
            .addMessage("別件",10,OTHER).addMessage(OTP,11,PEER))));
        assertFalse(match(notification(direct().setGroupConversation(true)
            .addMessage(OTP,11,PEER))));
    }
    @Test public void untitledInconsistentGroupHasTwoDistinctIncomingAuthors() {
        assertFalse(match(notification(direct().addMessage("別件",10,OTHER).addMessage(OTP,11,PEER))));
    }
    @Test public void historicOnlyDoesNotTurnCopiedPreviewIntoCurrentSms() {
        Notification n=notification(direct().addHistoricMessage(new Notification.MessagingStyle.Message(OTP,4,PEER)));
        n.extras.putCharSequence(Notification.EXTRA_TITLE,BANK);
        n.extras.putCharSequence(Notification.EXTRA_TEXT,OTP);
        assertFalse(match(n));
    }
    @Test public void historicAuthorsAndBodyDoNotAffectCurrentDirectMessage(){
        assertTrue(match(notification(direct().addHistoricMessage(new Notification.MessagingStyle.Message("古いメッセージ",3,OTHER))
                .addMessage(OTP,11,PEER))));
    }
    @Test public void malformedLegacyGroupMetadataDoesNotUseItsTextAsEvidence(){
        Notification n=notification(direct().setConversationTitle("グループ").addMessage(OTP,11,PEER));
        n.extras.remove(Notification.EXTRA_IS_GROUP_CONVERSATION);
        assertFalse(match(n));
        n.extras.putString(Notification.EXTRA_IS_GROUP_CONVERSATION,"true");
        assertFalse(match(n));
    }
    @Test public void directTitledConversationAllowsRepeatedPeerAliasesAndOurReply(){
        Person alias=person("新しい表示名","renamed","tel:090-1234-5678");
        assertTrue(match(notification(direct().setConversationTitle("銀行")
            .addMessage("以前のメッセージ",4,alias).addMessage("こちらからの返信",6,(Person)null)
            .addMessage("表示された自分の返信",7,SELF).addMessage(OTP,11,PEER))));
    }
    @Test public void unsortedLatestArrayEntryIsNotNewerThanAnotherVisibleMessage(){
        assertFalse(match(notification(direct().addMessage("実際には新しいメッセージ",90,PEER)
            .addMessage(OTP,10,PEER))));
        assertTrue(match(notification(direct().addMessage("同時刻",10,PEER).addMessage(OTP,10,PEER))));
    }
    @Test public void malformedSenderDoesNotMakeAnUnknownIncomingAuthorOurOwnReply(){
        Notification n=notification(direct().addMessage("別の人",5,OTHER).addMessage(OTP,6,PEER));
        Bundle first=(Bundle)n.extras.getParcelableArray(Notification.EXTRA_MESSAGES)[0];
        first.putString("sender_person","corrupt");
        first.remove("sender");
        assertFalse(match(n));
        Notification empty=notification(direct().addMessage("別の人",5,person("別の人","",""))
            .addMessage(OTP,6,person(BANK,"","")));
        assertFalse(match(empty));
    }
    @Test public void sharedContactUriWithDistinctSenderKeysIsNotOneConversationPeer(){
        Notification n=notification(direct().addMessage("別件",2,person("別の人","other","content://contact/common"))
                .addMessage(OTP,6,person("銀行","bank","content://contact/common")));
        assertFalse(match(n));
    }
    @Test public void matchingSelfKeyWithDifferentUriDoesNotAuthorizeOwnMessage(){
        Person alias=person("代替ID","self","tel:+819012345678");
        assertFalse(match(notification(direct().addMessage(OTP,11,alias))));
    }
    @Test public void conversationStyleWithNoCurrentListDoesNotUseLeftoverPreview(){
        Notification n=notification(direct().addMessage(OTP,11,PEER));
        n.extras.remove(Notification.EXTRA_MESSAGES);
        n.extras.putCharSequence(Notification.EXTRA_TEXT,OTP);
        assertFalse(match(n));
    }
}
