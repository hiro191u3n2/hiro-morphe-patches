package app.zipper.knot;

import android.animation.ValueAnimator;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.concurrent.TimeUnit;
import jp.naver.line.android.activity.chathistory.ChatHistoryActivity;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, manifest=Config.NONE)
public class RecipientStartupTest {
    private static final String PKG = "jp.naver.line.android";
    private static final LoadParam HOST = new LoadParam(null, PKG, PKG);

    // Robolectric replaces Application between test cases but reuses the module class loader.
    @Before public void freshProcess() throws Exception {
        java.lang.reflect.Field registration;
        try {
            registration = RoomRecipient.class.getDeclaredField("registrationRequested");
        } catch (NoSuchFieldException oldRelease) {
            registration = RoomRecipient.class.getDeclaredField("installed");
        }
        registration.setAccessible(true);
        registration.setBoolean(null, false);
        ValueAnimator.setDurationScale(1f);
    }

    public static class VariantRoom extends ChatHistoryActivity {}
    public static final class Header extends TextView {
        public Header(Context context) { super(context); }
        public String getTitleString() { return getText().toString(); }
    }
    private static void advance(int ms) {
        ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS);
    }
    private static final class BootContext extends ContextWrapper {
        boolean attached;
        BootContext(Application application) { super(application); }
        @Override public Context getApplicationContext() {
            return attached ? super.getApplicationContext() : null;
        }
    }
    private static FrameLayout root(ChatHistoryActivity room) {
        return room.findViewById(android.R.id.content);
    }
    private static Header title(ChatHistoryActivity room, String text) {
        FrameLayout content = root(room);
        Header header = new Header(room);
        header.setId(ChatHistoryActivity.HEADER);
        header.setText(text);
        content.addView(header, new FrameLayout.LayoutParams(500, 60));
        int exact = View.MeasureSpec.EXACTLY;
        content.measure(View.MeasureSpec.makeMeasureSpec(900,exact),View.MeasureSpec.makeMeasureSpec(1800,exact));
        content.layout(0,0,900,1800);
        return header;
    }
    private static void draw(ChatHistoryActivity room) {
        room.getWindow().getDecorView().getViewTreeObserver().dispatchOnPreDraw();
    }
    private static int count(ChatHistoryActivity room) {
        int n=0;
        for(int i=0;i<root(room).getChildCount();i++) if(root(room).getChildAt(i) instanceof LinearLayout) n++;
        return n;
    }
    private static void assertName(ChatHistoryActivity room, String expected) {
        assertEquals(1,count(room));
        LinearLayout card=(LinearLayout)root(room).getChildAt(root(room).getChildCount()-1);
        assertEquals(1f,card.getAlpha(),0f);
        assertEquals(expected,((TextView)card.getChildAt(1)).getText().toString());
    }
    @Test public void coldBootWithAnimationsOffThenReopen() {
        Main.options=new KnotConfig();
        ValueAnimator.setDurationScale(0f);
        assertFalse(ValueAnimator.areAnimatorsEnabled());
        BootContext context=new BootContext(RuntimeEnvironment.getApplication());
        SettingsStore.context=context;
        RoomRecipient.install(HOST);
        advance(1);
        assertNull(context.getApplicationContext());
        context.attached=true;
        advance(115);
        // Running late initialization a second time must not double-subscribe.
        RoomRecipient.install(HOST);
        ActivityController<ChatHistoryActivity> controller=Robolectric.buildActivity(ChatHistoryActivity.class).create().start();
        ChatHistoryActivity room=controller.get();
        title(room,"佐藤 美咲");
        controller.resume().visible();
        advance(10);
        draw(room);
        assertName(room,"佐藤 美咲");
        advance(1370);
        assertName(room,"佐藤 美咲");
        advance(150);
        assertEquals(0,count(room));
        controller.pause().resume(); advance(10); draw(room); assertName(room,"佐藤 美咲");
        controller.pause();
        Main.options.find("hiro_room_recipient_card").enabled=false;
        controller.resume(); advance(10); draw(room); assertEquals(0,count(room));
        controller.pause().stop().destroy();
    }

    @Test public void animationsOffWithApplicationAlreadyReady() {
        SettingsStore.context=RuntimeEnvironment.getApplication();
        Main.options=new KnotConfig();
        ValueAnimator.setDurationScale(0f);
        RoomRecipient.install(HOST);
        ActivityController<ChatHistoryActivity> controller=Robolectric.buildActivity(ChatHistoryActivity.class).create().start();
        ChatHistoryActivity room=controller.get();
        title(room,"田中");
        controller.resume().visible();
        advance(10);
        draw(room);
        assertName(room,"田中");
        controller.pause().stop().destroy();
    }

    @Test public void lateTitleInOrdinaryRoom() {
        SettingsStore.context=RuntimeEnvironment.getApplication();
        Main.options=new KnotConfig();
        RoomRecipient.install(HOST);
        ActivityController<ChatHistoryActivity> controller=Robolectric.buildActivity(ChatHistoryActivity.class).setup();
        ChatHistoryActivity room=controller.get();
        Header header=title(room,"");
        advance(3200);
        assertEquals(0,count(room));
        header.setText("制作部");
        draw(room);
        assertName(room,"制作部");
        controller.pause().stop().destroy();
    }

    @Test public void delayedTitleAndRoomSwitchUseCurrentRoomOnly() {
        SettingsStore.context=RuntimeEnvironment.getApplication();
        Main.options=new KnotConfig();
        RoomRecipient.install(HOST);
        ActivityController<ChatHistoryActivity> first=Robolectric.buildActivity(ChatHistoryActivity.class).setup();
        title(first.get(),"");
        advance(3100);
        first.pause();
        ActivityController<VariantRoom> second=Robolectric.buildActivity(VariantRoom.class).setup();
        Header name=title(second.get(),"");
        advance(3200);
        assertEquals(0,count(second.get()));
        name.setText("制作グループ");
        draw(second.get());
        assertName(second.get(),"制作グループ");
        assertEquals(0,count(first.get()));
        second.pause().stop().destroy();
        first.stop().destroy();
    }
}
