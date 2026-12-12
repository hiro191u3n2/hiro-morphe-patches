package app.zipper.knot.ui.settings;
import static org.junit.Assert.*;
import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37}, application=Application.class, manifest=Config.NONE, qualifiers="ja-rJP-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BadgeTest {
    static TextView label(boolean dark, float size) {
        return label(dark, size, 1);
    }
    static TextView label(boolean dark, float size, float scale) {
        Context root = RuntimeEnvironment.getApplication();
        Configuration c = new Configuration(root.getResources().getConfiguration());
        c.fontScale = scale;
        c.uiMode = (c.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | (dark ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        Context ctx = new ContextThemeWrapper(root.createConfigurationContext(c), dark ? android.R.style.Theme_Material : android.R.style.Theme_Material_Light);
        TextView tv = new TextView(ctx);
        tv.setTextColor(dark ? 0xffeeeeee : 0xff222222);
        tv.setTextSize(size);
        return tv;
    }
    static Bitmap render(TextView tv, int dp, boolean dark) {
        int width = Math.round(dp * tv.getResources().getDisplayMetrics().density);
        tv.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        tv.layout(0,0,width,tv.getMeasuredHeight());
        Bitmap b = Bitmap.createBitmap(width,tv.getHeight(),Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        canvas.drawColor(dark ? 0xff222222 : 0xffffffff);
        tv.draw(canvas);
        return b;
    }
    static final String KEY="hiro_hide_home_search";
    static final String TITLE="ホームの検索バーを非表示";
    static final String DESC="変更後はLINEを再起動してください。";
    static class Row extends FrameLayout {
        final TextView title, desc;
        final Switch toggle;
        final Object tag = new Object();
        int taps;
        Row(TextView name, String label, boolean enabled) {
            super(name.getContext());
            Context ctx = name.getContext();
            LinearLayout nested = new LinearLayout(ctx);
            nested.setOrientation(LinearLayout.VERTICAL);
            title = name;
            title.setText(label);
            desc = new TextView(ctx);
            desc.setText(DESC);
            nested.addView(title);
            nested.addView(desc);
            addView(nested);
            toggle = new Switch(ctx);
            toggle.setChecked(enabled);
            addView(toggle);
            setTag(tag);
            setOnClickListener(v -> { ++taps; toggle.toggle(); });
        }
        void untouched(boolean enabled) {
            assertSame(tag,getTag());
            assertEquals(DESC,desc.getText().toString());
            assertEquals(enabled,toggle.isChecked());
            assertFalse(title.isClickable());
            assertTrue(performClick());
            assertEquals(!enabled,toggle.isChecked());
            assertEquals(1,taps);
        }
    }
    @Test public void originalOptionsStayUntouched() {
        for(String key : new String[]{"remove_ads","hiro_unknown",null}) for(String text : new String[]{"広告を非表示",TITLE}) {
            Row r=new Row(label(false,16),text,false);
            CharSequence before=r.title.getText();
            HiroBadge.decorate(r,key,text);
            assertSame(before,r.title.getText());
            r.untouched(false);
        }
        Row r=new Row(label(true,16),"別の項目",true);
        HiroBadge.decorate(r,KEY,TITLE);
        assertEquals("別の項目",r.title.getText().toString());
        r.untouched(true);
    }
    @Test public void nativeRender() {
        int wrapped=0, inline=0, count=0;
        for(boolean dark:new boolean[]{false,true}) {
            for(boolean on:new boolean[]{false,true}) {
                for(float size:new float[]{14,16,22}) {
                    for(float scale:new float[]{1f,1.3f,2f}) {
                      for(int dp:new int[]{140,218,260,330}) {
                        String id="dark="+dark+" on="+on+" size="+size+" width="+dp+" scale="+scale;
                        TextView t=label(dark,size,scale);
                        if(scale>1) assertTrue(id, t.getTextSize()>3*size);
                        id+=" px="+t.getTextSize();
                        t.setSingleLine(true);
                        t.setEllipsize(TextUtils.TruncateAt.END);
                        Row r=new Row(t,TITLE,on);
                        HiroBadge.decorate(r,KEY,TITLE);
                        HiroBadge.decorate(r,KEY,TITLE);
                        r.untouched(on);
                        assertEquals(id,TITLE+" hiro",t.getText().toString());
                        Spanned s=(Spanned)t.getText();
                        ReplacementSpan[] spans=s.getSpans(0,s.length(),ReplacementSpan.class);
                        assertEquals(id,1,spans.length);
                        int start=s.getSpanStart(spans[0]), end=s.getSpanEnd(spans[0]);
                        assertEquals(id,"hiro",s.toString().substring(start,end));
                        Bitmap b=render(t,dp,dark);
                        Layout lay=t.getLayout();
                        int line=lay.getLineForOffset(start);
                        assertEquals(id,line,lay.getLineForOffset(end-1));
                        assertEquals(id,0,lay.getEllipsisCount(line));
                        int w=b.getWidth(), h=b.getHeight(), colors[]=new int[w*h];
                        b.getPixels(colors,0,w,0,0,w,h);
                        int xmin=w,ymin=h,xmax=-1,ymax=-1,blue=0;
                        HashMap<Integer,Integer> histogram=new HashMap<>();
                        for(int i=0;i<colors.length;i++){
                            int c=colors[i];
                            if(Color.blue(c)-Color.red(c)<8) continue;
                            xmin=Math.min(xmin,i%w); xmax=Math.max(xmax,i%w);
                            ymin=Math.min(ymin,i/w); ymax=Math.max(ymax,i/w);
                            histogram.merge(c,1,Integer::sum);
                            blue++;
                        }
                        assertTrue(id+" missing badge",blue>100);
                        assertTrue(id+" clipped "+xmin+","+ymin+","+xmax+","+ymax+" / "+w+"x"+h,xmin>=0 && ymin>0 && xmax<w && ymax<h-1);
                        assertTrue(id+" badge too short",ymax-ymin>0.6*t.getTextSize());
                        assertTrue(id+" badge too narrow",xmax-xmin>1.25*t.getTextSize());
                        assertTrue(id+" badge too wide",xmax-xmin<4*t.getTextSize());
                        ArrayList<Integer> freq=new ArrayList<>(histogram.keySet());
                        freq.sort(Comparator.comparingInt((Integer k)->-histogram.get(k)));
                        assertTrue(id+" missing text",freq.size()>4 && histogram.get(freq.get(1))>12);
                        int fill=freq.get(0),ink=freq.get(1);
                        assertTrue(id+" light/dark fill", (Color.green(fill)<135)==dark);
                        assertTrue(id+" light/dark ink", (Color.green(ink)>Color.green(fill))==dark);
                        if (line>0) wrapped++; else inline++;
                        if (!on && size==16) System.out.printf("%s line=%d/%d bounds=%d,%d..%d,%d colors=%08X/%08X%n",id,line+1,t.getLineCount(),xmin,ymin,xmax,ymax,fill,ink);
                        count++; b.recycle();
                      }
                    }
                }
            }
        }
        assertTrue(wrapped>0 && inline>0);
        System.out.println("API="+android.os.Build.VERSION.SDK_INT+" renders="+count+" wrapped="+wrapped+" inline="+inline);
    }
}
