import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/** Drives the production renderer and bridge with the target APK's field and resource contracts. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},qualifiers="ja-rJP-w411dp-h891dp-xxhdpi",application=Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DisplayIntegrityTest {
    static final ZoneId JAPAN=ZoneId.of("Asia/Tokyo");
    static e34 emit(ja7 state, int w,int h,long now){
        e34 c=new e34();c.context=RuntimeEnvironment.getApplication();c.size=new bu2(w,h);
        assertTrue(HiroLiveWeatherCard.show(state,new u66(),new sya(),c,now));
        return c;
    }
    static b10 area(String id,String name,boolean current){
        b10 a=new b10();a.a=current?"current":"registered";a.b=id;a.c=name;return a;
    }
    static mr3 forecast(LocalTime sunset){
        gq3 d=new gq3();d.a=new y76();d.a.a=LocalDate.now(JAPAN);
        d.b=new i86();d.b.a=LocalDateTime.now(JAPAN).minusMinutes(1);d.r=new q96();d.r.a=sunset;
        mr3 f=new mr3();f.c=List.of(d);return f;
    }
    @Test public void aCurrentAreaChangeCannotMixTwoMunicipalitiesWithTheSameName(){
        Context c=RuntimeEnvironment.getApplication();
        ja7 state=SunsetBridgeTest.state();state.c="13206";state.b="府中市";
        long now=System.currentTimeMillis();
        b10 tokyo=area("13206","府中市",true),hiroshima=area("34208","府中市",true);
        HiroSunset.select(c,tokyo);HiroSunset.capture(c,tokyo,forecast(LocalTime.of(16,30)));
        e34 original=emit(state,110,160,now);
        assertTrue(original.spoken,original.spoken.contains("日の入り 16:30"));
        assertTrue(original.spoken,original.spoken.contains("気温 -12.4"));
        HiroSunset.select(c,hiroshima);HiroSunset.capture(c,hiroshima,forecast(LocalTime.of(17,10)));
        e34 pending=emit(state,110,160,now);
        assertFalse("mixed Tokyo measurements and Hiroshima sunset: "+pending.spoken,pending.spoken.contains("17:10"));
        assertFalse(pending.spoken,pending.spoken.contains("-12.4"));
        assertFalse(pending.spoken.contains("晴れ"));assertFalse(pending.spoken.contains("風向"));
        assertTrue(pending.spoken.contains("気温 データなし"));assertTrue(pending.spoken.contains("日の入り データなし"));
        assertFalse(original.bitmap.sameAs(pending.bitmap));
        state.a="registered";
        e34 fixed=emit(state,110,160,now);
        assertTrue(fixed.spoken,fixed.spoken.contains("気温 -12.4"));assertTrue(fixed.spoken.contains("日の入り 16:30"));
        state.a="current";state.c="34208";state.g.values[0]="3.7";
        e34 committed=emit(state,110,160,now);
        assertTrue(committed.spoken,committed.spoken.contains("気温 3.7"));assertTrue(committed.spoken.contains("日の入り 17:10"));
    }
    @Test public void sunsetAndObservationUseTheSameInstantAcrossJapaneseMidnight() {
        Context ctx=RuntimeEnvironment.getApplication();
        LocalDate next=LocalDate.now(JAPAN), prior=next.minusDays(1);
        long clock=prior.atTime(23,59,59).atZone(JAPAN).toInstant().toEpochMilli();
        ja7 state=SunsetBridgeTest.state();state.a="registered";state.c="13206";state.b="府中市";
        state.g.a=clock;state.j=clock;
        mr3 result=forecast(LocalTime.of(16,31));
        gq3 first=result.c.get(0), second=forecast(LocalTime.of(16,32)).c.get(0);
        first.a.a=prior;first.b.a=prior.atTime(12,0);second.a.a=next;second.b.a=first.b.a;
        result.c=List.of(first,second);
        HiroSunset.captureForDate(ctx,area("13206","府中市",false),result,prior);
        e34 before=emit(state,110,160,clock);
        assertTrue(before.spoken,before.spoken.contains("23:59 現在"));
        assertTrue("a clock read just after midnight must not select tomorrow's sunset: "+before.spoken,
                before.spoken.contains("日の入り 16:31"));
        e34 after=emit(state,110,160,clock+1000);
        assertTrue(after.spoken,after.spoken.contains("23:59 観測"));assertTrue(after.spoken.contains("日の入り 16:32"));
        assertFalse(before.bitmap.sameAs(after.bitmap));
    }

    @Test public void validLocalizedHumidityAndUserSelectedNativePrimarySurvive() {
        ja7 s=SunsetBridgeTest.state();s.a="registered";s.g.d=67.8f;
        s.g.values[1]=String.format(java.util.Locale.forLanguageTag("ar-EG"),"%.0f",s.g.d);
        e34 live=emit(s,110,160,System.currentTimeMillis());
        assertTrue(live.spoken,live.spoken.contains("湿度 "+s.g.values[1]+"%"));
        for(h66 selection:new h66[]{h66.c,h66.d,h66.e,h66.f,h66.g}){
            s.d=selection;e34 untouched=new e34();
            assertFalse(HiroLiveWeatherCard.show(s,new u66(),new sya(),untouched));
            assertEquals(0,untouched.emits);assertTrue(untouched.reads.isEmpty());
        }
    }
    @Test public void impossibleStockValuesAreIndividuallyMarkedUnavailable(){
        ja7 s=SunsetBridgeTest.state();s.a="registered";long now=System.currentTimeMillis();
        s.g.d=100.4f;s.g.e=-0.2f;s.g.f=-3f;s.g.h=-5;
        // Stock wi1.a0 formats humidity to zero decimal places, all other values use toString.
        s.g.values[1]=String.format(java.util.Locale.JAPAN,"%.0f",s.g.d);
        s.g.values[2]=String.valueOf(s.g.f);s.g.values[3]=String.valueOf(s.g.e);s.g.values[5]=String.valueOf(s.g.h);
        e34 invalid=emit(s,160,220,now);
        for(String field:new String[]{"湿度","風速","雨量","日照時間"})assertTrue(invalid.spoken,invalid.spoken.contains(field+" データなし"));
        assertTrue(invalid.spoken.contains("気温 -12.4"));assertFalse(invalid.spoken.contains("風向"));
        s.g.d=null;s.g.e=null;s.g.f=null;s.g.h=null;s.g.values[1]=s.g.values[2]=s.g.values[3]=s.g.values[5]="---";
        assertTrue("invalid and absent measurements draw identical pixels",invalid.bitmap.sameAs(emit(s,160,220,now).bitmap));
        s.g.d=100f;s.g.e=0f;s.g.f=0f;s.g.h=0;s.g.values[1]="100";s.g.values[2]="0.0";s.g.values[3]="0.0";s.g.values[5]="0";
        e34 limits=emit(s,160,220,now);
        assertTrue(limits.spoken,limits.spoken.contains("湿度 100%"));assertTrue(limits.spoken.contains("雨量 0.0mm"));
        assertTrue(limits.spoken.contains("風速 0.0m/s"));assertTrue(limits.spoken.contains("日照時間 0分"));
        assertFalse(limits.spoken.contains("風向"));
    }
}
