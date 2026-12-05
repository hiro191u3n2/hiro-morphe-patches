import android.app.Application;
import android.graphics.Bitmap;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37}, qualifiers="ja-rJP-w411dp-h891dp-xxhdpi",application=Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ActiveGlanceClockTest {
    static final long OBS = Instant.parse("2026-12-04T14:59:30.123Z").toEpochMilli();
    static final long[] TIMES = {OBS, OBS+10, OBS+30_000, OBS+1_799_999, OBS+1_800_000,
                                 OBS+3_600_000, OBS+3_600_001, OBS+3_600_002};
    static final class Draws {
        final List<String> labels = new ArrayList<>();
        final List<Bitmap> bitmaps = new ArrayList<>();
        int[] calls;
    }
    static db7 prefs(ja7 weather) {
        LinkedHashMap<Object,Object> raw = new LinkedHashMap<>();
        raw.put(l66.WEATHER, weather);
        return new db7(raw, true);
    }

    static Draws run(boolean patched, db7 saved) {
        xy session = new xy(new t66());
        Draws draws = new Draws();
        draws.calls = ActiveGlanceComposition.run(saved, TIMES,
            (value, now) -> patched ? HiroLiveGlanceClock.stateAt(session,value,RuntimeEnvironment.getApplication(),now) : value,
            (value, now) -> {
                e34 bridge = new e34();
                bridge.context = RuntimeEnvironment.getApplication();
                bridge.size = new bu2(215,160);
                assertTrue(HiroLiveWeatherCard.show(l66.d((db7)value), new u66(), new sya(), bridge, now));
                draws.labels.add(bridge.spoken);
                draws.bitmaps.add(bridge.bitmap);
            });
        return draws;
    }

    @Test public void currentWeatherRecomposesAtMidnightAndExactTimeThresholds() {
        ja7 live = SunsetBridgeTest.state();
        live.a="dict"; live.g.a=OBS; live.j=OBS;
        db7 original = prefs(live);
        Draws old = run(false, original);
        Draws fresh = run(true, original);
        assertArrayEquals(new int[]{1,1,1,1,1,1,1,1},old.calls);
        assertArrayEquals(new int[]{1,1,2,3,4,5,6,6},fresh.calls);
        assertTrue(old.labels.get(0),old.labels.get(0).contains("23:59 現在"));
        assertTrue(fresh.labels.get(1),fresh.labels.get(1).contains("12/4 23:59 観測"));
        assertTrue(fresh.labels.get(5),fresh.labels.get(5).contains("観測時刻不明"));
        assertTrue(fresh.labels.get(5),fresh.labels.get(5).contains("気温 データなし"));
        assertFalse(old.bitmaps.get(0).sameAs(fresh.bitmaps.get(1)));
        assertFalse(fresh.bitmaps.get(4).sameAs(fresh.bitmaps.get(5)));
        assertEquals(1,original.a().size());
        assertSame(live,l66.d(original));
        System.out.println("active Glance same-state calls v448="+Arrays.toString(old.calls)
                +" v449="+Arrays.toString(fresh.calls)+"; native pixels changed at JST midnight and +1h+1ms");
    }

    @Test public void sameMinuteSunsetChangeAndCityChangeInvalidateOnlyTheAffectedCard() {
        android.content.Context context = RuntimeEnvironment.getApplication();
        long base = Math.floorDiv(System.currentTimeMillis(),60_000L) * 60_000L;
        for (boolean patched : new boolean[]{false,true}) {
            context.getSharedPreferences("hiro_live_sunset_v1",0).edit().clear().commit();
            ja7 live = SunsetBridgeTest.state();
            live.a="current"; live.c="13206"; live.b="府中市"; live.g.a=base; live.j=base;
            db7 original = prefs(live);
            xy session = new xy(new t66());
            b10 city = area("13206"), second = area("34208");
            List<String> labels = new ArrayList<>();
            List<Bitmap> pixels = new ArrayList<>();
            int[] calls = ActiveGlanceComposition.run(original,new long[]{base,base+1,base+2,base+3,base+4},
                    (raw, now) -> {
                        int step=(int)(now-base);
                        if(step==0) {
                            HiroSunset.select(context,city);
                            sunset(context,city,now,16,30);
                        } else if(step==1) sunset(context,second,now,17,10);
                        else if(step==2) sunset(context,city,now,16,32);
                        else if(step==3) HiroSunset.select(context,second);
                        return patched?HiroLiveGlanceClock.stateAt(session,raw,context,now):raw;
                    },
                    (raw, now) -> {
                        e34 c=new e34();c.context=context;c.size=new bu2(160,210);
                        assertTrue(HiroLiveWeatherCard.show(l66.d((db7)raw),new u66(),new sya(),c,now));
                        labels.add(c.spoken);pixels.add(c.bitmap);
                    });
            assertArrayEquals(patched?new int[]{1,1,2,3,3}:new int[]{1,1,1,1,1},calls);
            assertTrue(labels.get(0),labels.get(0).contains("16:30"));
            if(patched) {
                assertTrue(labels.get(1),labels.get(1).contains("16:32"));
                assertTrue(labels.get(2),labels.get(2).contains("気温 データなし"));
                assertFalse(labels.get(2),labels.get(2).contains("17:10"));
                assertFalse(pixels.get(0).sameAs(pixels.get(1)));
                assertFalse(pixels.get(1).sameAs(pixels.get(2)));
            }
            assertEquals(1,original.a().size());
            System.out.println("same-minute " + (patched?"v449":"v448") + "=" + Arrays.toString(calls));
        }
    }

    @Test public void repeatedSameMinuteUpdatesRepaintOnlySystemFollowingCardsOnThemeChange() {
        final long now = OBS;
        android.content.Context context = RuntimeEnvironment.getApplication();
        for (u0d appearance : new u0d[]{u0d.e, u0d.c, u0d.d}) {
            ja7 live = SunsetBridgeTest.state();
            live.a = "registered";
            live.g.a = now;
            live.e = appearance;
            xy session = new xy(new t66());
            u66 palette = new u66();
            if (appearance != u0d.e) {
                palette.c = new di3(android.graphics.Color.pack(appearance == u0d.c ? 0xbb101010 : 0xbbffffff));
            }
            List<Bitmap> bitmaps = new ArrayList<>();
            List<Long> backgrounds = new ArrayList<>();
            int[] calls = ActiveGlanceComposition.run(prefs(live),
                    new long[]{now, now + 1, now + 2, now + 3},
                    (raw, time) -> {
                        int step = (int) (time - now);
                        RuntimeEnvironment.setQualifiers(step == 1 || step == 2 ? "+night" : "+notnight");
                        return HiroLiveGlanceClock.stateAt(session, raw, context, time);
                    },
                    (raw, time) -> {
                        e34 bridge = new e34();
                        bridge.context = context;
                        bridge.size = new bu2(110, 160);
                        assertTrue(HiroLiveWeatherCard.show(l66.d((db7)raw), palette, new sya(), bridge, time));
                        bitmaps.add(bridge.bitmap);
                        backgrounds.add(bridge.modifier.bg.a(context));
                    });
            if (appearance == u0d.e) {
                assertArrayEquals(new int[]{1, 2, 2, 3}, calls);
                assertFalse(bitmaps.get(0).sameAs(bitmaps.get(1)));
                assertTrue(bitmaps.get(0).sameAs(bitmaps.get(2)));
                assertNotEquals(backgrounds.get(0), backgrounds.get(1));
                assertEquals(backgrounds.get(0), backgrounds.get(2));
            } else {
                assertArrayEquals(new int[]{1, 1, 1, 1}, calls);
            }
        }
    }

    @Test public void unchangedHumidityUsesTheNewLocaleDigitsAfterASameMinuteUpdate() {
        long now = OBS;
        android.content.Context context = RuntimeEnvironment.getApplication();
        java.util.Locale original = java.util.Locale.getDefault(java.util.Locale.Category.FORMAT);
        java.util.Locale arabic = java.util.Locale.forLanguageTag("ar-EG");
        ja7 live = SunsetBridgeTest.state();
        live.a = "registered";
        live.g.a = now;
        live.g.d = 78f;
        xy session = new xy(new t66());
        List<String> labels = new ArrayList<>();
        List<Bitmap> bitmaps = new ArrayList<>();
        try {
            int[] calls = ActiveGlanceComposition.run(prefs(live), new long[]{now, now+1, now+2, now+3},
                    (raw, time) -> {
                        int step = (int) (time - now);
                        java.util.Locale.setDefault(java.util.Locale.Category.FORMAT,
                                step == 1 || step == 2 ? arabic : java.util.Locale.JAPAN);
                        return HiroLiveGlanceClock.stateAt(session, raw, context, time);
                    },
                    (raw, time) -> {
                        // This fixture field holds the string returned by the exact stock formatter in wi1.a0.
                        live.g.values[1] = String.format("%.0f", live.g.d);
                        e34 bridge = new e34();
                        bridge.context = context;
                        bridge.size = new bu2(110, 160);
                        assertTrue(HiroLiveWeatherCard.show(l66.d((db7)raw), new u66(), new sya(), bridge, time));
                        labels.add(bridge.spoken);
                        bitmaps.add(bridge.bitmap);
                    });
            assertArrayEquals(new int[]{1, 2, 2, 3}, calls);
            assertTrue(labels.get(0), labels.get(0).contains("湿度 78%"));
            assertTrue(labels.get(1), labels.get(1).contains("湿度 ٧٨%"));
            assertEquals(labels.get(0), labels.get(2));
            assertFalse(bitmaps.get(0).sameAs(bitmaps.get(1)));
            assertTrue(bitmaps.get(0).sameAs(bitmaps.get(2)));
        } finally {
            java.util.Locale.setDefault(java.util.Locale.Category.FORMAT, original);
        }
    }

    static b10 area(String jis) {
        b10 city=new b10();city.a="current";city.b=jis;city.c="府中市";return city;
    }

    static void sunset(android.content.Context ctx,b10 city,long now,int hour,int minute) {
        java.time.LocalDateTime time=java.time.LocalDateTime.ofInstant(Instant.ofEpochMilli(now), HiroSunset.JAPAN);
        gq3 day=new gq3();day.a=new y76();day.a.a=time.toLocalDate();day.b=new i86();day.b.a=time;
        day.r=new q96();day.r.a=java.time.LocalTime.of(hour,minute);
        mr3 forecast=new mr3();forecast.c=List.of(day);
        HiroSunset.captureAt(ctx,city,forecast,time);
    }

    @Test public void unusedWidgetsAndModesKeepTheOriginalPreferencesReference() {
        xy live=new xy(new t66()), other=new xy(new z75(){});
        ja7 state=SunsetBridgeTest.state();
        db7 source=prefs(state);
        assertSame(source,HiroLiveGlanceClock.stateAt(other,source,RuntimeEnvironment.getApplication(),OBS));
        assertSame(null,HiroLiveGlanceClock.stateAt(live,null,RuntimeEnvironment.getApplication(),OBS));
        assertSame("other",HiroLiveGlanceClock.stateAt(live,"other",RuntimeEnvironment.getApplication(),OBS));
        state.d=h66.c;
        assertSame(source,HiroLiveGlanceClock.stateAt(live,source,RuntimeEnvironment.getApplication(),OBS));
        state.d=h66.b; state.g.a=OBS-Math.floorMod(OBS,60_000);
        Object copy=HiroLiveGlanceClock.stateAt(live,source,RuntimeEnvironment.getApplication(),OBS);
        assertTrue(copy instanceof db7 && ((db7)copy).frozen);
        assertNotSame(source,copy);
        assertEquals(copy,HiroLiveGlanceClock.stateAt(live,source,RuntimeEnvironment.getApplication(),OBS+1));
        assertSame(state,l66.d((db7)copy));
        assertFalse(source.equals(copy));
    }
}

// Reproduce the concrete preference identity and map value equality observed in the target DEX.
class xy { final z75 e; xy(z75 widget){e=widget;} }
abstract class z75 {}
class t66 extends z75 {}
record sh8(String name) {}
class db7 {
    final LinkedHashMap<?,?> data;
    final boolean frozen;
    db7(LinkedHashMap<?,?> data,boolean frozen){this.data=data;this.frozen=frozen;}
    Map<?,?> a(){return Collections.unmodifiableMap(data);}
    public boolean equals(Object o){return o instanceof db7&&data.equals(((db7)o).data);}
    public int hashCode(){return data.hashCode();}
}
abstract class l66 {
    static final sh8 WEATHER=new sh8("weather-test");
    static ja7 d(db7 data){return (ja7)data.a().get(WEATHER);}
}
