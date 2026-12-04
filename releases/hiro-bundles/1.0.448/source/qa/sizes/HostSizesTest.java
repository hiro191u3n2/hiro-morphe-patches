package app.hiro.yahooweather.runtime;

import android.app.Application;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.os.Bundle;
import android.util.SizeF;
import android.widget.RemoteViews;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37}, application=Application.class, qualifiers="ja-rJP-w411dp-h891dp-xxhdpi")
public class HostSizesTest {
    private static final String KEY = AppWidgetManager.OPTION_APPWIDGET_SIZES;
    private static final String LIVE = "jp.co.yahoo.android.weather.feature.widget.LiveWidgetReceiver";
    private static final String OTHER = "jp.co.yahoo.android.weather.feature.widget.RadarWidgetReceiver";

    static class Host extends AppWidgetHostView {
        Bundle sent;
        Host(Context context) { super(context); }
        @Override public void updateAppWidgetOptions(Bundle options) { sent = options; }
    }
    private final Context context = RuntimeEnvironment.getApplication();
    private ArrayList<SizeF> list(int count) {
        ArrayList<SizeF> result = new ArrayList<>();
        for (int i = 0; i < count; i++) result.add(new SizeF(110 + i * 5, 110 + i * 5));
        return result;
    }
    private Bundle options(ArrayList<SizeF> values) {
        Bundle b = new Bundle(); b.putParcelableArrayList(KEY, values); return b;
    }
    private void bind(int id, String provider) {
        AppWidgetProviderInfo info = new AppWidgetProviderInfo();
        info.provider = new ComponentName(context, provider);
        Shadows.shadowOf(AppWidgetManager.getInstance(context)).addBoundWidget(id, info);
    }
    private RemoteViews views(List<SizeF> sizes) {
        Map<SizeF,RemoteViews> views = new LinkedHashMap<>();
        for (SizeF size : sizes) views.put(size,new RemoteViews(context.getPackageName(),android.R.layout.simple_list_item_1));
        return new RemoteViews(views);
    }
    @Test public void frameworkAcceptsSeventeenAndCardReturnsRealVariantsWithinLimit() {
        Host host = new Host(context);
        host.updateAppWidgetSize(new Bundle(), list(17));
        ArrayList<SizeF> actual = host.sent.getParcelableArrayList(KEY);
        assertEquals(17, actual.size());
        assertThrows(IllegalArgumentException.class, () -> views(actual));
        assertTrue(LiveWidgetSizes.prepareOptions(host.sent));
        ArrayList<SizeF> output = host.sent.getParcelableArrayList(KEY);
        assertEquals(16, output.size());
        assertTrue(actual.containsAll(output));
        assertTrue(output.contains(actual.get(0)) && output.contains(actual.get(16)));
        assertNotNull(views(output));
    }
    @Test public void excessSizesWithoutLegacyBoundsKeepActualPostures() {
        ArrayList<SizeF> values = list(23);
        values.add(new SizeF(72,220)); values.add(new SizeF(220,72));
        Bundle input = options(values);
        LiveWidgetSizes.prepareOptions(input);
        ArrayList<SizeF> output = input.getParcelableArrayList(KEY);
        assertEquals(16,new HashSet<>(output).size());
        assertTrue(values.containsAll(output));
        assertTrue(output.contains(new SizeF(72,220)));
        assertTrue(output.contains(new SizeF(220,72)));
    }
    @Test public void preserveNativeHostUnderLimitAndCapOnlyTheLiveReceiver() {
        bind(101,LIVE); bind(102,OTHER);
        ArrayList<SizeF> values = list(16);
        Bundle normal = options(values), oversized = options(list(17)), unrelated = options(list(17));
        assertTrue(LiveWidgetSizes.prepare(context,normal,101,true));
        assertEquals(values,normal.getParcelableArrayList(KEY));
        assertTrue(LiveWidgetSizes.prepare(context,oversized,101,true));
        assertEquals(16,oversized.getParcelableArrayList(KEY).size());
        assertFalse(LiveWidgetSizes.prepare(context,unrelated,102,true));
        assertEquals(17,unrelated.getParcelableArrayList(KEY).size());
    }
    @Test public void duplicateAndInvalidEntriesDoNotMakeFalseOverflow() {
        ArrayList<SizeF> list = list(2);
        ArrayList<SizeF> many = new ArrayList<>(list);
        for (int i=0;i<23;i++) many.add(list.get(i%2));
        many.add(new SizeF(0,90));
        Bundle input = options(many);
        LiveWidgetSizes.prepareOptions(input);
        assertEquals(list,input.getParcelableArrayList(KEY));
    }
}
