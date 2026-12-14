package hiro.test;
import static org.junit.Assert.*;
import android.app.Activity;
import android.graphics.Insets;
import android.graphics.Rect;
import android.os.Build;
import android.view.DisplayCutout;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toolbar;
import android.widget.ActionMenuView;
import app.hiro.mxplay.TopBar;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Actual 1.93.4 XML with a platform Toolbar in place of AppCompat. */
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
@Config(application=MxInsetsTest.TestApplication.class, sdk={36,37},qualifiers="w500dp-h915dp-xxhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class MxInsetsTest {
    public static class TestApplication extends android.app.Application {}
    static void layout(View root,int width) {
        for(int i=0;i<4;i++) {
            root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                         View.MeasureSpec.makeMeasureSpec(2745,View.MeasureSpec.EXACTLY));
            root.layout(0,0,width,2745);
            root.getViewTreeObserver().dispatchOnPreDraw();
        }
    }
    static int[] painted(Toolbar bar) {
        android.graphics.Bitmap pixels=android.graphics.Bitmap.createBitmap(bar.getWidth(),bar.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas=new android.graphics.Canvas(pixels);
        bar.setBackgroundColor(0);
        bar.draw(canvas);
        int[] rows=new int[10];
        for(int x=0;x<pixels.getWidth();x++) {
            int idx=x<900?0:1+(x-900)/150; 
            for(int y=0;y<pixels.getHeight();y++) if(android.graphics.Color.alpha(pixels.getPixel(x,y))>75) {
                rows[idx]++;rows[idx+5]+=y;
            }
        }
        for(int i=0;i<5;i++) if(rows[i]>0) rows[i+5]/=rows[i];
        System.out.println("paint="+java.util.Arrays.toString(rows));
        pixels.recycle();
        return rows;
    }
    @Test public void insets() {
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=controller.get();
            activity.setTheme(0x7f130179);
            activity.getWindow().setDecorFitsSystemWindows(false);
            RelativeLayout root=new RelativeLayout(activity);
            root.setFitsSystemWindows(true);
            root.setClipChildren(false);
            root.setClipToPadding(false);
            FrameLayout content=new FrameLayout(activity);
            LinearLayout column=new LinearLayout(activity);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setClipChildren(false);
            column.setClipToPadding(false);
            android.view.LayoutInflater inflater=android.view.LayoutInflater.from(activity).cloneInContext(activity);
            inflater.setFactory((name,context,attrs)->"androidx.appcompat.widget.Toolbar".equals(name) ? new Toolbar(context,attrs) : null);
            content.addView(column,-1,-1);
            root.addView(content,-1,-1);
            activity.setContentView(root);
            for(int batch=0;batch<2;batch++) {
                column.removeAllViews();
                Toolbar bar=(Toolbar)inflater.inflate(0x7f0d029f, column, false);
                TextView title=bar.findViewById(0x7f0a0985);
                assertTrue(bar.getFitsSystemWindows());
                title.setText("フォルダ");
                for(int icon:new int[]{0x7f080580,0x7f080584,0x7f080613,0x7f08057f})
                    bar.getMenu().add("").setIcon(icon).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
                column.addView(bar);
                if(batch==0) TopBar.install(root);
                for (int[] values:new int[][]{{1500,0,0,0,0},{1500,0,84,0,0},{1500,0,120,0,1},{1500,0,0,0,1},
                    {1040,0,0,0,1},{1500,108,48,0,0},{1500,0,0,108,0},{1500,0,84,0,0},{1500,0,0,0,0}}) {
                    int w=values[0], t=values[2];
                    WindowInsets.Builder wb=new WindowInsets.Builder()
                         .setInsets(WindowInsets.Type.statusBars(),Insets.of(0,t,0,0))
                         .setInsets(WindowInsets.Type.navigationBars(),Insets.of(values[1],0,values[3],72))
                         .setVisible(WindowInsets.Type.navigationBars(),true)
                         .setVisible(WindowInsets.Type.statusBars(),t>0);
                    if (values[4]==1) wb.setDisplayCutout(new DisplayCutout(Insets.of(0,108,0,0),null,
                            new Rect(w/2-40,0,w/2+40,108),null,null));
                    root.dispatchApplyWindowInsets(wb.build());
                    for (String text:new String[]{"フォルダ","動画","旅行の動画 2026／2025／2024／2023／2022／2021／2020 ほか","フォルダ"}) {
                        title.setText(text);
                        layout(root,w);
                        int top=content.getTop()+column.getTop()+bar.getTop();
                        int n=0;
                        for(int i=0;i<bar.getChildCount();i++) if(bar.getChildAt(i) instanceof ActionMenuView) {
                            ActionMenuView menu=(ActionMenuView)bar.getChildAt(i);
                            n=menu.getChildCount();
                            for(int j=0;j<n;j++) {
                                View item=menu.getChildAt(j);
                                assertTrue(item.getHeight()>=144);
                                boolean shifted=item.getScrollY()>0;
                                if(item instanceof TextView)
                                    for(android.graphics.drawable.Drawable d:((TextView)item).getCompoundDrawables())
                                        if(d!=null && d.getBounds().top<0) shifted=true;
                                assertTrue(shifted);
                            }
                        }
                        System.out.println("sdk="+Build.VERSION.SDK_INT+" w="+w+" status="+t+" hole="+values[4]+" top="+top+" title="+title.getMeasuredHeight()+" text="+title.getLineHeight()+" shift="+title.getScrollY()+" max="+title.getMaxWidth());
                        if(w==1500 && t==0 && values[1]==0 && values[3]==0 && batch==0 && text.equals("フォルダ") && values[4]==0) {
                            int[] moved=painted(bar);
                            for(int i=0;i<bar.getChildCount();i++) if(bar.getChildAt(i) instanceof ActionMenuView) {
                                ActionMenuView menu=(ActionMenuView)bar.getChildAt(i);
                                for(int j=0;j<menu.getChildCount();j++) {
                                    View item=menu.getChildAt(j);
                                    item.scrollTo(0,0);
                                    if(item instanceof TextView)
                                        for(android.graphics.drawable.Drawable d:((TextView)item).getCompoundDrawables())
                                            if(d!=null) d.setBounds(0,0,d.getBounds().width(),d.getBounds().height());
                                }
                            }
                            title.scrollTo(0,0); 
                            int[] orig=painted(bar);
                            for(int x=0;x<5;x++) {
                                assertTrue(moved[x]>0);
                                assertEquals(orig[x],moved[x]);
                                assertEquals(orig[x+5]-24,moved[x+5]);
                            }
                            bar.requestLayout();
                            layout(root,w);
                        }
                        assertEquals(4,n);
                        assertEquals(text, title.getText().toString());
                        assertEquals(values[1], root.getPaddingLeft());
                        assertEquals(values[3], root.getPaddingRight());
                        assertEquals(72, root.getPaddingBottom());
                        assertEquals(w==1040?108:t,top);
                        assertEquals(0,bar.getPaddingTop());
                        assertEquals(144,title.getMeasuredHeight());
                        assertTrue(title.getLineHeight()<=title.getMeasuredHeight());
                        assertTrue(title.getScrollY()>0);
                        if (w==1500 && t==0 && values[4]==1) assertTrue(title.getRight()<=w/2-40);
                    }
                }
            }
        }
    }
}
