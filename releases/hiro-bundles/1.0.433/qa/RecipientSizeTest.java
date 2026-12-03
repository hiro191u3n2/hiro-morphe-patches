package app.zipper.knot;

import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.MotionEvent;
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
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, manifest=Config.NONE, qualifiers="mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RecipientSizeTest {
    private ChatHistoryActivity room;
    private FrameLayout content;
    public static final class Header extends TextView {
        public Header(android.content.Context context) { super(context); }
        public String getTitleString() { return getText().toString(); }
    }

    private Header header;
    private RoomRecipient callback;

    @Before public void setUp() {
        room = Robolectric.buildActivity(ChatHistoryActivity.class).setup().get();
        SettingsStore.context = room.getApplicationContext();
        Main.options = new KnotConfig();
        callback = new RoomRecipient();
        content = room.findViewById(android.R.id.content);
        header = new Header(room);
        header.setId(ChatHistoryActivity.HEADER);
        content.addView(header, new FrameLayout.LayoutParams(-1, 56));
    }

    private LinearLayout open(int width, int height, String title) {
        header.setText(title);
        layout(content,width,height);
        callback.onActivityResumed(room);
        room.getWindow().getDecorView().getViewTreeObserver().dispatchOnPreDraw();
        LinearLayout card=(LinearLayout)content.getChildAt(content.getChildCount()-1);
        layout(content,width,height);
        assertTrue(card.getLeft() >= 0 && card.getRight() <= width);
        assertTrue(card.getTop() >= 0 && card.getBottom() <= height);
        return card;
    }
    private static void layout(View view,int w,int h) {
        view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        view.layout(0,0,w,h);
    }
    private float sp(int value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,value,room.getResources().getDisplayMetrics());
    }

    private void draw() {
        room.getWindow().getDecorView().getViewTreeObserver().dispatchOnPreDraw();
    }
    private FrameLayout attachInput(int top) {
        FrameLayout container = new FrameLayout(room);
        FrameLayout.LayoutParams holder = new FrameLayout.LayoutParams(-1,-1);
        holder.topMargin = 30;
        content.addView(container,holder);
        FrameLayout input = new FrameLayout(room);
        input.setId(ChatHistoryActivity.INPUT);
        FrameLayout.LayoutParams placement = new FrameLayout.LayoutParams(-1,56);
        placement.topMargin = top - 30;
        container.addView(input,placement);
        return input;
    }
    private void assertGap(LinearLayout card, View input) {
        int[] inputXY = new int[2];
        int[] parentXY = new int[2];
        input.getLocationInWindow(inputXY);
        content.getLocationInWindow(parentXY);
        float bottom = parentXY[1] + card.getY() + card.getHeight() * card.getScaleY();
        assertEquals(8f,inputXY[1]-bottom,1f);
    }

    @Test public void followsComposerWithKeyboardAndMultilineDraft() {
        FrameLayout input=attachInput(780);
        LinearLayout card=open(412,860,"伊藤");
        draw();
        assertGap(card,input);
        ((View)input.getParent()).setTranslationY(-300);
        draw();
        assertGap(card,input);

        FrameLayout.LayoutParams placement=(FrameLayout.LayoutParams)input.getLayoutParams();
        placement.topMargin-=50;
        placement.height+=50;
        input.setLayoutParams(placement);
        layout(content,412,860);
        draw();
        assertGap(card,input);
    }

    @Test public void readOnlyMessageAreaThenComposerAppears() {
        View messages=new View(room);
        messages.setId(ChatHistoryActivity.MESSAGES);
        content.addView(messages,new FrameLayout.LayoutParams(-1,625));
        LinearLayout card=open(412,860,"公式アカウント");
        draw();
        assertEquals(617f,card.getY()+card.getHeight(),1f);
        FrameLayout input=attachInput(680);
        layout(content,412,860);
        draw();
        assertGap(card,input);
    }

    @Test public void smallSpaceAboveKeyboardStaysClearOfInput() {
        FrameLayout input=attachInput(72);
        LinearLayout card=open(740,310,"長いグループの名前");
        draw();
        assertGap(card,input);
        assertTrue(card.getY()>=0);
        assertTrue(card.getScaleY()<1);
    }

    @Test public void shortNameFillsPhoneWidthAndRemainsTranslucent() {
        LinearLayout card=open(412,860,"葵");
        TextView name=(TextView)card.getChildAt(1);
        assertEquals(379,card.getWidth());
        assertEquals(80,card.getChildAt(0).getWidth());
        assertTrue(card.getHeight()>=120);
        assertEquals(sp(48),name.getTextSize(),0.1f);
        assertEquals(1,name.getLineCount());
        assertEquals(0,name.getLayout().getEllipsisCount(0));
        int alpha=((GradientDrawable)card.getBackground()).getColor().getDefaultColor()>>>24;
        assertTrue(alpha>0 && alpha<255);
        assertFalse(card.dispatchTouchEvent(MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,12,12,0)));
    }

    @Test public void longGroupNameWrapsInsideCard() {
        LinearLayout card=open(412,860,"東京都内のお出かけと食事の予定を相談するグループ");
        TextView name=(TextView)card.getChildAt(1);
        assertEquals(sp(48),name.getTextSize(),0.1f);
        assertEquals(3,name.getLineCount());
        assertTrue(name.getLayout().getEllipsisCount(2)>0);
        assertTrue(name.getLeft()>=card.getChildAt(0).getRight());
        assertTrue(name.getRight()<=card.getWidth()-card.getPaddingRight());
        assertTrue(name.getBottom()<=card.getHeight()-card.getPaddingBottom());
    }

    @Test public void narrowWindowAndLandscapeFitAvailableSpace() {
        LinearLayout small=open(280,470,"圭子");
        assertEquals(258,small.getWidth());
        assertEquals(sp(40),((TextView)small.getChildAt(1)).getTextSize(),0.1f);
        callback.onActivityPaused(room);
        LinearLayout wide=open(840,365,"麻美");
        assertEquals(560,wide.getWidth());
        assertEquals(0,((TextView)wide.getChildAt(1)).getLayout().getEllipsisCount(0));
        ShadowLooper.idleMainLooper(1550,TimeUnit.MILLISECONDS);
        assertNull(wide.getParent());
    }
}
