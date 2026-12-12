package app.hiro.yradar;

import static org.junit.Assert.*;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import java.lang.reflect.Method;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Exercise the real renderer with Android's native graphics, including the compiled picker drawable. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37}, application=Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RadarMarkerTest {
    private static final int RED = 0xFFE8233B;

    private static Bitmap annotate(Bitmap input, String label) throws Exception {
        Method draw = RadarRenderer.class.getDeclaredMethod("annotate", Bitmap.class, String.class);
        draw.setAccessible(true);
        return (Bitmap)draw.invoke(null, input, label);
    }

    @Test public void circleScalesByOneQuarterAndStaysCentered() throws Exception {
        int[][] sizes = {{64,36},{160,76},{217,105},{320,152},{480,228},{640,420},{280,70},{90,300}};
        for (int[] size : sizes) {
            int w = size[0], h = size[1];
            Bitmap map = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            Bitmap result = annotate(map, "");
            assertSame(map, result);
            assertEquals(RED, result.getPixel(w/2,h/2));
            // Alpha coverage measures the outside of the anti-aliased circle independently of hue.
            double area = 0, sx = 0, sy = 0;
            int[] pixels = new int[w*h];
            result.getPixels(pixels,0,w,0,0,w,h);
            for (int p = 0; p < pixels.length; p++) {
                double a = Color.alpha(pixels[p])/255.0;
                area += a;
                sx += (p%w + .5)*a;
                sy += (p/w + .5)*a;
            }
            double oldRadius = Math.max(2.5, Math.min(w/42.0,h/21.0));
            assertEquals(w+"x"+h, oldRadius*1.25, Math.sqrt(area/Math.PI), .2);
            assertEquals(w*.5, sx/area, .15);
            assertEquals(h*.5, sy/area, .15);
        }
    }

    @Test public void whiteRingSeparatesMarkerEvenFromRedRain() throws Exception {
        for (int background : new int[]{0xFF252F35,0xFF44CAEA,0xFF0778E9,0xFFF6C126,0xFFFF0000,RED}) {
            for (String label : new String[]{"テスト市","前回の観測地点付近（前回）"}) {
                Bitmap source = Bitmap.createBitmap(480,228,Bitmap.Config.ARGB_8888);
                source.eraseColor(background);
                source = source.copy(Bitmap.Config.ARGB_8888, false);
                Bitmap output = annotate(source, label);
                assertNotSame(source,output);
                assertEquals(background, source.getPixel(240,114));
                assertEquals(RED, output.getPixel(240,114));
                for (int[] d : new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) {
                    assertEquals(RED, output.getPixel(240+d[0]*8,114+d[1]*8));
                    assertEquals(Color.WHITE,output.getPixel(240+d[0]*12,114+d[1]*12));
                }
                assertEquals(background, output.getPixel(223,114));
            }
        }
    }

    @Test public void compiledPickerUsesSameMarkerColorAndWhiteRim() {
        Application app = RuntimeEnvironment.getApplication();
        int id = app.getResources().getIdentifier("hiro_radar_preview","layout",app.getPackageName());
        assertNotEquals(0,id);
        android.view.ViewGroup picker = (android.view.ViewGroup) android.view.LayoutInflater.from(app).inflate(id,null);
        Drawable sample = ((android.widget.ImageView) picker.getChildAt(0)).getDrawable();
        Bitmap preview = Bitmap.createBitmap(480,228,Bitmap.Config.ARGB_8888);
        sample.setBounds(0,0,480,228);
        sample.draw(new Canvas(preview));
        assertEquals(RED, preview.getPixel(300,111));
        assertEquals(RED, preview.getPixel(309,111));
        assertEquals(Color.WHITE, preview.getPixel(313,111));
        assertNotEquals(Color.WHITE, preview.getPixel(316,111));
    }
}
