package app.hiro.copysms;
import android.app.*;
import android.content.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowApplication;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,manifest=Config.NONE)
public class ReadActionTest {
    private final Application app=RuntimeEnvironment.getApplication();
    private Notification.Action action(String title, int semantic, boolean needsUnlock, int id) {
        PendingIntent intent=PendingIntent.getBroadcast(app,id,new Intent("fixture.read."+id).setPackage(app.getPackageName()),
                PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(0,title,intent).setSemanticAction(semantic)
                .setAuthenticationRequired(needsUnlock).build();
    }
    private boolean send(Notification.Action... actions){
        Notification n=new Notification();
        n.actions=actions;
        return ReadAction.sendRead(app,n);
    }
    private long count(int id){
        return Shadows.shadowOf(app).getBroadcastIntents().stream()
                .filter(i->("fixture.read."+id).equals(i.getAction())).count();
    }
    @Test public void sendsOneSemanticActionEvenWhenEarlierLabelAlsoMatches(){
        assertTrue(send(action("既読にする",0,false,1),action("read",2,false,2),action("read",2,false,3)));
        assertEquals(0,count(1));assertEquals(1,count(2));assertEquals(0,count(3));
    }
    @Test public void cancelledSemanticActionCanFallBackToLiveLabel(){
        Notification.Action gone=action("read",2,false,1);gone.actionIntent.cancel();
        assertTrue(send(gone,action("既読にする",0,false,2)));assertEquals(0,count(1));assertEquals(1,count(2));
    }
    @Test public void actionableLabelDoesNotOverrideExplicitOtherSemantics(){
        assertFalse(send(action("既読にする",Notification.Action.SEMANTIC_ACTION_REPLY,false,1)));assertEquals(0,count(1));
    }
    @Test public void misleadingReadSemanticsMustNeverMarkAllOrUnread(){
        assertFalse(send(action("Mark all as read",2,false,1),action("すべて既読",2,false,2),
                action("未読にする",2,false,3),action("Mark as unread",2,false,4)));
        for(int i=1;i<=4;i++)assertEquals(0,count(i));
        assertTrue(send(action("Marquer comme lu",2,false,5)));assertEquals(1,count(5));
    }
    @Test public void lockedAuthenticationActionCannotBeInvoked(){
        Shadows.shadowOf(app.getSystemService(KeyguardManager.class)).setIsDeviceLocked(true);
        assertFalse(send(action("read",2,true,1)));assertEquals(0,count(1));
        Shadows.shadowOf(app.getSystemService(KeyguardManager.class)).setIsDeviceLocked(false);
        assertTrue(send(action("read",2,true,1)));assertEquals(1,count(1));
    }
    @Test public void platformBidiAndFullWidthSpacesDoNotHideAnIndividualReadLabel(){
        assertTrue(send(action("\u200e既読にする\u200e",0,false,1)));
        assertTrue(send(action("Ｍａｒｋ\u00a0ａｓ　ｒｅａｄ",0,false,2)));
        assertFalse(send(action("未読にする",0,false,3)));
        assertFalse(send(action("読む",0,false,4)));
        assertEquals(1,count(1));assertEquals(1,count(2));assertEquals(0,count(3));assertEquals(0,count(4));
    }
    @Test public void backgroundReadButtonWinsOverAnActionThatOpensTheApp(){
        Intent open=new Intent("fixture.review").setPackage(app.getPackageName());
        PendingIntent openApp=PendingIntent.getActivity(app,1,open,PendingIntent.FLAG_IMMUTABLE);
        Notification.Action readInApp=new Notification.Action.Builder(0,"既読にする",openApp)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ).build();
        assertTrue(send(readInApp,action("既読にする",0,false,2)));
        assertEquals(1,count(2));assertNull(Shadows.shadowOf(app).getNextStartedActivity());
    }
    @Test public void conflictingAliasesCannotSelectABulkOrInteractiveOperation(){
        var bulk=action("すべて既読にする",0,false,1);
        var single=new Notification.Action.Builder(0,"既読にする",bulk.actionIntent)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ).build();
        assertTrue(send(single,bulk,action("既読にする",0,false,2)));
        assertEquals(0,count(1));assertEquals(1,count(2));
    }
    @Test public void untypedDeleteAliasCannotClaimReadOrHideAnIndependentReadButton(){
        var read=action("既読にする",Notification.Action.SEMANTIC_ACTION_MARK_AS_READ,false,1);
        var other=new Notification.Action.Builder(0,"削除",read.actionIntent).build();
        assertFalse(send(read,other));
        assertTrue(send(read,other,action("既読にする",0,false,2)));
        assertEquals(0,count(1));assertEquals(1,count(2));
    }
    @Test public void matchingLocalizedAliasesRetainAnExplicitReadSemantic(){
        var read=action("Marquer comme lu",Notification.Action.SEMANTIC_ACTION_MARK_AS_READ,false,1);
        var same=new Notification.Action.Builder(0,"Marquer comme lu",read.actionIntent).build();
        assertTrue(send(read,same));assertEquals(1,count(1));
    }
    @Test public void attachmentActionCannotStandInForRead(){
        var note=action("既読にする",2,false,1);
        var attachment=new RemoteInput.Builder("image").setAllowFreeFormInput(false)
                .setAllowDataType("image/png",true).build();
        var interactive=new Notification.Action.Builder(0,"既読にする",note.actionIntent)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ).addRemoteInput(attachment).build();
        assertTrue(send(interactive,action("既読にする",0,false,2)));
        assertEquals(0,count(1));assertEquals(1,count(2));
    }
}
