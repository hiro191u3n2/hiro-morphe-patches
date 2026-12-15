package app.zipper.knot;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.util.*;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/** API 37 Android views using IDs and structure from the 26.19.2 chat layouts. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,manifest=Config.NONE,qualifiers="mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RecallRowsTest {
    private static final int IDS=0x7f7a0001, AVATAR=0x7f0b07b3, SENDER=0x7f0b07a0,
        READS=0x7f0b0797, ERROR=0x7f0b079f, TEXT=0x7f0b082c, IMAGE=0x7f0b077d,
        VIDEO=0x7f0b07d6, CONTENT=0x7f0b078b, STAMP=0x7f0b07cf;
    private static final String ID="10007";
    private Context c;
    private Object holder;
    private FrameLayout row,content;
    private TextView stamp;
    @Before public void init() {
        SettingsStore.settings.clear();
        c=RuntimeEnvironment.getApplication();
        Resources real=c.getResources();
        Resources line=new Resources(real.getAssets(), real.getDisplayMetrics(), real.getConfiguration()){
            @Override public int getIdentifier(String name,String type,String pkg) {
                if(!"id".equals(type)||!"jp.naver.line.android".equals(pkg))return 0;
                switch(name){
                    case "chat_ui_row_thumbnail": return AVATAR;
                    case "chat_ui_row_sender": return SENDER;
                    case "chat_ui_row_read_count": return READS;
                    case "chat_ui_row_send_error_icon_image": return ERROR;
                    case "chat_ui_text_message_balloon_root": return TEXT;
                    case "chat_ui_row_image_balloon_root": return IMAGE;
                    case "chat_ui_row_video_balloon_root": return VIDEO;
                    case "chat_ui_row_message_layout": return CONTENT;
                    case "chat_ui_row_timestamp": return STAMP;
                    default: return 0;
                }
            }
        };
        RecallOptions.install(new ContextWrapper(c){
            @Override public String getPackageName(){return "jp.naver.line.android";}
            @Override public Resources getResources(){return line;}
        });
        holder=new Object();
        row=new FrameLayout(c);
        content=box(row,CONTENT);
        stamp=new TextView(c);
        stamp.setId(STAMP);
        stamp.setTag(IDS,Collections.singleton(ID));
        stamp.setText("16:20");
        row.addView(stamp);
        RecallRows.bind(holder,row);
    }
    private FrameLayout box(FrameLayout parent,int id) {
        FrameLayout b=new FrameLayout(c);
        b.setId(id);
        parent.addView(b);
        return b;
    }
    private static Bitmap draw(View v,int width,int height) {
        v.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        v.layout(0,0,width,height);
        Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.WHITE);
        v.draw(new Canvas(bitmap));
        return bitmap;
    }
    private static void red(Bitmap bitmap) {
        int pixel=bitmap.getPixel(bitmap.getWidth()-20,bitmap.getHeight()-15);
        assertTrue(Integer.toHexString(pixel),Color.red(pixel)>=250 &&
            Color.green(pixel)>=188 && Color.green(pixel)<=194 && Color.blue(pixel)==Color.green(pixel));
        boolean caption=false;
        for(int y=0;y<22;y++)for(int x=0;x<Math.min(125,bitmap.getWidth());x++){
            int ink=bitmap.getPixel(x,y);
            if(Color.green(ink)<130 && Color.red(ink)-Color.green(ink)>75)caption=true;
        }
        assertTrue("expected red heading or arrow",caption);
    }
    @Test public void preserveTextClicksAndResetRecycledBubble(){
        box(row,AVATAR);
        FrameLayout b=box(content,TEXT);
        TextView body=new TextView(c);
        b.addView(body);
        final int[] clicks={0};
        b.setOnClickListener(v->clicks[0]++);
        body.setOnLongClickListener(v->{clicks[0]++;return true;});
        Drawable white=new ColorDrawable(Color.WHITE);
        b.setBackground(white);
        b.setPaddingRelative(11,7,13,9);
        b.setMinimumWidth(28);
        for(String message:new String[]{"北","じゃあ、南口で待ってるね\n着いたら連絡してね。"}){
            body.setText(message);
            assertTrue(RecallRows.show(stamp,ID));
            int padded=b.getPaddingTop();
            assertTrue(padded>7);
            assertTrue(b.getMinimumWidth()>28);
            assertTrue("deferred duplicate must suppress native marker",RecallRows.show(stamp,ID));
            assertEquals(padded,b.getPaddingTop());
            assertEquals(11,b.getPaddingStart());
            assertEquals(13,b.getPaddingEnd());
            assertEquals(9,b.getPaddingBottom());
            int width=message.length()==1?b.getMinimumWidth():320;
            red(draw(b,width,110));
            assertTrue(body.getTop()>=padded);
            assertEquals(message,body.getText().toString());
            assertEquals("16:20",stamp.getText().toString());
            assertEquals(1,b.getChildCount());
            assertTrue(b.performClick());
            assertTrue(body.performLongClick());
            RecallRows.before(holder);
            assertSame(white,b.getBackground());
            assertNull(white.getColorFilter());
            assertEquals(7,b.getPaddingTop());
            assertEquals(28,b.getMinimumWidth());
            assertEquals(Color.WHITE,draw(b,width,110).getPixel(width-20,95));
            RecallRows.bind(holder,row);
        }
        assertEquals(4,clicks[0]);
    }
    @Test public void ownUnknownAndMixedRowsKeepDefaultMarker(){
        FrameLayout b=box(content,TEXT);
        assertFalse(RecallRows.show(stamp,ID));
        View own=box(row,READS);
        assertFalse(RecallRows.show(stamp,ID));
        box(row,SENDER);
        assertFalse(RecallRows.show(stamp,ID));
        row.removeView(own);
        View error=box(row,ERROR);
        assertFalse(RecallRows.show(stamp,ID));
        assertNull(b.getBackground());
        row.removeView(error);
        assertTrue(RecallRows.show(stamp,ID));
        assertNotNull(b.getBackground());
        RecallRows.bind(holder,row);
        assertNull(b.getBackground());
        assertEquals(0,b.getPaddingTop());
    }
    @Test public void independentOptionsAndStaleCallback(){
        box(row,SENDER);
        FrameLayout b=box(content,TEXT);
        b.setPadding(4,5,6,7);
        b.setMinimumWidth(290);
        for(boolean own:new boolean[]{true,false})for(boolean peer:new boolean[]{true,false}){
            SettingsStore.settings.put(RecallOptions.OWN,own);
            SettingsStore.settings.put(RecallOptions.PEER,peer);
            assertEquals(peer,RecallRows.show(stamp,ID));
            assertEquals(peer,b.getPaddingTop()>5);
            assertEquals(290,b.getMinimumWidth());
            assertEquals(own,RecallOptions.enabled(RecallOptions.OWN));
        }
        SettingsStore.settings.clear();
        stamp.setTag(IDS,Collections.singleton("10008"));
        assertFalse(RecallRows.show(stamp,ID));
        assertNull(b.getBackground());
        stamp.setTag(IDS,null);
        assertFalse(RecallRows.show(stamp,ID));
        assertEquals(5,b.getPaddingTop());
    }
    @Test public void mediaFramesAndNoTargetFallback(){
        box(row,AVATAR);
        FrameLayout hidden=box(content,TEXT);
        hidden.setVisibility(View.GONE);
        for(int kind:new int[]{IMAGE,VIDEO,CONTENT}) {
            FrameLayout b=kind==CONTENT ? content : box(content,kind);
            assertTrue(RecallRows.show(stamp,ID));
            red(draw(b,220,90));
            red(draw(b,280,130));
            assertEquals(0,b.getPaddingTop());
            RecallRows.before(holder);
            assertEquals(Color.WHITE,draw(b,200,130).getPixel(100,100));
            if(kind!=CONTENT)content.removeView(b);
            RecallRows.bind(holder,row);
        }
        row.removeView(content);
        assertFalse(RecallRows.show(stamp,ID));
    }
    @Test public void gridOnlyAffectedCellReplacesNativeBadge(){
        box(row,AVATAR);
        FrameLayout cell=box(content,0x7f0b0110);
        FrameLayout sibling=box(content,0x7f0b0111);
        assertFalse(RecallRows.nativeBadge(true,cell,ID));
        assertFalse(RecallRows.nativeBadge(false,sibling,"10008"));
        red(draw(cell,180,90));
        assertEquals(Color.WHITE,draw(sibling,180,90).getPixel(130,80));
        RecallRows.clearCell(cell);
        assertEquals(Color.WHITE,draw(cell,180,90).getPixel(130,80));
        assertTrue(RecallRows.nativeBadge(true,cell,null));
        SettingsStore.settings.put(RecallOptions.PEER,false);
        assertTrue(RecallRows.nativeBadge(true,cell,ID));
        SettingsStore.settings.clear();
        box(row,READS);
        assertTrue(RecallRows.nativeBadge(true,cell,ID));
        assertEquals(Color.WHITE,draw(cell,180,90).getPixel(130,80));
    }
    @Test public void restoreLineTextSelectorAndOrdinaryMessage(){
        box(row,AVATAR);
        FrameLayout bubble=box(content,TEXT);
        // Both LINE chat_ui_other_text_bg and chat_ui_other_text_no_tail_bg use selectors.
        android.graphics.drawable.StateListDrawable selector=new android.graphics.drawable.StateListDrawable();
        selector.addState(new int[0],new ColorDrawable(Color.WHITE));
        bubble.setBackground(selector);
        bubble.setPadding(13,6,13,8);
        assertTrue(RecallRows.show(stamp,ID));
        red(draw(bubble,180,96));
        RecallRows.before(holder);
        assertSame(selector,bubble.getBackground());
        assertEquals(6,bubble.getPaddingTop());
        assertEquals(Color.WHITE,draw(bubble,180,96).getPixel(140,80));
    }
}
