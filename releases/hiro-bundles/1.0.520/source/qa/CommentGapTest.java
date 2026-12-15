package app.hiro.tiktokcomments4813.runtime;

import android.app.Activity;
import android.content.Context;
import android.graphics.Insets;
import android.os.Build;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import java.time.Duration;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static android.view.View.MeasureSpec.EXACTLY;
import static android.view.View.MeasureSpec.makeMeasureSpec;
import static org.junit.Assert.*;

/** Reproduce the two nested comment containers with the layout IDs from the 48.1.3 resources. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,manifest=Config.NONE,qualifiers="w781dp-h1536dp-port-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class CommentGapTest {
    static final int W=781,H=1536,SHEET=1075,HEADER=78,ROW=92,GAP=230;
    static final int MATCH=MATCH_PARENT, WRAP=WRAP_CONTENT;
    static int y(View v) { int[] at=new int[2];v.getLocationInWindow(at);return at[1];}
    static int bottom(View v){return y(v)+v.getHeight();}
    static <T extends View> T add(ViewGroup parent, T child,int id,ViewGroup.LayoutParams params) {
        child.setId(id);parent.addView(child,params);return child;
    }
    static LinearLayout vertical(Context c){
        LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);return l;
    }
    static LinearLayout.LayoutParams line(int h,float weight){return new LinearLayout.LayoutParams(MATCH,h,weight);}
    static FrameLayout.LayoutParams box(int h){return new FrameLayout.LayoutParams(MATCH,h);}
    static class Input extends LinearLayout {
        WindowInsets insets;
        Input(Context c){super(c);setOrientation(VERTICAL);setGravity(Gravity.BOTTOM);}
        @Override public WindowInsets getRootWindowInsets(){return insets!=null?insets:super.getRootWindowInsets();}
        void insets(int safe,int keyboard) {
            insets=new WindowInsets.Builder().setInsets(WindowInsets.Type.navigationBars(),Insets.of(0,0,0,safe))
                .setVisible(WindowInsets.Type.navigationBars(),safe>0)
                .setInsets(WindowInsets.Type.ime(),Insets.of(0,0,0,keyboard))
                .setVisible(WindowInsets.Type.ime(),keyboard>0).build();
        }
    }
    static class Layout {
        final Activity c=Robolectric.buildActivity(Activity.class).setup().get();
        final FrameLayout page=new FrameLayout(c);
        final FrameLayout scroll=add(page,new FrameLayout(c),0x7f0a700c,box(MATCH));
        final LinearLayout host=add(scroll,vertical(c),0x7f0a54bb,box(MATCH));
        final View video=add(host,new View(c),0x7f0a1906,line(0,1));
        final FrameLayout panel=add(host,new FrameLayout(c),0x7f0a2e21,line(WRAP,0));
        final LinearLayout column=add(panel,vertical(c),0x7f0a4c52,box(SHEET));
        final FrameLayout header=add(column,new FrameLayout(c),0x7f0a1909,line(HEADER,0));
        final FrameLayout pager=add(column,new FrameLayout(c),0x7f0a190a,line(0,1));
        final FrameLayout inner=add(pager,new FrameLayout(c),0x7f0a2e21,box(MATCH));
        final LinearLayout list=add(inner,vertical(c),0x7f0a4c52,box(MATCH));
        final RelativeLayout body=add(list,new RelativeLayout(c),0x7f0a2e22,line(0,1));
        final FrameLayout comments=add(body,new FrameLayout(c),0x7f0a6bdc,new RelativeLayout.LayoutParams(MATCH,MATCH));
        final FrameLayout ad=add(list,new FrameLayout(c),0x7f0a1b4f,line(WRAP,0));
        final FrameLayout slot=add(list,new FrameLayout(c),0x7f0a2b5b,line(WRAP,0));
        final Input fake=add(slot,new Input(c),0x7f0a3cc3,box(WRAP));
        final FrameLayout actions=add(list,new FrameLayout(c),0x7f0a18df,line(WRAP,0));
        final View split=add(fake,new View(c),0x7f0a18a1,line(1,0));
        final FrameLayout content=add(fake,new FrameLayout(c),0x7f0a188d,line(ROW-1,0));
        final FrameLayout form=add(content,new FrameLayout(c),0x7f0a18a6,box(MATCH));
        final FrameLayout area=add(form,new FrameLayout(c),0x7f0a3c36,box(MATCH));
        final FrameLayout controls=add(area,new FrameLayout(c),0x7f0a18a5,box(MATCH));
        final TextView field=add(controls,new TextView(c),0x7f0a18a7,box(MATCH));
        final View root=c.getWindow().getDecorView();
        int width=W,height=H;
        Layout(int padding, int slack) {
            c.getWindow().setDecorFitsSystemWindows(false);
            page.setId(0x7f0a1b4a);
            actions.setVisibility(View.GONE);
            fake.insets(0,0);
            column.setPadding(0,0,0,padding);
            if(slack>0)pager.setLayoutParams(line(SHEET-HEADER-padding-slack,0));
            ((ViewGroup)root).addView(page,box(MATCH));
            layout();
        }
        void layout() {
            root.measure(makeMeasureSpec(width,EXACTLY),makeMeasureSpec(height,EXACTLY));
            root.layout(0,0,width,height);
            page.measure(makeMeasureSpec(width,EXACTLY),makeMeasureSpec(height,EXACTLY));
            page.layout(0,0,width,height);
        }
        int gap() {return height-bottom(fake);}
        void checkGeometry(int gap) {
            assertEquals(37,Build.VERSION.SDK_INT);
            assertTrue(fake.isAttachedToWindow());assertTrue(fake.isShown());
            assertEquals(root,fake.getRootView());
            assertEquals(H,root.getHeight());assertEquals(W,root.getWidth());
            assertEquals(ROW,fake.getHeight());
            assertEquals(H-SHEET,y(column)); assertEquals(H-SHEET,y(header));
            assertEquals(H,y(column)+column.getHeight());assertEquals(H,bottom(panel));
            assertEquals(bottom(comments),y(fake));
            assertEquals(gap,gap());
        }
        void run(int timeMs){
            layout();
            root.getViewTreeObserver().dispatchOnGlobalLayout();
            root.getViewTreeObserver().dispatchOnPreDraw();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(timeMs));
            layout();
        }
    }
    @Test public void fixtureMatchesReportedGeometry() {
        new Layout(GAP,0).checkGeometry(GAP);
        new Layout(0,GAP).checkGeometry(GAP);
    }
    private static void corrected(Layout l,int safe){
        l.checkGeometry(GAP);
        int listBefore=l.comments.getHeight();
        assertTrue(CommentGap.adjust(l.fake,safe));
        l.layout();l.checkGeometry(safe);
        assertEquals(listBefore+GAP-safe,l.comments.getHeight());
        assertFalse("already corrected",CommentGap.adjust(l.fake,safe));
    }
    @Test public void weightedKeepsSafeInset() {
        corrected(new Layout(GAP,0),24);
    }
    @Test public void staleFixedPagerExpandsToBottom() {
        Layout l=new Layout(0,GAP);
        corrected(l,0);
        assertEquals(1f,((LinearLayout.LayoutParams)l.pager.getLayoutParams()).weight,0f);
    }
    @Test public void staleFixedPagerRespectsNavigation() {
        corrected(new Layout(24,GAP-24),24);
    }
    @Test public void innerInsetCorrectedWithoutMovingOuterHeader() {
        Layout l=new Layout(0,0);
        l.list.setPadding(0,0,0,GAP);
        l.layout();corrected(l,36);
        assertEquals(0,l.column.getPaddingBottom());
    }
    @Test public void normalAndMinorSpacingRemain() {
        Layout l=new Layout(38,0);
        l.checkGeometry(38);
        assertFalse(CommentGap.adjust(l.fake,38));
        assertFalse(CommentGap.adjust(l.fake,0));
        l.layout();l.checkGeometry(38);
    }
    @Test public void respectActiveManagementAndInputFocus(){
        Layout l=new Layout(GAP,0);
        l.actions.setLayoutParams(line(32,0));l.actions.setVisibility(View.VISIBLE);l.layout();
        assertFalse(CommentGap.adjust(l.fake,0));
        l.actions.setVisibility(View.GONE);l.layout();
        l.field.setFocusableInTouchMode(true);
        assertTrue(l.field.requestFocus());
        assertFalse(CommentGap.adjust(l.fake,0));
        assertEquals(GAP,l.column.getPaddingBottom());
    }
    @Test public void skipLandscapeAndUnknownPage(){
        Layout l=new Layout(GAP,0);
        l.width=1600;l.layout();assertTrue(l.root.getWidth()>l.root.getHeight());
        assertFalse(CommentGap.adjust(l.fake,0));
        l.width=W;l.layout();l.pager.setId(View.NO_ID);
        assertFalse(CommentGap.adjust(l.fake,0));
        assertEquals(GAP,l.column.getPaddingBottom());
    }
    @Test public void movingPanelIgnored(){
        Layout l=new Layout(GAP,0);
        l.panel.setTranslationY(12);
        assertFalse(CommentGap.adjust(l.fake,0));
        l.panel.setTranslationY(0);
        corrected(l,24);
    }
    @Test public void wrapContentKeepsSheetHeight(){
        Layout l=new Layout(GAP,0);
        l.column.setLayoutParams(box(WRAP));
        l.pager.setLayoutParams(line(SHEET-HEADER-GAP,0));
        l.layout();corrected(l,24);
        assertEquals(WRAP,l.column.getLayoutParams().height);
    }
    @Test public void beyondWindowPreservesOverhang(){
        Layout l=new Layout(GAP,0);
        LinearLayout.LayoutParams params=line(WRAP,0);params.bottomMargin=-100;
        l.panel.setLayoutParams(params);l.layout();
        assertEquals(100,bottom(l.panel)-H);assertEquals(GAP-100,l.gap());
        int previous=y(l.column);
        assertTrue(CommentGap.adjust(l.fake,24));l.layout();
        assertEquals(24,l.gap());assertEquals(124,l.column.getPaddingBottom());
        assertEquals(previous,y(l.column));
    }
    @Test public void openingImeAndClosingIme() {
        Layout l=new Layout(GAP,0);
        l.fake.insets(24,350);
        CommentGap.bind(l.fake);l.run(500);
        l.checkGeometry(GAP);
        l.fake.insets(24,0);l.run(500);
        l.checkGeometry(24);
    }
    @Test public void checkOnOpenAndOnReattach() {
        Layout l=new Layout(GAP,0);
        l.fake.insets(20,0);
        CommentGap.bind(l.fake);l.run(90);
        l.checkGeometry(20);
        l.slot.removeView(l.fake);
        l.column.setPadding(0,0,0,GAP);
        l.run(500);
        assertEquals(GAP,l.column.getPaddingBottom());
        l.slot.addView(l.fake,box(WRAP));l.run(500);
        l.checkGeometry(20);
    }
}
