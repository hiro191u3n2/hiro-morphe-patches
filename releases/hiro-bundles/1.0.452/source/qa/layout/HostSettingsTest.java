import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.os.Parcel;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RemoteViews;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},qualifiers="ja-rJP-w411dp-h891dp-420dpi",application=Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HostSettingsTest {
    static final int[][] SIZES={{30,30},{64,56},{110,40},{74,74},{78,78},{110,160},{180,90},{140,186},{320,135}};
    static final String AREA="神奈川県横浜市青葉区美しが丘西一丁目";
    static final ZoneId TOKYO=ZoneId.of("Asia/Tokyo");
    static final long NOW=LocalDateTime.of(2026,12,5,0,12).atZone(TOKYO).toInstant().toEpochMilli();

    private static Context configured(float fontScale, boolean night) {
        Context app=RuntimeEnvironment.getApplication();
        Configuration config=new Configuration(app.getResources().getConfiguration());
        config.setLocale(Locale.JAPAN);config.fontScale=fontScale;
        config.uiMode=(config.uiMode&~Configuration.UI_MODE_NIGHT_MASK)
                |(night?Configuration.UI_MODE_NIGHT_YES:Configuration.UI_MODE_NIGHT_NO);
        return app.createConfigurationContext(config);
    }

    private static e34 show(Context context,ja7 live,int w,int h) {
        e34 c=new e34();
        c.context=context;c.size=new bu2(w,h);
        assertTrue(HiroLiveWeatherCard.show(live,new u66(),new sya(),c,NOW));return c;
    }

    private static RemoteViews views(Context c,int id,e34 live) {
        RemoteViews source=new RemoteViews(c.getPackageName(),0x7f0c01c0,id);
        source.setInt(id,"setBackgroundColor",Color.toArgb(live.modifier.bg.a(c)));
        source.setImageViewBitmap(id,live.bitmap);
        source.setContentDescription(id,live.spoken);
        Parcel wire=Parcel.obtain();
        try {
            source.writeToParcel(wire,0);wire.setDataPosition(0);return RemoteViews.CREATOR.createFromParcel(wire);
        } finally {wire.recycle();}
    }

    @Test public void signedGlanceLayoutAppliesAndReappliesWidgetSettings() {
        ja7 live=SunsetBridgeTest.state();live.b=AREA;live.a="registered";live.e=u0d.e;
        live.g.a=NOW-22*60_000;live.j=NOW-60*60_000;
        live.g.values=new String[]{"-42.4","100","31.5","123.4","1016.7","60"};
        live.g.g=315;
        for(float scale:new float[]{0.85f,2.0f})for(boolean night:new boolean[]{false,true}) {
            Context context=configured(scale,night);
            for(int[] size:SIZES) {
                int w=size[0],h=size[1],id=View.generateViewId();live.g.values[0]="-42.4";
                e34 original=show(context,live,w,h);
                assertTrue(original.spoken.contains(AREA));assertTrue(original.spoken.contains("12/4 23:50 観測"));
                assertTrue(original.spoken.contains("気温 -42.4℃"));
                assertTrue(original.bitmap.getAllocationByteCount()<=384000);
                ImageView displayed=(ImageView)views(context,id,original).apply(context,new FrameLayout(context));
                assertEquals(original.spoken,displayed.getContentDescription());
                assertTrue(original.bitmap.sameAs(((BitmapDrawable)displayed.getDrawable()).getBitmap()));
                live.g.values[0]="-42.8";
                e34 changed=show(context,live,w,h);
                assertFalse("last digit hidden "+scale+" "+night+" "+w+"x"+h,changed.bitmap.sameAs(original.bitmap));
                views(context,id,changed).reapply(context,displayed);
                assertTrue(changed.bitmap.sameAs(((BitmapDrawable)displayed.getDrawable()).getBitmap()));
                assertTrue(displayed.getContentDescription().toString().contains("気温 -42.8℃"));
                live.g.values[0]="42.4";
                assertFalse("minus sign hidden "+w+"x"+h,show(context,live,w,h).bitmap.sameAs(original.bitmap));
            }
        }
    }
}
