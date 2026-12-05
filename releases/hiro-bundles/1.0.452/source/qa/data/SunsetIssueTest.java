import android.app.Application;
import android.content.Context;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37}, application=Application.class)
public class SunsetIssueTest {
    @Test public void oldFutureVersionIsHiddenImmediatelyAndARealResponseRepairsIt() {
        Context context=RuntimeEnvironment.getApplication();
        LocalDate today=LocalDate.of(2026,12,5);
        LocalDateTime now=today.atTime(10,15);
        String key=today+"/90001";
        context.getSharedPreferences("hiro_live_sunset_v1",0).edit().clear()
                .putString(key,"2026-12-05T10:20:00|19:00").commit();
        ja7 state=new ja7();state.a="saved";state.c="90001";
        b10 place=new b10();place.a=state.a;place.b=state.c;
        assertEquals("--:--",HiroSunset.readAt(context,state,now));
        gq3 row=new gq3();row.a=new y76();row.a.a=today;row.b=new i86();row.r=new q96();
        mr3 forecast=new mr3();forecast.c=Collections.singletonList(row);
        row.b.a=now.minusHours(1);row.r.a=LocalTime.of(16,20);
        HiroSunset.captureAt(context,place,forecast,now);
        assertEquals("16:20",HiroSunset.readAt(context,state,now));
        row.b.a=now.plusSeconds(1);row.r.a=LocalTime.of(17,1);
        HiroSunset.captureAt(context,place,forecast,now);
        assertEquals("16:20",HiroSunset.readAt(context,state,now));
        HiroSunset.captureAt(context,place,forecast,now.plusSeconds(1));
        assertEquals("17:01",HiroSunset.readAt(context,state,now.plusSeconds(1)));
    }
}
