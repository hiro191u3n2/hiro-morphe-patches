import android.app.Application;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.os.Parcel;
import android.util.SizeF;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RemoteViews;

import app.hiro.yahooweather.card.WeatherCard;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.*;

/** Paints using Android native graphics and the Yahoo APK's actual weather icons. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},qualifiers="ja-rJP-w411dp-h891dp-xxhdpi",application=Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WidgetPlatformTest {
    static final String[] SAMPLE = {"7.4","70","1.1","0.0","1016.7","7"};
    static final String[] UNITS = {"℃","%","m/s","mm","hPa","分"};
    static final int NIGHT = 0x7f080368, DAY = 0x7f08034f;
    static final String AREA = "天気市", TIME = "6:25 現在";
    static final int[] NOMINAL = {110,160};

    static Context device(int dpi,float fontScale){
        Context app=RuntimeEnvironment.getApplication();
        Configuration cfg=new Configuration(app.getResources().getConfiguration());
        cfg.setLocale(java.util.Locale.JAPAN);cfg.densityDpi=dpi;cfg.fontScale=fontScale;
        return app.createConfigurationContext(cfg);
    }
    static Bitmap render(Context c,int w,int h,String[] values){
        return WeatherCard.render(c,w,h,AREA,true,TIME,NIGHT,values,UNITS,8,true);
    }
    static Rect diff(Bitmap a,Bitmap b){
        assertEquals(a.getWidth(),b.getWidth());assertEquals(a.getHeight(),b.getHeight());
        int w=a.getWidth(),h=a.getHeight();
        int[] ap=new int[w*h],bp=new int[w*h];a.getPixels(ap,0,w,0,0,w,h);b.getPixels(bp,0,w,0,0,w,h);
        Rect d=new Rect(w,h,0,0);
        for(int i=0;i<ap.length;i++)if(ap[i]!=bp[i]){
            int x=i%w,y=i/w;d.left=Math.min(d.left,x);d.top=Math.min(d.top,y);
            d.right=Math.max(d.right,x+1);d.bottom=Math.max(d.bottom,y+1);
        }
        return d;
    }
    static String[] changed(int field,String value){String[] v=SAMPLE.clone();v[field]=value;return v;}
    static Rect expectChange(Bitmap a,Bitmap b,String reason){
        Rect bounds=diff(a,b);
        assertFalse(reason+" no visible difference",bounds.isEmpty());
        assertTrue(reason+" cropped at page edge: "+bounds,bounds.left>0&&bounds.top>0&&bounds.right<a.getWidth()&&bounds.bottom<a.getHeight());
        return bounds;
    }

    @Test public void readsEveryLiveFieldInItsOwnRegionIncludingPressureDecimal(){
        for(int[] size:new int[][]{NOMINAL,{160,200},{184,160}}){
            Context c=device(420,1.0f);int w=size[0],h=size[1];
            Bitmap base=render(c,w,h,SAMPLE);
            String[] altered={"8.3","87","2.5","3.5","1037.8"};
            Rect[] areas=new Rect[altered.length];
            for(int i=0;i<altered.length;i++)areas[i]=expectChange(base,render(c,w,h,changed(i,altered[i])),"field "+i+" at "+w+"x"+h);
            assertTrue("hero precedes details",areas[0].bottom<=Math.min(areas[1].top,areas[2].top));
            assertTrue("temperature prominence "+Arrays.toString(areas),areas[0].height()>=2*Math.max(areas[1].height(),areas[2].height()));
            assertTrue("top row L/R",areas[1].right<areas[2].left);
            assertTrue("bottom row L/R",areas[3].right<areas[4].left);
            assertTrue("humidity above rain",areas[1].bottom<areas[3].top);
            assertTrue("wind above pressure",areas[2].bottom<areas[4].top);
            expectChange(base,render(c,w,h,changed(4,"1016.8")),"pressure fractional digit");
        }
    }
    @Test public void signedAndTwoDigitTemperaturesShowTheirSignAndLastDigit(){
        for(int[] size:new int[][]{NOMINAL,{145,100},{160,200},{220,110}}){
            Context c=device(420,1.35f);int w=size[0],h=size[1];
            for(String[] pair:new String[][]{{"-12.4","12.4"},{"-12.4","-12.5"},{"-1.0","1.0"},{"11.5","11.6"},{"40.0","40.9"},{"---","7.4"}})
                expectChange(render(c,w,h,changed(0,pair[0])),render(c,w,h,changed(0,pair[1])),Arrays.toString(pair)+" "+w+"x"+h);
        }
    }
    @Test public void refreshLocationTimeWeatherDirectionAndThemeAreLive(){
        Context c=device(420,1f);
        assertNotNull(c.getDrawable(NIGHT));assertNotNull(c.getDrawable(DAY));
        Bitmap base=render(c,110,160,SAMPLE);
        Rect city=expectChange(base,WeatherCard.render(c,110,160,"横浜市青葉区美しが丘",true,TIME,NIGHT,SAMPLE,UNITS,8,true),"city");
        Rect time=expectChange(base,WeatherCard.render(c,110,160,AREA,true,"15:48 現在",NIGHT,SAMPLE,UNITS,8,true),"observation time");
        Rect moon=expectChange(base,WeatherCard.render(c,110,160,AREA,true,TIME,DAY,SAMPLE,UNITS,8,true),"day/night weather");
        assertTrue("header city precedes weather",city.right<=moon.left);
        assertTrue("header time and weather each have separate space",time.right<=moon.left||time.top>=moon.bottom);
        expectChange(base,WeatherCard.render(c,110,160,AREA,false,TIME,NIGHT,SAMPLE,UNITS,8,true),"registered place/GPS");
        expectChange(base,WeatherCard.render(c,110,160,AREA,true,TIME,NIGHT,SAMPLE,UNITS,190,true),"wind direction");
        String[] units=UNITS.clone();units[4]="hPz";
        Rect pressureUnit=expectChange(base,WeatherCard.render(c,110,160,AREA,true,TIME,NIGHT,SAMPLE,units,8,true),"last letter of pressure unit");
        assertTrue("pressure unit at right",pressureUnit.left>base.getWidth()/2);
        Bitmap light=WeatherCard.render(c,110,160,AREA,true,TIME,NIGHT,SAMPLE,UNITS,8,false);
        assertTrue("theme foreground changes",diff(base,light).height()>base.getHeight()/2);
        for(String missing:new String[]{"---","",null}){
            String[] values=new String[6];Arrays.fill(values,missing);
            assertNotNull(WeatherCard.render(c,110,160,"",false,"",0,values,UNITS,null,true));
        }
    }
    @Test public void rasterBudgetAndStableSizeAcrossDensityAndRotation(){
        for(int dpi:new int[]{160,420,640}){
            Context c=device(dpi,1.55f);
            for(int[] size:new int[][]{NOMINAL,{180,90},{74,74},{240,300},{512,512},{110,160}}){
                Bitmap a=render(c,size[0],size[1],SAMPLE);
                assertNotNull(a);assertTrue(a.getWidth()>0&&a.getHeight()>0);
                assertTrue("allocated pixels="+(a.getWidth()*a.getHeight()),a.getAllocationByteCount()<=4*100_000);
                double requested=(double)size[0]/size[1];
                assertEquals(requested,(double)a.getWidth()/a.getHeight(),0.025);
            }
        }
        Context c=device(420,1f);
        Bitmap initial=render(c,110,160,SAMPLE);
        for(int i=0;i<5;i++){
            assertNotNull(render(c,180,90,changed(0,"15.8")));
            assertTrue(initial.sameAs(render(c,110,160,SAMPLE)));
        }
    }
    // Exercise Android's actual parcel/apply/reapply code with the target's Glance ImageView
    // layout. The click in this harness is a controlled PendingIntent; the release DEX audit
    // checks that the application path passes the original action.
    @Test public void glanceImageHostHandlesPortraitLandscapeReapplyAndClick() throws Exception {
        Context app=RuntimeEnvironment.getApplication();Context c=device(420,1);String pkg=app.getPackageName();
        int id=View.generateViewId();
        Map<SizeF,RemoteViews> choices=new LinkedHashMap<>();
        for(int[] size:new int[][]{NOMINAL,{180,90}}){
            RemoteViews rv=new RemoteViews(pkg,0x7f0c01c0,id);
            rv.setImageViewBitmap(id,render(c,size[0],size[1],SAMPLE));
            rv.setContentDescription(id,AREA+"。気温7.4度。"+size[0]);
            rv.setOnClickPendingIntent(id,PendingIntent.getBroadcast(app,12,new Intent("widget.qa.tap").setPackage(pkg),PendingIntent.FLAG_IMMUTABLE));
            choices.put(new SizeF(size[0],size[1]),rv);
        }
        Parcel p=Parcel.obtain();RemoteViews wire;
        try {new RemoteViews(choices).writeToParcel(p,0);p.setDataPosition(0);wire=RemoteViews.CREATOR.createFromParcel(p);} finally {p.recycle();}
        FrameLayout host=new FrameLayout(app);
        for(int[] size:new int[][]{NOMINAL,{180,90},NOMINAL}){
            SizeF dp=new SizeF(size[0],size[1]);
            View view=wire.apply(app,host,null,dp);assertTrue(view instanceof ImageView);
            assertEquals(AREA+"。気温7.4度。"+size[0],view.getContentDescription());
            assertNotNull(((ImageView)view).getDrawable());wire.reapply(app,view,null,dp,null);assertTrue(view.performClick());
        }
    }
    @Test public void compactMinimumAndLandscapeShowExpectedData(){
        Context c=device(420,1.15f);
        for(int[] size:new int[][]{{30,30},{110,40},{74,74}})
            assertEquals(0,WeatherCard.visibleMetrics(size[0],size[1]));
        for(int[] size:new int[][]{{180,90},{320,135},{110,160},{155,212}}){
            Bitmap original=render(c,size[0],size[1],SAMPLE);
            Rect pressure=expectChange(original,render(c,size[0],size[1],changed(4,"1016.8")),"landscape pressure decimal");
            String[] units=UNITS.clone();units[4]="hPz";
            Rect unit=expectChange(original,WeatherCard.render(c,size[0],size[1],AREA,true,TIME,NIGHT,SAMPLE,units,8,true),"landscape pressure unit");
            assertTrue("pressure suffix follows value: "+pressure+" "+unit,pressure.right<=unit.left);
            if(WeatherCard.visibleMetrics(size[0],size[1])==5)
                expectChange(original,render(c,size[0],size[1],changed(5,"4")),"sunshine duration");
        }
    }
    @Test public void saveReferenceForInspection() throws Exception {
        String out=System.getenv("WEATHER_QA_IMAGE");
        if(out==null||out.isEmpty()||Build.VERSION.SDK_INT!=37)return;
        try(FileOutputStream f=new FileOutputStream(new File(out))){
            Context c=device(480,1);
            String place=System.getenv().getOrDefault("WEATHER_QA_AREA",AREA);
            String observed=System.getenv().getOrDefault("WEATHER_QA_TIME",TIME);
            Bitmap card=WeatherCard.render(c,110,160,place,true,observed,NIGHT,SAMPLE,UNITS,8,true);
            Bitmap home=Bitmap.createBitmap(card.getWidth(),card.getHeight(),Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(home);canvas.drawColor(Color.BLACK);canvas.drawBitmap(card,0,0,null);
            assertTrue(home.compress(Bitmap.CompressFormat.PNG,100,f));
            System.out.println("Preview: "+card.getWidth()+"x"+card.getHeight()+" px for 110x160 dp; density="+c.getResources().getDisplayMetrics());
        }
    }
}
