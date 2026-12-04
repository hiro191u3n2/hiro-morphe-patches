import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;
import app.hiro.yahooweather.card.WeatherCard;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.util.HashSet;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},qualifiers="ja-rJP-w411dp-h891dp-xxhdpi",application=Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WindCompassTest {
    static final int[][] SIZES={{78,78},{78,110},{102,140},{105,220},{140,186},{170,62},{180,90},{320,135}};
    static Bitmap draw(int w,int h,Integer angle,String speed,int mode) {
        String[] values={"4.9","100",speed,"99.9","18:59","60"},units={"℃","%","m/s","mm","","分"};
        if(mode<0)return WeatherCard.render(RuntimeEnvironment.getApplication(),w,h,"テスト市",true,
                "5:01 現在",0,values,units,angle,true);
        qa.windlayer.WeatherCard.mode=mode;
        return qa.windlayer.WeatherCard.render(RuntimeEnvironment.getApplication(),w,h,"テスト市",true,
                "5:01 現在",0,values,units,angle,true);
    }
    static int[] pixels(Bitmap b) {
        int[] pixels=new int[b.getWidth()*b.getHeight()];
        b.getPixels(pixels,0,b.getWidth(),0,0,b.getWidth(),b.getHeight());
        b.recycle();
        return pixels;
    }
    static void check(int w,int h) {
        int[] blankArrow=pixels(draw(w,h,null,"0.1",2));
        int[] adjacent=pixels(draw(w,h,null,"0.1",1));
        int[] stockNoArrow=pixels(draw(w,h,null,"0.1",-1));
        assertArrayEquals(stockNoArrow,pixels(draw(w,h,null,"0.1",0)));
        int minInk=Integer.MAX_VALUE,minVisible=Integer.MAX_VALUE, minGap=Integer.MAX_VALUE;
        HashSet<Integer> orientations=new HashSet<>();
        for(int step=0;step<16;step++) {
            int angle=Math.round(step*22.5f);
            Bitmap pointer=draw(w,h,angle,"0.1",2);
            int width=pointer.getWidth(),height=pointer.getHeight();
            int[] isolated=pixels(pointer), actual=pixels(draw(w,h,angle,"0.1",-1));
            int ink=0,visible=0,overlap=0, arrowHash=1;
            for(int i=0;i<actual.length;i++) {
                if(actual[i]!=stockNoArrow[i]) {visible++; arrowHash=31*arrowHash+i;arrowHash=31*arrowHash+actual[i];}
                if(isolated[i]==blankArrow[i] || Color.alpha(isolated[i])<40)continue;
                ink++;
                if(Color.alpha(adjacent[i])>=40)overlap++;
                int x=i%width,y=i/width;
                for(int dy=-6;dy<=6;dy++)for(int dx=-6;dx<=6;dx++){
                    int nx=x+dx,ny=y+dy;
                    if(nx<0||ny<0||nx>=width||ny>=height)continue;
                    if(Color.alpha(adjacent[ny*width+nx])>=40)minGap=Math.min(minGap,Math.max(Math.abs(dx),Math.abs(dy)));
                }
            }
            assertTrue("zero marker ink "+w+"x"+h+" "+angle,ink>0);
            assertTrue("direction hidden by wind strokes "+w+"x"+h+" "+angle,visible>0);
            assertEquals("overlaps other metric labels/numbers "+w+"x"+h+" "+angle,0,overlap);
            orientations.add(arrowHash);
            minInk=Math.min(minInk,ink);minVisible=Math.min(minVisible,visible);
        }
        assertEquals("all compass angles remain distinct "+w+"x"+h,16,orientations.size());
        for(String unavailable:new String[]{"0","0.0","---",null})
            assertArrayEquals("no marker on calm/missing "+w+"x"+h,pixels(draw(w,h,null,unavailable,-1)),pixels(draw(w,h,203,unavailable,-1)));
        System.out.println("API"+Build.VERSION.SDK_INT+" density="+RuntimeEnvironment.getApplication().getResources().getDisplayMetrics().density+" "+w+"x"+h+" cells="+WeatherCard.visibleMetrics(w,h)+
                " 16 distinct; min pointer pixels="+minInk+" visible="+minVisible+" nearest other ink="+(minGap==Integer.MAX_VALUE?">6":minGap));
    }
    @Test @Config(qualifiers="ja-rJP-w411dp-h891dp-mdpi")
    public void compassAtStandardDensity() {
        for(int[] wh:SIZES)check(wh[0],wh[1]);
    }

    @Test public void fullCompassAtFourAndFiveMetricThresholds() {
        for(int[] wh:SIZES)check(wh[0],wh[1]);
    }
}
