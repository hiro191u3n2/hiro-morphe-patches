import android.app.Application;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Parcel;
import android.util.SizeF;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RemoteViews;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;

import app.hiro.yahooweather.card.WeatherCard;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.FileOutputStream;
import java.util.Arrays;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {36,37}, qualifiers = "ja-rJP-w411dp-h891dp-xxhdpi", application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SunsetPixelsTest {
    private static final String[] READINGS = {"6.3","78","1.4","0.0","16:27","7"};
    private static final String[] UNITS = {"℃","%","m/s","mm","","分"};
    private static final int MOON = 0x7f080368, SUN = 0x7f08034f;
    private static final int[][] SIZES = {{30,30},{110,40},{74,74},{78,78},{90,120},
        {110,160},{140,185},{140,186},{160,200},{184,160},{240,300},{180,90},{320,135}};

    private Bitmap render(boolean old, int w, int h, String[] values, String[] units,
            boolean dark, boolean current, String area, String observation, int icon) {
        Context c = RuntimeEnvironment.getApplication();
        if (old) return qa.baseline.WeatherCard.render(c,w,h,area,current,observation,icon,values,units,180,dark);
        return WeatherCard.render(c,w,h,area,current,observation,icon,values,units,180,dark);
    }

    private Bitmap render(boolean old, int w, int h, String[] values) {
        return render(old,w,h,values,UNITS,true,true,"天気市","6:25 現在",MOON);
    }

    private static Rect differences(Bitmap a, Bitmap b) {
        assertEquals(a.getWidth(), b.getWidth());
        assertEquals(a.getHeight(), b.getHeight());
        int w = a.getWidth(), h = a.getHeight();
        int[] before = new int[w*h], after = new int[w*h];
        a.getPixels(before,0,w,0,0,w,h);
        b.getPixels(after,0,w,0,0,w,h);
        Rect bounds = new Rect();
        for (int i = 0; i < before.length; i++) {
            if (before[i] != after[i]) bounds.union(i%w,i/w,i%w+1,i/w+1);
        }
        return bounds;
    }

    // Derive the protected edge from the released layout geometry. Include the line's
    // antialiased outer edge. In compact mode the entire bitmap is protected.
    private static void protectedPixels(Bitmap a, Bitmap b, int w, int h) {
        Rect changed = differences(a,b);
        int count = qa.baseline.WeatherCard.visibleMetrics(w,h);
        assertEquals(count,WeatherCard.visibleMetrics(w,h));
        if (count == 0) {
            assertTrue("compact " + w + "x" + h + ": " + changed,changed.isEmpty());
            return;
        }
        assertFalse("unchanged metrics at " + w + "x" + h,changed.isEmpty());
        if (w>=170 && h>=62 && w>=h*1.62f) {
            int protectedEdge = Math.round((w*0.47f+0.33f)*a.getWidth()/w);
            assertTrue("wide " + w + "x" + h + ": " + changed,changed.left>=protectedEdge);
        } else {
            float pad = Math.max(3f,Math.min(12f,Math.min(w,h)*0.055f));
            float cut = h-pad-(h-2*pad)*(count==5?0.415f:0.335f);
            int protectedEdge = Math.round((cut+0.33f)*a.getHeight()/h);
            assertTrue("portrait " + w + "x" + h + ": " + changed,changed.top>=protectedEdge);
        }
    }

    @Test public void previousTemperatureHeaderAndDividerArePixelIdentical() {
        String[] temperatures = {"6.3","-12.4","---","40.0"};
        String[] originalUnits = UNITS.clone();
        originalUnits[4] = "hPa";
        for (int[] size : SIZES) for (int i=0;i<temperatures.length;i++) {
            String[] after = READINGS.clone();
            after[0] = temperatures[i];
            String[] before = after.clone();
            before[4] = "1017.7";
            boolean dark = i%2==0, current = i<2;
            String area = current ? "天気市" : "東京都千代田区丸の内";
            String time = i==2 ? "--:-- 現在" : "16:25 現在";
            int icon = i==2 ? 0 : dark ? MOON : SUN;
            Bitmap a = render(true,size[0],size[1],before,originalUnits,dark,current,area,time,icon);
            Bitmap b = render(false,size[0],size[1],after,UNITS,dark,current,area,time,icon);
            protectedPixels(a,b,size[0],size[1]);
            assertEquals(a.getDensity(),b.getDensity());
            assertTrue(b.getAllocationByteCount()<=4*96000);
            a.recycle();
            b.recycle();
        }
    }

    private Rect glyphBounds(boolean old, int w, int h, int field, String replacement) {
        String[] changed = READINGS.clone();
        changed[field] = replacement;
        Bitmap a = render(old,w,h,READINGS), b = render(old,w,h,changed);
        Rect bounds = differences(a,b);
        assertFalse("invisible field " + field + " at " + w + "x" + h,bounds.isEmpty());
        assertTrue("edge clipping " + bounds,bounds.left>0 && bounds.top>0
                && bounds.right<a.getWidth() && bounds.bottom<a.getHeight());
        a.recycle();
        b.recycle();
        return bounds;
    }

    @Test public void fourEnlargedValuesOccupySeparateCellsAndKeepLastMinuteDigit() {
        for (int[] size : new int[][]{{110,160},{160,200},{184,160},{240,300},{180,90},{320,135},{90,120},{78,78}}) {
            int w=size[0], h=size[1];
            String[] replacements = {"8.8","88","8.8","8.8","22:58"};
            Rect[] after = new Rect[5];
            int[] oldHeight = new int[4], newHeight = new int[4];
            for (int m=1;m<=4;m++) {
                after[m] = glyphBounds(false,w,h,m,replacements[m]);
                oldHeight[m-1] = glyphBounds(true,w,h,m,replacements[m]).height();
                newHeight[m-1] = after[m].height();
                assertTrue("shrunken " + m + " at " + w + "x" + h,newHeight[m-1]>=oldHeight[m-1]);
                if (w==110 && h==160) assertTrue("not visibly enlarged " + m,newHeight[m-1]>=oldHeight[m-1]*1.22f);
            }
            assertTrue(after[1].right<after[2].left && after[3].right<after[4].left);
            assertTrue(after[1].bottom<after[3].top && after[2].bottom<after[4].top);
            Rect minute = glyphBounds(false,w,h,4,"16:28");
            assertTrue("minute units digit at right " + minute,minute.centerX()>after[4].centerX());
            if (w==110 || w==160 || w==180) {
                System.out.println("glyph delta " + w + "x" + h + " API " + Build.VERSION.SDK_INT
                        + " old=" + Arrays.toString(oldHeight) + " new=" + Arrays.toString(newHeight));
            }
        }
    }

    @Test public void missingSunsetAndSunshineDurationAreIndependent() {
        for (int[] size : new int[][]{{110,160},{160,200},{180,90},{320,135}}) {
            int w=size[0],h=size[1];
            String[] missing = READINGS.clone();
            missing[4] = null;
            Bitmap nullSunset = render(false,w,h,missing);
            for (String empty : new String[]{"","--:--"}) {
                missing[4] = empty;
                assertTrue("placeholder " + empty,nullSunset.sameAs(render(false,w,h,missing)));
            }
            assertFalse(nullSunset.sameAs(render(false,w,h,READINGS)));
            String[] duration = READINGS.clone();
            duration[5] = "27";
            Rect changed = differences(render(false,w,h,READINGS),render(false,w,h,duration));
            assertEquals(WeatherCard.visibleMetrics(w,h)==4,changed.isEmpty());
            if (!changed.isEmpty()) assertTrue(changed.top>glyphBounds(false,w,h,4,"16:28").bottom);
        }
    }

    @Test public void hostAppliesResizedRemoteViewsAndKeepsTapAction() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        int id=View.generateViewId();
        java.util.Map<SizeF,RemoteViews> variants=new java.util.LinkedHashMap<>();
        for (int[] size : new int[][]{{110,160},{180,90}}) {
            RemoteViews rv=new RemoteViews(c.getPackageName(),0x7f0c01c0,id);
            rv.setImageViewBitmap(id,render(false,size[0],size[1],READINGS));
            rv.setContentDescription(id,"日の入り 16:27 "+size[0]);
            Intent tap=new Intent("qa.weather.tap").setPackage(c.getPackageName());
            rv.setOnClickPendingIntent(id,PendingIntent.getBroadcast(c,2,tap,PendingIntent.FLAG_IMMUTABLE));
            variants.put(new SizeF(size[0],size[1]),rv);
        }
        Parcel parcel=Parcel.obtain();
        RemoteViews wire;
        try {
            new RemoteViews(variants).writeToParcel(parcel,0);
            parcel.setDataPosition(0);
            wire=RemoteViews.CREATOR.createFromParcel(parcel);
        } finally {
            parcel.recycle();
        }
        FrameLayout host=new FrameLayout(c);
        for (int[] size : new int[][]{{110,160},{180,90},{110,160}}) {
            SizeF dp=new SizeF(size[0],size[1]);
            View view=wire.apply(c,host,null,dp);
            assertTrue(view instanceof ImageView);
            assertNotNull(((ImageView)view).getDrawable());
            assertEquals("日の入り 16:27 "+size[0],view.getContentDescription());
            wire.reapply(c,view,null,dp,null);
            assertTrue(view.performClick());
        }
        emitOptionalNativeBitmap();
    }

    private void emitOptionalNativeBitmap() throws Exception {
        String preview = System.getenv("SUNSET_QA_PREVIEW");
        if (preview==null || Build.VERSION.SDK_INT!=37) return;
        String area = System.getenv().getOrDefault("SUNSET_QA_AREA","天気市");
        String time = System.getenv().getOrDefault("SUNSET_QA_TIME","6:25 現在");
        for (int[] size : new int[][]{{110,160},{160,200},{78,78},{180,90}}) {
            Bitmap fg = render(false,size[0],size[1],READINGS,UNITS,true,true,area,time,MOON);
            Bitmap out = Bitmap.createBitmap(fg.getWidth(),fg.getHeight(),Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            canvas.drawColor(Color.BLACK);
            canvas.drawBitmap(fg,0,0,null);
            try (FileOutputStream stream = new FileOutputStream(preview+"-"+size[0]+"x"+size[1]+".png")) {
                assertTrue(out.compress(Bitmap.CompressFormat.PNG,100,stream));
            }
        }
    }
}
