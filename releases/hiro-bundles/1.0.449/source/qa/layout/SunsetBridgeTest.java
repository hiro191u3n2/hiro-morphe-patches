import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RemoteViews;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.widget.ImageView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

/** Runs the actual extension bridge, with inspectable copies of the app's obfuscated interfaces. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},qualifiers="ja-rJP-w411dp-h891dp-xxhdpi",application=Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SunsetBridgeTest {
    private static e34 composer(float w,float h,boolean night){
        Context app=RuntimeEnvironment.getApplication();
        Configuration cfg=new Configuration(app.getResources().getConfiguration());
        cfg.uiMode=(cfg.uiMode&~Configuration.UI_MODE_NIGHT_MASK)|(night?Configuration.UI_MODE_NIGHT_YES:Configuration.UI_MODE_NIGHT_NO);
        e34 c=new e34();c.size=new bu2(w,h);c.context=app.createConfigurationContext(cfg);return c;
    }
    static ja7 state(){
        ja7 v=new ja7();v.a="current";v.b="天気市";v.c="00101";v.d=h66.b;v.e=u0d.e;v.i="晴れ";
        v.g=new vh();v.g.a=System.currentTimeMillis()-60_000;v.g.g=180;v.j=Instant.parse("2023-01-01T05:00:00Z").toEpochMilli();
        v.g.values=new String[]{"-12.4","70","1.1","0.0","1016.7","7"};v.g.units=new String[]{"℃","%","m/s","mm","hPa","分"};return v;
    }
    private static boolean nightNow(){
        int hour=java.time.ZonedDateTime.now(java.time.ZoneId.of("Asia/Tokyo")).getHour();
        return hour<6 || hour>=18;
    }
    @Test public void bridgeForwardsOriginalLiveValuesActionAndGlanceBackground(){
        ja7 s=state();e34 c=composer(110,160,true);u66 colors=new u66();sya action=new sya();
        assertTrue(HiroLiveWeatherCard.show(s,colors,action,c));assertEquals(1,c.emits);assertNotNull(c.bitmap);
        assertSame(action,c.modifier.click);assertEquals(colors.c.a(c.context),c.modifier.bg.a(c.context));assertTrue(c.modifier.fill);
        assertEquals(List.of(h66.b,h66.c,h66.d,h66.e,h66.g),c.reads);
        for(String expected:new String[]{"現在地","天気市","現在","晴れ","気温 -12.4℃","湿度 70%","風速 1.1m/s","雨量 0.0mm","日の入り データなし"})
            assertTrue(c.spoken+" missing "+expected,c.spoken.contains(expected));
        assertFalse(c.spoken.contains("気圧"));assertFalse(c.spoken.contains("hPa"));assertFalse(c.spoken.contains("日照"));assertEquals(nightNow(),yoc.isNight);
        s.a="registered";s.j=Instant.parse("2023-01-01T12:00:00Z").toEpochMilli();s.b="別の場所";s.g.values[0]="21.3";
        e34 enlarged=composer(180,250,false);assertTrue(HiroLiveWeatherCard.show(s,colors,action,enlarged));
        assertEquals(nightNow(),yoc.isNight);assertFalse(enlarged.spoken.contains("現在地"));assertTrue(enlarged.spoken.contains("別の場所"));
        assertTrue(enlarged.spoken.contains("21.3"));assertTrue(enlarged.spoken.contains("日照"));assertSame(action,enlarged.modifier.click);
    }
    private static mr3 forecast(java.time.LocalTime sunset) {
        gq3 day=new gq3();
        day.a=new y76();
        day.a.a=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Tokyo"));
        day.b=new i86();
        day.b.a=java.time.LocalDateTime.now(java.time.ZoneId.of("Asia/Tokyo"));
        day.r=new q96();
        day.r.a=sunset;
        mr3 result=new mr3();
        result.c=List.of(day);
        return result;
    }
    private static b10 areaFor(ja7 state,String jis) {
        b10 area=new b10();
        area.a=state.a;
        area.b=jis;
        area.c=state.b;
        return area;
    }
    @Test public void capturedForecastActuallyChangesPixelsAndScreenReaderTime() {
        ja7 s=state();
        e34 original=composer(110,160,true);
        sya open=new sya();
        u66 colors=new u66();
        assertTrue(HiroLiveWeatherCard.show(s,colors,open,original));
        assertTrue(original.spoken.contains("日の入り データなし"));
        b10 city=areaFor(s,s.c);
        HiroSunset.select(original.context,city);
        HiroSunset.capture(original.context,city,forecast(java.time.LocalTime.of(18,9)));
        e34 updated=composer(110,160,true);
        assertTrue(HiroLiveWeatherCard.show(s,colors,open,updated));
        assertTrue(updated.spoken,updated.spoken.contains("日の入り 18:09"));
        assertFalse(updated.spoken.contains("hPa"));
        assertSame(open,updated.modifier.click);
        assertFalse(original.bitmap.sameAs(updated.bitmap));
        s.g.values[4]="990.1";
        e34 pressureChanged=composer(110,160,true);
        assertTrue(HiroLiveWeatherCard.show(s,colors,open,pressureChanged));
        assertTrue("stock pressure value leaked",updated.bitmap.sameAs(pressureChanged.bitmap));
        assertEquals(updated.spoken,pressureChanged.spoken);
        HiroSunset.capture(original.context,city,forecast(java.time.LocalTime.of(18,39)));
        e34 next=composer(110,160,true);
        assertTrue(HiroLiveWeatherCard.show(s,colors,open,next));
        assertTrue(next.spoken,next.spoken.contains("日の入り 18:39"));
        assertFalse(next.bitmap.sameAs(updated.bitmap));
        e34 compact=composer(110,40,true);
        assertTrue(HiroLiveWeatherCard.show(s,colors,open,compact));
        assertFalse(compact.spoken.contains("日の入り"));
    }
    static void readable(Bitmap fg,int bg){
        int high=0,low=0,total=0,w=fg.getWidth(),h=fg.getHeight();
        for(int y=h/3;y<h*3/5;y++)for(int x=0;x<w;x++){
            int color=fg.getPixel(x,y);
            if(Color.alpha(color)<250)continue;
            double separation=Math.abs(Color.luminance(color)-Color.luminance(bg));total++;
            if(separation>0.7)high++;else if(separation<0.2)low++;
        }
        assertTrue("foreground lost against background",total>10&&high>total*0.90&&low<total*0.05);
    }
    @Test public void cachedFollowThemeImageAndOriginalAlphaStayPairedUntilRefresh(){
        for(boolean initialNight:new boolean[]{false,true}){
            ja7 s=state();u66 colors=new u66();e34 initial=composer(110,160,initialNight);
            e34 switched=composer(110,160,!initialNight);
            assertTrue(HiroLiveWeatherCard.show(s,colors,new sya(),initial));
            long captured=colors.c.a(initial.context),newTheme=colors.c.a(switched.context);
            assertNotEquals("test fixture must change with theme",captured,newTheme);
            assertEquals("resolved color keeps its alpha",captured,initial.modifier.bg.a(switched.context));
            int bg=Color.toArgb(captured),root=View.generateViewId();
            assertEquals(0xbb,Color.alpha(bg));
            RemoteViews cached=new RemoteViews(initial.context.getPackageName(),0x7f0c01c0,root);
            cached.setInt(root,"setBackgroundColor",Color.toArgb(initial.modifier.bg.a(initial.context)));
            cached.setImageViewBitmap(root,initial.bitmap);
            FrameLayout home=new FrameLayout(initial.context);
            ImageView applied=(ImageView)cached.apply(initial.context,home);
            cached.reapply(switched.context,applied);
            int shown=((ColorDrawable)applied.getBackground()).getColor();
            assertEquals(bg,shown);readable(((BitmapDrawable)applied.getDrawable()).getBitmap(),shown);
            assertTrue(HiroLiveWeatherCard.show(s,colors,new sya(),switched));
            assertEquals(newTheme,switched.modifier.bg.a(initial.context));
            readable(switched.bitmap,Color.toArgb(switched.modifier.bg.a(initial.context)));
        }
    }
    @Test public void fixedDayAndNightRetainTheirOriginalBackground(){
        for(u0d appearance:new u0d[]{u0d.c,u0d.d}){
            ja7 s=state();s.e=appearance;u66 palette=new u66();e34 c=composer(110,160,appearance==u0d.d);
            int argb=appearance==u0d.c?0xee121212:0xeeffffff;
            palette.c=new di3(Color.pack(argb));assertTrue(HiroLiveWeatherCard.show(s,palette,new sya(),c));
            assertSame(palette.c,c.modifier.bg);readable(c.bitmap,argb);
        }
    }
    @Test public void missingNonTemperatureOrInvalidSizeContinuesTheOriginal(){
        ja7 s=state();u66 colors=new u66();sya action=new sya();
        for(float[] bad:new float[][]{{0,100},{110,-1},{Float.NaN,40},{Float.POSITIVE_INFINITY,90}}){
            e34 c=composer(bad[0],bad[1],true);assertFalse(HiroLiveWeatherCard.show(s,colors,action,c));assertEquals(0,c.emits);
        }
        e34 c=composer(110,160,false);
        for(h66 primary : new h66[]{h66.c,h66.d,h66.e,h66.f,h66.g}) {
            s.d=primary;
            assertFalse(HiroLiveWeatherCard.show(s,colors,action,c));
            assertEquals(0,c.emits);
            assertTrue(c.reads.isEmpty());
        }
        s.d=h66.b;s.g=null;assertFalse(HiroLiveWeatherCard.show(s,colors,action,c));assertEquals(0,c.emits);
    }
    @Test public void emptyReadingAndCompactWidgetHaveUsefulSpokenTemperature(){
        ja7 s=state();s.a=null;s.b=null;s.i=null;s.g.a=0;s.g.values[0]="---";
        e34 c=composer(110,40,false);assertTrue(HiroLiveWeatherCard.show(s,new u66(),new sya(),c));
        assertTrue(c.spoken.contains("観測時刻不明"));assertTrue(c.spoken.contains("気温 データなし"));assertFalse(c.spoken.contains("湿度"));
    }
}
class ja7 {String a,b,c,i;h66 d;u0d e;vh g;int h;long j;}
class sh {}
class vh {static final vh i=new vh();long a;Float c,d,e,f;Integer g,h;String[] values,units;}
enum h66 {b,c,d,e,f,g}
enum u0d {c,d,e}
interface tg1 { long a(Context context); }
class di3 implements tg1 {
    final long color;
    di3(long value){color=value;}
    public long a(Context ignored){return color;}
}
class k92 implements tg1 {
    long a=Color.pack(0xbbffffff), b=Color.pack(0xbb101010);
    public long a(Context ctx){
        boolean night=(ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        return night?b:a;
    }
}
class u66 {tg1 c=new k92();}
interface o7 {}
class sya implements o7 {}
class oo8 {}
class nx2 extends oo8 {}
class sf4 {static nx2 a=new nx2();}
class wn1 {static nx2 b=new nx2();}
class bu2 {long a;bu2(float w,float h){a=((long)Float.floatToRawIntBits(w)<<32)|(Float.floatToRawIntBits(h)&0xffffffffL);}static float b(long z){return Float.intBitsToFloat((int)(z>>32));}static float a(long z){return Float.intBitsToFloat((int)z);}}
class e34 {
    bu2 size;Context context;Bitmap bitmap;String spoken;Mod modifier;int emits;List<h66> reads=new ArrayList<>();
    Object j(oo8 key){if(key==sf4.a)return size;if(key==wn1.b)return context;throw new AssertionError("unrecognized composition local");}
}
class h38 {Object a,b;}
class wi1 {static h38 a0(vh s,h66 metric,e34 c){c.reads.add(metric);h38 p=new h38();p.a=s.values[metric.ordinal()];p.b=s.units[metric.ordinal()];return p;}}
class g86 {}
class i86 {static g86 Companion=new g86();LocalDateTime a;}
class z72 {static i86 c(g86 companion,long date){i86 time=new i86();time.a=LocalDateTime.ofInstant(Instant.ofEpochMilli(date),ZoneOffset.UTC);return time;}}
class yoc {static boolean isNight;static int d(int code,boolean night,boolean flat){isNight=night;return night?0x7f080368:0x7f08034f;}}
interface nf4 {nf4 d(nf4 other);}
interface mf4 extends nf4 {}
abstract class lf4 implements nf4 {static lf4 a=new Mod();}
abstract class ky implements mf4 {static ky a=new ky(){public nf4 d(nf4 v){return v;}};}
class Mod extends lf4 {
    tg1 bg;o7 click;boolean fill;
    public nf4 d(nf4 other){return this;}
}
class li6 {static nf4 z(nf4 modifier){Mod out=new Mod();out.fill=true;return out;}}
class mu1 {static nf4 q(nf4 modifier,tg1 background){((Mod)modifier).bg=background;return modifier;}}
class ju6 {static nf4 x(nf4 modifier,o7 clickAction){((Mod)modifier).click=clickAction;return modifier;}}
interface ix4 {}
class gq0 implements ix4 {final Bitmap bitmap;gq0(Bitmap b){bitmap=b;}}
class mg1 {}
class pm1 {
    static nf4 t(nf4 modifier){return modifier;}
    static void f(ix4 image,String description,nf4 modifier,int scale,mg1 filter,e34 composer,int changed,int defaults){
        composer.bitmap=((gq0)image).bitmap;composer.spoken=description;composer.modifier=(Mod)modifier;composer.emits++;
    }
}

class b10 {String a,b,c;}
class mr3 {List<gq3> c;}
class gq3 {y76 a;i86 b;q96 r;}
class y76 {java.time.LocalDate a;}
class q96 {java.time.LocalTime a;}
