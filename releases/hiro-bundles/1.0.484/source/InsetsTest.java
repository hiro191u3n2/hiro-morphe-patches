package hiro.test;
import static org.junit.Assert.*;
import android.app.Activity;
import android.graphics.Insets;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toolbar;
import android.view.Gravity;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Layout-level test of Android inset handling with the same parent chain and flags as list_pro_no_drawer. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},manifest=Config.NONE, qualifiers="w412dp-h915dp-xxhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class InsetsTest {
    @Test public void insets() {
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=controller.get();
            activity.getApplicationInfo().targetSdkVersion=37;
            activity.getWindow().setDecorFitsSystemWindows(false);
            for (boolean patch:new boolean[]{false,true}) {
                RelativeLayout root=new RelativeLayout(activity);
                if (patch) root.setFitsSystemWindows(true);
                root.setClipChildren(false);
                root.setClipToPadding(false);
                FrameLayout content=new FrameLayout(activity);
                LinearLayout column=new LinearLayout(activity);
                column.setOrientation(LinearLayout.VERTICAL);
                column.setClipChildren(false);
                column.setClipToPadding(false);
                Toolbar bar=new Toolbar(activity);
                bar.setFitsSystemWindows(true);
                int height=168;
                bar.setMinimumHeight(height);
                TextView title=new TextView(activity);
                title.setGravity(Gravity.CENTER_VERTICAL);
                title.setTextSize(18);
                title.setMaxLines(1);
                title.setText("フォルダ");
                title.setEllipsize(android.text.TextUtils.TruncateAt.END);
                bar.addView(title,-2,-1);
                column.addView(bar,-1,height);
                content.addView(column,-1,-1);
                root.addView(content,-1,-1);
                activity.setContentView(root);
                for (int[] values:new int[][]{{0,0,0,0},{0,84,0,72},{0,120,0,72},{0,144,0,48},{108,48,0,72},{0,0,108,0},{0,84,0,72},{0,0,0,0}}) {
                    Insets in=Insets.of(values[0],values[1],values[2],values[3]);
                    WindowInsets wi=new WindowInsets.Builder()
                         .setInsets(WindowInsets.Type.statusBars(),Insets.of(0,in.top,0,0))
                         .setInsets(WindowInsets.Type.navigationBars(),Insets.of(in.left,0,in.right,in.bottom))
                         .setVisible(WindowInsets.Type.systemBars(),true).build();
                    root.dispatchApplyWindowInsets(wi);
                    for (String text:new String[]{"フォルダ","動画","旅行の動画 2026","フォルダ"}) {
                        title.setText(text);
                        root.measure(View.MeasureSpec.makeMeasureSpec(1236,View.MeasureSpec.EXACTLY),
                                     View.MeasureSpec.makeMeasureSpec(2745,View.MeasureSpec.EXACTLY));
                        root.layout(0,0,1236,2745);
                        int top=content.getTop()+column.getTop()+bar.getTop();
                        System.out.println("label="+text+" sdk="+Build.VERSION.SDK_INT+" fixed="+patch+" status="+in.top+" top="+top+" pad="+bar.getPaddingTop()+" title="+title.getMeasuredHeight()+" text="+title.getLineHeight());
                        assertEquals(text, title.getText().toString());
                        if (patch) {
                            assertEquals(in.left, root.getPaddingLeft());
                            assertEquals(in.right, root.getPaddingRight());
                            assertEquals(in.bottom, root.getPaddingBottom());
                            assertEquals(in.top,top);
                            assertEquals(0,bar.getPaddingTop());
                            assertEquals(height,title.getMeasuredHeight());
                            assertTrue(title.getLineHeight()<=title.getMeasuredHeight());
                        } else {
                            assertEquals(0,top);
                            assertEquals(in.top,bar.getPaddingTop());
                            assertEquals(in.bottom,bar.getPaddingBottom());
                            assertEquals(Math.max(0,height-in.top-in.bottom),title.getMeasuredHeight());
                        }
                    }
                }
            }
        }
    }
}
