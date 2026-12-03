package app.zipper.knot;
import static org.junit.Assert.*;
import android.app.Activity;
import android.view.*;
import android.widget.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=35)
public class HomeRowsTest {
    @Test public void optionsAndRecreatedRows() {
        int[] ids={0x7f0b1035,0x7f0b104e,0x7f0b1053,0x7f0b1045};
        Activity a=Robolectric.buildActivity(Activity.class).setup().get();
        for(int mask=0;mask<4;mask++) for(int kind=0;kind<4;kind++) for(boolean already:new boolean[]{false,true}) {
            FrameLayout host=new FrameLayout(a);a.setContentView(host);
            LinearLayout row=new LinearLayout(a);
            View child=kind<2?row:new TextView(a);child.setId(ids[kind]);
            if(child!=row)row.addView(child);
            View unrelated=new View(a); unrelated.setId(ids[kind]);host.addView(unrelated);
            KnotConfig cfg=new KnotConfig();
            cfg.removeHomeRecommendations.enabled=(mask&1)!=0; cfg.removeHomeServices.enabled=(mask&2)!=0;
            boolean on=kind==0?cfg.removeHomeRecommendations.enabled:cfg.removeHomeServices.enabled;
            if(already)host.addView(row);
            HomeRows.watch(row,kind,cfg);
            if(!already)host.addView(row);
            assertEquals(on?View.GONE:View.VISIBLE,row.getVisibility());
            assertEquals(View.VISIBLE,unrelated.getVisibility());
            if(on)assertEquals(0,row.getLayoutParams().height);
            host.removeView(row);row.setVisibility(View.VISIBLE);host.addView(row);
            assertEquals(on?View.GONE:View.VISIBLE,row.getVisibility());
        }
    }
}
