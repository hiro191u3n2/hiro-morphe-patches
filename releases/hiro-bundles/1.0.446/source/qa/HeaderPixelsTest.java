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
@Config(sdk={36,37}, qualifiers="ja-rJP-w411dp-h891dp-xxhdpi", application=Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HeaderPixelsTest {
    static final int MOON=0x7f080368, SUN=0x7f08034f;
    static final String[] DATA={"6.3","78","1.4","0.0","16:27","7"};
    static final String[] UNITS={"℃","%","m/s","mm","","分"};
    static final int[][] SIZES={{30,30},{62,54},{64,56},{74,74},{110,40},{135,60},{150,53},
        {78,78},{90,120},{110,160},{140,185},{140,186},{160,200},{184,160},
        {240,300},{170,62},{180,90},{210,90},{320,135}};
    static final String SHORT="天気市", TIME="6:10 現在";

    private static Bitmap render(boolean old,int w,int h,boolean current,String area,String time,
                                 int icon,boolean dark,String[] data) {
        Context context=RuntimeEnvironment.getApplication();
        return old ? qa.baseline.WeatherCard.render(context,w,h,area,current,time,icon,data,UNITS,180,dark)
                   : WeatherCard.render(context,w,h,area,current,time,icon,data,UNITS,180,dark);
    }
    private static int[] pixels(Bitmap b) {
        int w=b.getWidth(),h=b.getHeight();
        int[] px=new int[w*h];
        b.getPixels(px,0,w,0,0,w,h);
        return px;
    }
    private static Rect changes(Bitmap a,Bitmap b) {
        int[] p=pixels(a),q=pixels(b);
        assertEquals(a.getWidth(),b.getWidth());assertEquals(a.getHeight(),b.getHeight());
        int w=a.getWidth();
        Rect box=new Rect();
        for(int i=0;i<p.length;i++)if(p[i]!=q[i])box.union(i%w,i/w,i%w+1,i/w+1);
        return box;
    }
    // Derive the containing text rectangle from the PREVIOUS header geometry. The
    // location marker and weather icon are separately checked against their captured pixels.
    private static Rect textEnvelope(Bitmap a,int w,int h,int icon){
        float x,y,headerW,headerH;
        if(qa.baseline.WeatherCard.visibleMetrics(w,h)>0) {
            float pad=Math.max(3,Math.min(12,Math.min(w,h)*.055f));
            x=pad;y=pad;
            boolean wide=w>=170&&h>=62&&w>=h*1.62f;
            headerW=wide?w*.47f-2*pad:w-2*pad;
            headerH=wide?(h-2*pad)*.36f:Math.min((h-2*pad)*.225f,w*.235f);
        }else{
            float pad=Math.max(1.5f,Math.min(5,Math.min(w,h)*.065f));
            float innerW=w-2*pad,innerH=h-2*pad;
            x=pad;y=pad;
            if(w>=90&&w>=h*1.7f) {
                float heroW=innerW*.52f;
                x+=heroW;headerW=innerW-heroW;headerH=innerH;
                if(headerW<65)icon=0;
            }else if(h>=55) {
                headerW=innerW;headerH=Math.min(innerH*.37f,innerW*.40f);
            }else return new Rect();
        }
        float iconW=icon==0?0:Math.min(headerH*.93f,headerW*.215f);
        float textW=headerW-iconW-(iconW==0?0:headerW*.035f);
        float sx=(float)a.getWidth()/w,sy=(float)a.getHeight()/h;
        // The blank outer margin above the header also belongs to the header. Android
        // font hinting may push the top edge of CJK ink slightly above nominal padding.
        return new Rect((int)Math.floor(x*sx),1,
                (int)Math.ceil((x+textW)*sx),(int)Math.ceil((y+headerH)*sy)+1);
    }

    private static boolean near(int c,int target) {
        return Color.alpha(c)>=48 && Math.abs(Color.red(c)-Color.red(target))<=8
            && Math.abs(Color.green(c)-Color.green(target))<=8 && Math.abs(Color.blue(c)-Color.blue(target))<=8;
    }
    // Segregate the municipality (foreground) and timestamp (secondary) in the full original-
    // glyph render, independent of baselines or font fitting on different host footprints.
    private static Rect[] glyphs(Bitmap blank,Bitmap actual,boolean dark) {
        Rect title=new Rect(),time=new Rect();
        int fg=dark?0xfffafbfc:0xff18222a,secondary=dark?0xffc5c9ce:0xff49545e;
        int[] ref=pixels(blank),ink=pixels(actual);
        int w=actual.getWidth();
        for(int i=0;i<ink.length;i++){
            if(ink[i]==ref[i])continue;
            Rect r=near(ink[i],fg)?title:near(ink[i],secondary)?time:null;
            if(r!=null)r.union(i%w,i/w,i%w+1,i/w+1);
        }
        return new Rect[]{title,time};
    }

    @Test public void allOtherArtworkIsPixelIdenticalWithAndWithoutCityText(){
        String[] cities={SHORT,"東京都千代田区丸の内","海",""};
        String[] times={TIME,"23:59 現在","--:-- 現在","0:00 現在"};
        for(int[] size:SIZES)for(int i=0;i<cities.length;i++){
            int w=size[0],h=size[1],icon=i==2?0:i%2==0?MOON:SUN;
            boolean current=i%2==0,dark=i<2;
            String[] data=DATA.clone();data[0]=new String[]{"6.3","-12.4","---","38.9"}[i];
            Bitmap a=render(true,w,h,current," ","",icon,dark,data);
            Bitmap b=render(false,w,h,current," ","",icon,dark,data);
            assertTrue("frozen artwork "+w+"x"+h+" case "+i,a.sameAs(b));
            Bitmap aText=render(true,w,h,current,cities[i],times[i],icon,dark,data);
            Bitmap bText=render(false,w,h,current,cities[i],times[i],icon,dark,data);
            Rect allowed=textEnvelope(a,w,h,icon),diff=changes(aText,bText);
            assertTrue("changed pixels escaped header "+w+"x"+h+" "+allowed+" "+diff,
                    diff.isEmpty()||allowed.contains(diff));
            int[] artwork=pixels(b),withText=pixels(bText);
            for(int j=0;j<artwork.length;j++)if(Color.alpha(artwork[j])!=0&&artwork[j]!=withText[j])
                fail("existing ink occluded "+w+"x"+h+" case "+i+" at "+j%b.getWidth()+","+j/b.getWidth());
            assertEquals(aText.getDensity(),bText.getDensity());
            assertTrue(bText.getAllocationByteCount()<=4*96000);
            a.recycle();b.recycle();aText.recycle();bText.recycle();
        }
    }

    @Test public void measuredShortCityAndTimeBothIncreaseOnStandardPortrait(){
        for(int[] size:new int[][]{{110,160},{140,185},{160,200},{184,160},{240,300},{180,90}}){
            int w=size[0],h=size[1];
            for(boolean current:new boolean[]{true,false}){
                Bitmap blank=render(false,w,h,current," ","",MOON,true,DATA);
                Bitmap old=render(true,w,h,current,SHORT,TIME,MOON,true,DATA);
                Bitmap enlarged=render(false,w,h,current,SHORT,TIME,MOON,true,DATA);
                Rect[] before=glyphs(blank,old,true),after=glyphs(blank,enlarged,true);
                for(int i=0;i<2;i++){
                    String msg=w+"x"+h+" current="+current+" "+before[i]+"→"+after[i];
                    assertFalse(msg,before[i].isEmpty());assertFalse(msg,after[i].isEmpty());
                    if(w==110||w==160)assertTrue("insufficient enlargement "+msg,
                            after[i].height()>=before[i].height()*1.15f);
                }
                if(current)System.out.println("API "+Build.VERSION.SDK_INT+" "+w+"x"+h+
                        " city "+before[0].height()+"→"+after[0].height()+
                        " time "+before[1].height()+"→"+after[1].height());
                blank.recycle();old.recycle();enlarged.recycle();
            }
        }
    }

    @Test public void longNamesAndTimestampsStaySeparateAndInsideHeader(){
        for(int[] size:SIZES)for(boolean current:new boolean[]{true,false}){
            int w=size[0],h=size[1];
            Bitmap blank=render(false,w,h,current," ","",MOON,true,DATA);
            Rect room=textEnvelope(blank,w,h,MOON);
            if(room.isEmpty()){blank.recycle();continue;}
            for(String[] pair:new String[][]{{"山市",TIME},{"神奈川県横浜市青葉区美しが丘","23:59 現在"},
                    {"東京都千代田区丸の内テスト地区第一丁目","--:-- 現在"},{null,"00:00 現在"}}){
                Bitmap text=render(false,w,h,current,pair[0],pair[1],MOON,true,DATA);
                Rect[] ink=glyphs(blank,text,true);
                String msg=w+"x"+h+" "+Arrays.toString(pair)+" "+Arrays.toString(ink)+" room="+room;
                assertFalse("city invisible "+msg,ink[0].isEmpty());
                assertFalse("time invisible "+msg,ink[1].isEmpty());
                assertTrue("text clipped "+msg,room.contains(ink[0])&&room.contains(ink[1]));
                assertTrue("lines touch "+msg,ink[0].bottom<=ink[1].top);
                if(current){
                    Bitmap noPointer=render(false,w,h,false," ","",MOON,true,DATA);
                    Rect pointer=changes(blank,noPointer);
                    assertFalse("city touches location marker "+msg,Rect.intersects(ink[0],pointer));
                    assertFalse("time touches location marker "+msg,Rect.intersects(ink[1],pointer));
                    noPointer.recycle();
                }
                text.recycle();
            }
            blank.recycle();
        }
    }

    // A name that was already shown in full must not lose its suffix when the preferred
    // title font gets larger. Change just its last full-width character to probe the ink.
    private static Rect suffixDifference(boolean old,int w,int h,boolean current,String name,String other){
        Bitmap first=render(old,w,h,current,name,TIME,MOON,true,DATA);
        Bitmap changed=render(old,w,h,current,other,TIME,MOON,true,DATA);
        Rect delta=changes(first,changed);
        first.recycle();changed.recycle();
        return delta;
    }
    @Test public void previouslyReadableMunicipalitySuffixIsPreserved(){
        // Font hinting formerly dropped a last glyph in these two narrow configurations.
        // The alternate Latin suffix is an accented o with the same advance.
        for(boolean old:new boolean[]{true,false}){
            assertFalse("Japanese boundary",suffixDifference(old,78,84,false,"つくばみらい市","つくばみらい町").isEmpty());
            assertFalse("Latin boundary",suffixDifference(old,78,90,true,"São Paulo","São Pauló").isEmpty());
        }
        int compared=0;
        for(int[] size:new int[][]{{74,74},{110,40},{78,78},{90,120},{110,160},{140,185},
                {160,200},{184,160},{180,90},{210,90},{320,135}}){
            for(boolean current:new boolean[]{false,true})for(String name:new String[]{
                    "千葉市美浜区","南アルプス市","つくばみらい市","大網白里市","さいたま市中央区","東かがわ市","丹波篠山市"}){
                String other=name.substring(0,name.length()-1)+"町";
                Rect original=suffixDifference(true,size[0],size[1],current,name,other);
                if(original.isEmpty())continue;
                compared++;
                Rect updated=suffixDifference(false,size[0],size[1],current,name,other);
                assertFalse("lost previously visible suffix "+name+" "+size[0]+"x"+size[1]+" current="+current,
                        updated.isEmpty());
            }
        }
        assertTrue("baseline must exercise visible last characters",compared>=15);
    }

    @Test public void minuteSuffixAndHourRemainVisibleAndCaptureOptionalPreview() throws Exception{
        for(int[] size:new int[][]{{110,40},{78,78},{110,160},{160,200},{180,90},{320,135}}){
            int w=size[0],h=size[1];
            Bitmap a=render(false,w,h,true,SHORT,"16:10 現在",MOON,true,DATA);
            for(String time:new String[]{"16:18 現在","06:10 現在","16:10 現町"}){
                Bitmap changed=render(false,w,h,true,SHORT,time,MOON,true,DATA);
                Rect region=changes(a,changed);
                assertFalse("invisible time character "+w+"x"+h+" "+time,region.isEmpty());
                assertTrue(textEnvelope(a,w,h,MOON).contains(region));changed.recycle();
            }
            a.recycle();
        }
        String preview=System.getenv("HEADER_QA_PREVIEW");
        if(preview==null||Build.VERSION.SDK_INT!=37)return;
        String area=System.getenv().getOrDefault("HEADER_QA_AREA",SHORT);
        Bitmap fg=render(false,110,160,true,area,TIME,MOON,true,DATA);
        Bitmap mask=render(false,110,160,true," ","",MOON,true,DATA);
        Bitmap before=render(true,110,160,true,area,TIME,MOON,true,DATA);
        Rect[] oldInk=glyphs(mask,before,true),newInk=glyphs(mask,fg,true);
        System.out.println("Requested preview, city "+oldInk[0].height()+"→"+newInk[0].height()+
                " time "+oldInk[1].height()+"→"+newInk[1].height());
        mask.recycle();before.recycle();
        Bitmap out=Bitmap.createBitmap(fg.getWidth(),fg.getHeight(),Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(out);canvas.drawColor(Color.BLACK);canvas.drawBitmap(fg,0,0,null);
        try(FileOutputStream file=new FileOutputStream(preview)){assertTrue(out.compress(Bitmap.CompressFormat.PNG,100,file));}
    }
}
