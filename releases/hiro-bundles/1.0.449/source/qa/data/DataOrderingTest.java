import android.app.Application;
import android.content.Context;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},application=Application.class)
public class DataOrderingTest {
    private final LocalDate today=LocalDate.of(2026,12,5);
    private final LocalDateTime morning=today.atTime(6,0);
    private Context context;
    private final b10 place=new b10();
    private final ja7 widget=new ja7();

    @Before public void setUp(){
        context=RuntimeEnvironment.getApplication();
        context.getSharedPreferences("hiro_live_sunset_v1",0).edit().clear().commit();
        place.a="90001";place.b="90001";place.c="テスト市";
        widget.a="90001";widget.b=place.c;widget.c=place.b;
    }
    gq3 day(LocalDate date,LocalDateTime revision,String time){
        gq3 d=new gq3();d.a=new y76();d.a.a=date;
        d.b=new i86();d.b.a=revision;d.r=new q96();d.r.a=LocalTime.parse(time);return d;
    }
    void capture(gq3... days){
        mr3 result=new mr3();result.c=Arrays.asList(days);HiroSunset.captureForDate(context,place,result,today);
    }
    @Test public void delayedFirstResponseCannotResurrectAnOmissionOnAnEmptyCache(){
        capture(day(today.plusDays(1),morning.plusHours(1),"16:32"));
        assertEquals("--:--",HiroSunset.readForDate(context,widget,today));
        capture(day(today,morning,"16:26"),day(today.plusDays(1),morning,"16:29"));
        assertEquals("--:--",HiroSunset.readForDate(context,widget,today));
        assertEquals("16:32",HiroSunset.readForDate(context,widget,today.plusDays(1)));
        capture(day(today,morning.plusHours(2),"16:31"));
        assertEquals("16:31",HiroSunset.readForDate(context,widget,today));
    }
    @Test public void newerForecastForTheSameDateWinsIndependentlyOfRowOrder(){
        capture(day(today,morning.plusHours(1),"16:31"),day(today,morning,"16:26"));
        assertEquals("16:31",HiroSunset.readForDate(context,widget,today));
    }
}
