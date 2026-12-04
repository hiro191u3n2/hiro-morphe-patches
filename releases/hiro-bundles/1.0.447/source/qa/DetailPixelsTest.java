import android.app.Application;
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
@Config(sdk={36,37},qualifiers="ja-rJP-w411dp-h891dp-xxhdpi",application=Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DetailPixelsTest {
    private static final int MOON=0x7f080368,SUN=0x7f08034f;
    private static final String[] TYPICAL={"6.3","78","1.4","0.0","16:27","7"};
    private static final String[] UNITS={"℃","%","m/s","mm","","分"};
    private static final int ALL=1|2|4|8|16|128|256|512|1024;
    private static final int[][] SIZES={{30,30},{62,54},{64,56},{74,74},{110,40},{135,60},
            {78,78},{78,84},{78,90},{90,120},{110,160},{140,185},{140,186},
            {160,200},{184,160},{240,300},{170,62},{180,90},{210,90},{320,135}};
    private static final String TIME="6:10 現在";

    static final class Card {
        final int w,h;
        String area="天気市",time=TIME;
        boolean current=true,dark=true;
        int weather=MOON;
        Integer direction=180;
        String[] values=TYPICAL;
        Card(int w,int h){this.w=w;this.h=h;}
        Bitmap real(boolean old){
            Context c=RuntimeEnvironment.getApplication();
            return old?qa.baseline.WeatherCard.render(c,w,h,area,current,time,weather,values,UNITS,direction,dark):
                    WeatherCard.render(c,w,h,area,current,time,weather,values,UNITS,direction,dark);
        }
        Bitmap masked(boolean old,int hide){
            Context c=RuntimeEnvironment.getApplication();
            qa.layers.old.WeatherCard.hidden=hide;
            qa.layers.latest.WeatherCard.hidden=hide;
            return old?qa.layers.old.WeatherCard.render(c,w,h,area,current,time,weather,values,UNITS,direction,dark):
                    qa.layers.latest.WeatherCard.render(c,w,h,area,current,time,weather,values,UNITS,direction,dark);
        }
    }
    private static int[] pixels(Bitmap b){
        int w=b.getWidth(),h=b.getHeight();
        int[] px=new int[w*h];
        b.getPixels(px,0,w,0,0,w,h);
        return px;
    }
    private static Rect compare(Bitmap ref,Bitmap actual,boolean threshold){
        assertEquals(ref.getWidth(),actual.getWidth());assertEquals(ref.getHeight(),actual.getHeight());
        int[] a=pixels(ref),b=pixels(actual);int w=ref.getWidth();
        Rect r=new Rect();
        for(int i=0;i<a.length;i++)if(a[i]!=b[i]&&(!threshold||Color.alpha(b[i])>=48))
            r.union(i%w,i/w,i%w+1,i/w+1);
        return r;
    }
    private static String where(Card c){return c.w+"x"+c.h+" "+c.time;}
    private static Rect layer(Card c,boolean old,int bit,Bitmap all){
        Bitmap hidden=c.masked(old,bit);
        Rect r=compare(hidden,all,true);
        hidden.recycle();
        return r;
    }
    private static void freeze(Card c){
        Bitmap old=c.real(true),now=c.real(false);
        for(boolean prior:new boolean[]{true,false}){
            Bitmap passthrough=c.masked(prior,0);
            assertTrue("unmasked native probe must reproduce production "+where(c),
                    (prior?old:now).sameAs(passthrough));
            passthrough.recycle();
        }
        Bitmap p=c.masked(true,ALL),q=c.masked(false,ALL);
        assertTrue("unrequested element changed "+where(c)+" "+compare(p,q,false),p.sameAs(q));
        // Inspect the complete production bitmap as well. Changed details cannot overwrite
        // a single existing nontransparent pixel in the city, weather, hero, metric values,
        // units, divider or fifth sunshine measurement.
        int[] prot=pixels(q),fresh=pixels(now),before=pixels(old);
        for(int i=0;i<prot.length;i++)if(Color.alpha(prot[i])!=0&&prot[i]!=fresh[i]){
            if(prot[i]!=before[i]&&before[i]==fresh[i])continue;
            fail("protected ink occluded at "+i%q.getWidth()+","+i/q.getWidth()+" in "+where(c));
        }
        assertEquals(old.getDensity(),now.getDensity());
        assertTrue(now.getAllocationByteCount()<=384000);
        old.recycle();now.recycle();p.recycle();q.recycle();
    }

    @Test public void exactlyTheRequestedLayersCanChange(){
        for(int[] size:SIZES)for(int i=0;i<4;i++){
            Card c=new Card(size[0],size[1]);
            c.current=i%2==0;c.dark=i<2;c.weather=i==2?0:i%2==0?MOON:SUN;
            c.area=new String[]{"天気市","神奈川県横浜市青葉区美しが丘","São Paulo",null}[i];
            c.time=new String[]{TIME,"23:59 現在","--:-- 現在","0:00 現在"}[i];
            c.direction=i==3?null:90*i;
            c.values=TYPICAL.clone();c.values[0]=new String[]{"6.3","-12.4","---","38.9"}[i];
            if(i==2){c.values[2]="0.0";c.values[4]=null;}
            freeze(c);
        }
    }

    @Test public void nativeInkGrowsInTheStandardPortrait(){
        for(int[] size:new int[][]{{110,160},{160,200},{184,160},{180,90}}){
            Card c=new Card(size[0],size[1]);
            int[] oldH=new int[9],newH=new int[9];
            for(boolean old:new boolean[]{true,false}){
                Bitmap full=c.real(old);
                int[] heights=old?oldH:newH;
                heights[0]=layer(c,old,1,full).height();
                for(int m=1;m<=4;m++){
                    heights[m]=layer(c,old,1<<m,full).height();
                    heights[m+4]=layer(c,old,1<<(6+m),full).height();
                }
                full.recycle();
            }
            System.out.println("API "+Build.VERSION.SDK_INT+" "+where(c)+" [time, 4 icons, 4 labels] "+
                    Arrays.toString(oldH)+" → "+Arrays.toString(newH));
            for(int i=0;i<9;i++){
                assertTrue("visible "+where(c)+" component "+i,oldH[i]>0&&newH[i]>0);
                if(c.w==110||c.w==180)assertTrue("insufficient enlargement "+where(c)+" component "+i+
                        " "+oldH[i]+"→"+newH[i],newH[i]>=oldH[i]+2);
            }
        }
    }

    @Test public void metricLabelsClearTheirOwnIconsNumeralsAndOtherRows(){
        java.util.List<String> overlaps=new java.util.ArrayList<>();
        for(int[] size:SIZES){
            int w=size[0],h=size[1];
            if(WeatherCard.visibleMetrics(w,h)==0)continue;
            Card c=new Card(w,h);Bitmap full=c.real(false);Rect[] headers=new Rect[4],digits=new Rect[4];
            for(int m=1;m<=4;m++){
                Rect icon=layer(c,false,1<<m,full),label=layer(c,false,1<<(6+m),full);
                assertFalse("icon invisible "+where(c)+" "+m,icon.isEmpty());
                assertFalse("label invisible "+where(c)+" "+m,label.isEmpty());
                assertTrue("label meets icon "+where(c)+" "+m+": "+icon+" "+label,icon.right<=label.left);
                headers[m-1]=new Rect(icon);headers[m-1].union(label);
                Rect combined=headers[m-1];
                assertTrue("clipped "+where(c)+" "+m+" "+combined,combined.left>0&&combined.top>0
                        &&combined.right<full.getWidth()&&combined.bottom<full.getHeight());
                boolean wide=w>=170&&h>=62&&w>=h*1.62f;
                float px=(float)full.getWidth()/w;
                // Headings may use the free gutter or outer padding. The other column,
                // dividing line, number row and the launcher's outer margin are protected.
                assertTrue("crosses divider or outer margin "+where(c)+" "+m+" "+combined,
                        combined.left>=Math.floor(((wide?w*.47f:0)+1)*px)-1
                        &&combined.right<=Math.ceil((w-2)*px)+1);
                int groups=(1<<m)|(1<<(6+m)),numerals=1<<(12+m);
                Bitmap neither=c.masked(false,groups|numerals);
                Bitmap numOnly=c.masked(false,groups),headOnly=c.masked(false,numerals);
                Rect digit=compare(neither,numOnly,true);digits[m-1]=digit;
                assertFalse("digits not visible "+where(c)+" "+m,digit.isEmpty());
                Rect trueHeader=compare(neither,headOnly,true);
                if(trueHeader.bottom>digit.top){
                    int touched=0;
                    int[] bg=pixels(neither),heads=pixels(headOnly),numbers=pixels(numOnly);
                    for(int p=0;p<bg.length;p++)if(bg[p]!=heads[p]&&bg[p]!=numbers[p]
                            &&Color.alpha(heads[p])>=48&&Color.alpha(numbers[p])>=48)touched++;
                    String msg=where(c)+" metric "+m+" "+trueHeader+" / "+digit+" ink overlap pixels="+touched;
                    if(touched>0)overlaps.add(msg);
                    else System.out.println("Independent contours "+msg);
                }
                neither.recycle();numOnly.recycle();headOnly.recycle();
            }
            assertTrue(headers[0].right<headers[1].left&&headers[2].right<headers[3].left);
            assertTrue(headers[0].bottom<headers[2].top&&headers[1].bottom<headers[3].top);
            for(int j=0;j<2;j++)if(digits[j].bottom>headers[2+j].top)
                overlaps.add("previous row meets next "+where(c)+" "+(j+1)+": "+digits[j]+" / "+headers[2+j]);
            full.recycle();
        }
        assertTrue("metric overlaps "+overlaps,overlaps.isEmpty());
    }

    @Test public void timeRetainsHourMinuteAndJapaneseSuffix(){
        for(int[] size:SIZES) {
            Card c=new Card(size[0],size[1]);c.area="つくばみらい市";
            for(String[] pair:new String[][]{{"16:10 現在","06:10 現在"},{"16:10 現在","16:18 現在"},
                    {"23:59 現在","23:59 現町"},{"--:-- 現在","--:-- 現町"}}){
                c.time=pair[0];Bitmap previous=c.real(true),actual=c.real(false);
                c.time=pair[1];Bitmap previousChanged=c.real(true),changed=c.real(false);
                Rect was=compare(previous,previousChanged,false),now=compare(actual,changed,false);
                if(!was.isEmpty())assertFalse("lost time glyph "+where(c)+" "+Arrays.toString(pair),now.isEmpty());
                if(!now.isEmpty())assertTrue("timestamp edge clipping "+where(c),now.left>0&&now.top>0&&
                        now.right<actual.getWidth()&&now.bottom<actual.getHeight());
                previous.recycle();actual.recycle();previousChanged.recycle();changed.recycle();
            }
        }
    }

    @Test public void allFourLabelsKeepTheirFinalJapaneseCharacter() throws Exception{
        // Substitute one equal-advance character in a temporary probe. Production strings
        // and production class are untouched. A cropped last character would cease to react.
        java.lang.reflect.Field field=qa.layers.latest.WeatherCard.class.getDeclaredField("LABELS");
        field.setAccessible(true);
        String[] labels=(String[])field.get(null);
        for(int[] size:SIZES){
            if(WeatherCard.visibleMetrics(size[0],size[1])==0)continue;
            Card c=new Card(size[0],size[1]);Bitmap original=c.real(false);
            for(int m=1;m<=4;m++){
                String saved=labels[m];
                try{
                    labels[m]=saved.substring(0,saved.length()-1)+"町";
                    Bitmap changed=c.masked(false,0);
                    Rect delta=compare(original,changed,true);
                    assertFalse("missing final label character "+where(c)+" "+saved,delta.isEmpty());
                    Rect total=layer(c,false,1<<(6+m),changed);
                    assertTrue("final glyph cropped "+where(c)+" "+saved+" "+total+" "+delta,
                            delta.right>=total.right-2&&delta.width()>=2&&delta.height()>=3);
                    changed.recycle();
                }finally{labels[m]=saved;}
            }
            original.recycle();
        }
    }

    @Test public void privatePreviewUsesTheProductionAndroidBitmap() throws Exception{
        Card c=new Card(110,160);
        c.area=System.getenv().getOrDefault("DETAIL_QA_AREA","天気市");
        Bitmap fg=c.real(false);
        assertTrue("standard timestamp is live",!layer(c,false,1,fg).isEmpty());
        String filename=System.getenv("DETAIL_QA_PREVIEW");
        if(filename!=null&&Build.VERSION.SDK_INT==37){
            Bitmap out=Bitmap.createBitmap(fg.getWidth(),fg.getHeight(),Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(out);canvas.drawColor(Color.BLACK);canvas.drawBitmap(fg,0,0,null);
            try(FileOutputStream file=new FileOutputStream(filename)){assertTrue(out.compress(Bitmap.CompressFormat.PNG,100,file));}
            out.recycle();
        }
        fg.recycle();
    }
}
