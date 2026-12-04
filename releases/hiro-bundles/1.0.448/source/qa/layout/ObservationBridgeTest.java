import android.app.Application;
import android.graphics.Bitmap;
import app.hiro.yahooweather.card.WeatherCard;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.util.TimeZone;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},qualifiers="ja-rJP-w411dp-h891dp-xxhdpi",application=Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ObservationBridgeTest {
    static final ZoneId JAPAN=ZoneId.of("Asia/Tokyo");
    static e34 emit(ja7 state,int width,int height) {
        return emit(state,width,height,null);
    }
    static e34 emit(ja7 state,int width,int height,Long fixedNow) {
        e34 c=new e34();
        c.context=RuntimeEnvironment.getApplication();
        c.size=new bu2(width,height);
        if(fixedNow==null) assertTrue(HiroLiveWeatherCard.show(state,new u66(),new sya(),c));
        else {
            try {
                // The original bridge only had its system-clock entry. Running it here
                // reproduces its behavior on the same actual historical widget state.
                var show=HiroLiveWeatherCard.class.getDeclaredMethod("show",ja7.class,u66.class,sya.class,e34.class,long.class);
                assertEquals(true,show.invoke(null,state,new u66(),new sya(),c,fixedNow.longValue()));
            } catch (NoSuchMethodException oldBridge) {
                assertTrue(HiroLiveWeatherCard.show(state,new u66(),new sya(),c));
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }
        return c;
    }

    @Test public void priorCalendarDateAppearsInActualImageAndSpokenJapaneseTime() {
        ja7 state=SunsetBridgeTest.state();
        state.e=u0d.c;
        ZonedDateTime sample=LocalDate.of(2026,12,4).atTime(23,59).atZone(JAPAN);
        long now=sample.plusMinutes(15).toInstant().toEpochMilli();
        state.g.a=sample.toInstant().toEpochMilli();
        String monthDay=sample.getMonthValue()+"/"+sample.getDayOfMonth();
        String expected=monthDay+" 23:59 観測";
        TimeZone original=TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
            e34 c=emit(state,110,160,now);
            assertTrue(c.spoken,c.spoken.contains(expected));
            String[] values=state.g.values.clone();values[4]="--:--";
            String[] units=state.g.units.clone();units[4]="";
            Bitmap direct=WeatherCard.render(c.context,110,160,state.b,true,expected,0x7f080368,
                    values,units,state.g.g,true);
            assertTrue("display and screen reader use the same dated Japanese observation",direct.sameAs(c.bitmap));
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @Test public void symbolsAndNonfiniteNumbersHaveMissingSemantics() {
        ja7 state=SunsetBridgeTest.state();
        state.g.a=System.currentTimeMillis()-60_000;state.g.values=new String[]{"NaN","Infinity","-Infinity",null,"1000.0","---"};
        state.g.units[3]=null;
        e34 absent=emit(state,160,220);
        for(String field:new String[]{"気温","湿度","風速","雨量","日の入り","日照時間"})
            assertTrue(absent.spoken,absent.spoken.contains(field+" データなし"));
        assertTrue(emitMissingTime(state).spoken.contains("観測時刻不明"));
        for(String invalid:new String[]{"NaN","Infinity","null","--:--","---","風向"})
            assertFalse(absent.spoken,absent.spoken.contains(invalid));
        state.g.values=new String[]{"---","---","---","---","1017.0","---"};
        assertTrue("nonfinite observations use existing missing glyphs",absent.bitmap.sameAs(emit(state,160,220).bitmap));
    }

    @Test public void compassOnlyAnnouncesDirectionsActuallyDrawn() {
        String[] wind={"北","北北東","北東","東北東","東","東南東","南東","南南東",
                "南","南南西","南西","西南西","西","西北西","北西","北北西"};
        ja7 state=SunsetBridgeTest.state();
        state.g.values[2]="0.1";
        for(int i=0;i<wind.length;i++){
            state.g.g=Math.round(22.5f*i);
            String spoken=emit(state,110,160).spoken;
            assertTrue(spoken,spoken.contains("、風向 "+wind[i]+"、"));
        }
        state.g.g=360;
        assertTrue(emit(state,110,160).spoken.contains("、風向 北、"));
        assertFalse(emit(state,75,70).spoken.contains("風向"));
        for(String speed:new String[]{"0.0","-0.0","---","NaN"}){
            state.g.g=180;state.g.values[2]=speed;
            e34 noWind=emit(state,110,160);
            assertFalse(noWind.spoken,noWind.spoken.contains("風向"));
            state.g.g=null;
            assertTrue("calm or unavailable has no arrow: "+speed,noWind.bitmap.sameAs(emit(state,110,160).bitmap));
        }
        state.g.values[2]="5.0";state.g.g=null;
        Bitmap noAngle=emit(state,110,160).bitmap;
        for(int badAngle:new int[]{-1,361}){
            state.g.g=badAngle;e34 c=emit(state,110,160);
            assertFalse(c.spoken,c.spoken.contains("風向"));assertTrue(noAngle.sameAs(c.bitmap));
        }
    }

    private static e34 emitMissingTime(ja7 state) {
        long timestamp=state.g.a;
        try {state.g.a=0;return emit(state,160,220);}
        finally {state.g.a=timestamp;}
    }

    @Test public void redrawWithoutWorkerExpiresObservationsAndWeatherIndependently() {
        ja7 state=SunsetBridgeTest.state();
        long now=LocalDate.of(2026,12,5).atTime(6,50).atZone(JAPAN).toInstant().toEpochMilli();
        state.g.a=now-60*60_000;state.j=now-3*60*60_000;
        e34 within=emit(state,110,160,now);
        assertTrue(within.spoken,within.spoken.contains("5:50 観測"));
        assertTrue(within.spoken,within.spoken.contains("気温 -12.4℃"));
        assertTrue("current AMeDAS and separately confirmed older forecast",within.spoken.contains("晴れ"));
        state.g.a--;
        e34 expired=emit(state,110,160,now);
        assertTrue(expired.spoken.contains("観測時刻不明"));
        assertTrue(expired.spoken.contains("気温 データなし"));assertFalse(expired.spoken.contains("晴れ"));
        assertFalse("old readings must also disappear visually",within.bitmap.sameAs(expired.bitmap));
        state.g.a=now+1;
        e34 future=emit(state,110,160,now);
        assertEquals(expired.spoken,future.spoken);assertTrue(expired.bitmap.sameAs(future.bitmap));
        state.j=now-10*60_000;
        e34 independent=emit(state,110,160,now);
        assertTrue(independent.spoken.contains("晴れ"));assertTrue(independent.spoken.contains("気温 データなし"));
        assertFalse(independent.bitmap.sameAs(expired.bitmap));
    }

    @Test public void clearWeatherSwitchesAtSixAndEighteenInJapanRegardlessOfIssueHour() {
        ja7 state=SunsetBridgeTest.state();
        LocalDate day=LocalDate.of(2026,12,5);
        for(int[] clock:new int[][]{{5,59},{6,0},{7,0},{17,59},{18,0},{19,0}}){
            ZonedDateTime local=day.atTime(clock[0],clock[1]).atZone(JAPAN);
            long now=local.toInstant().toEpochMilli();
            state.g.a=now-10*60_000;
            state.j=local.minusHours(6).toInstant().toEpochMilli();
            e34 displayed=emit(state,110,160,now);
            boolean night=clock[0]<6 || clock[0]>=18;
            assertEquals("weather at "+local+" issued six hours earlier",night,yoc.isNight);
            String[] values=state.g.values.clone();values[4]="--:--";
            String[] units=state.g.units.clone();units[4]="";
            String time=java.time.format.DateTimeFormatter.ofPattern("H:mm").format(local.minusMinutes(10))+" 現在";
            Bitmap expected=WeatherCard.render(displayed.context,110,160,state.b,true,time,
                    night?0x7f080368:0x7f08034f,values,units,state.g.g,false);
            state.e=u0d.d;
            assertTrue("native sun/moon art "+local,expected.sameAs(emit(state,110,160,now).bitmap));
        }
    }

    @Test public void compactUnknownTimeIsExplicitAndLastCharacterIsVisible() {
        ja7 state=SunsetBridgeTest.state();state.g.a=0;state.j=0;state.e=u0d.c;
        String[] absent={"---","---","---","---","--:--","---"};
        for(int[] size:new int[][]{{64,56},{110,40},{78,78},{110,160}}){
            e34 c=emit(state,size[0],size[1]);
            assertTrue(c.spoken,c.spoken.contains("観測時刻不明"));
            Bitmap direct=WeatherCard.render(c.context,size[0],size[1],state.b,true,"観測時刻不明",0,
                    absent,state.g.units,null,true);
            Bitmap changed=WeatherCard.render(c.context,size[0],size[1],state.b,true,"観測時刻不暗",0,
                    absent,state.g.units,null,true);
            assertTrue("unknown label in rendered widget",direct.sameAs(c.bitmap));
            assertFalse("final glyph clipped "+size[0]+"x"+size[1],direct.sameAs(changed));
        }
    }

    @Test public void sameDayFreshAndStaleAreDistinctInTheActualBridge() {
        ja7 state=SunsetBridgeTest.state();
        long now=System.currentTimeMillis();
        state.g.a=now-60_000;
        if(LocalDate.now(JAPAN).equals(java.time.Instant.ofEpochMilli(state.g.a).atZone(JAPAN).toLocalDate()))
            assertTrue(emit(state,110,160).spoken.contains(" 現在"));
        state.g.a=now-31*60_000;
        assertTrue(emit(state,110,160).spoken.contains(" 観測"));
    }
}
