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
    @Test public void compactPostureCannotReplaceANearbyValidRemoteView() {
        bind(104,LIVE);
        Host host = new Host(context);
        host.updateAppWidgetSize(new Bundle(), Arrays.asList(new SizeF(8,200), new SizeF(126,160)));
        ArrayList<SizeF> hostSizes = host.sent.getParcelableArrayList(KEY);
        assertEquals(2,hostSizes.size());
        SizeF narrow = hostSizes.get(0), regular = hostSizes.get(1);
        assertTrue("Android padding can consume one dimension", narrow.getWidth() <= 0);
        assertTrue(regular.getWidth() > 0 && regular.getHeight() > 0);
        assertTrue(LiveWidgetSizes.prepare(context,host.sent,104,true));
        List<SizeF> supplied = host.sent.getParcelableArrayList(KEY);
        Map<SizeF,RemoteViews> layouts = new LinkedHashMap<>();
        for (SizeF size : supplied) {
            int layout = size.getWidth() <= 0 ? android.R.layout.simple_list_item_1 : android.R.layout.simple_list_item_2;
            layouts.put(size,new RemoteViews(context.getPackageName(),layout));
        }
        SizeF actual = new SizeF(regular.getWidth() - 2,narrow.getHeight());
        int chosen = new RemoteViews(layouts).getRemoteViewsToApply(context,actual).getLayoutId();
        System.out.println("Native posture " + hostSizes + " / supplied " + supplied + " / actual " + actual + " / selected " + chosen);
        assertEquals("Use the real card layout",android.R.layout.simple_list_item_2,chosen);
    }
    @Test public void partialLegacyBoundsAreRepairedOnlyForCurrentWeather() {
        bind(105,LIVE); bind(106,OTHER);
        Bundle pair = new Bundle();
        pair.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,110);
        pair.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,144);
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        manager.updateAppWidgetOptions(105,pair);
        Bundle delivered = manager.getAppWidgetOptions(105);
        assertEquals(110,delivered.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH));
        assertFalse(delivered.containsKey(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH));
        assertTrue(LiveWidgetSizes.prepare(context,delivered,105,true));
        assertEquals(Collections.singletonList(new SizeF(110,144)),delivered.getParcelableArrayList(KEY));
        assertFalse(LiveWidgetSizes.prepare(context,pair,106,true));
        assertFalse(pair.containsKey(KEY));
    }
    @Test public void legacyPaddingCanInvalidateBothOrientations() {
        bind(108,LIVE);
        Host host = new Host(context);
        host.updateAppWidgetSize(new Bundle(), 8, 8, 126, 160);
        Bundle options = host.sent;
        assertTrue(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) < 0);
        assertTrue(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) < 0);
        assertTrue(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH) > 0);
        assertTrue(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) > 0);
        assertTrue(LiveWidgetSizes.prepare(context,options,108,true));
        // In mu1.G a zero bound invokes the app's stock minimum-size callback.
        assertEquals(0, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH));
        assertFalse(options.containsKey(AppWidgetManager.OPTION_APPWIDGET_SIZES));
    }
    @Test public void legacyPaddingPreservesOnePositiveOrientation() {
        bind(109,LIVE);
        Host host = new Host(context);
        host.updateAppWidgetSize(new Bundle(), 8, 90, 126, 160);
        Bundle options = host.sent;
        int maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH);
        int minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
        assertTrue(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) < 0);
        assertTrue(maxWidth > 0 && minHeight > 0);
        assertTrue(LiveWidgetSizes.prepare(context,options,109,true));
        assertEquals(Collections.singletonList(new SizeF(maxWidth,minHeight)),options.getParcelableArrayList(KEY));
    }
    @Test public void legacyNegativeBoundsForOtherWidgetsStillUseTheirOriginalCode() {
        bind(110,OTHER);
        Host host = new Host(context);
        host.updateAppWidgetSize(new Bundle(), 8, 8, 126, 160);
        Bundle options = host.sent;
        int minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        assertTrue(minWidth < 0);
        assertFalse(LiveWidgetSizes.prepare(context,options,110,true));
        assertEquals(minWidth, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH));
    }
    @Test public void emptyNativeOptionsKeepTheStockFallbackAndGoodListsStayIntact() {
        bind(107,LIVE);
        Bundle empty = new Bundle();
        assertTrue(LiveWidgetSizes.prepare(context,empty,107,true));
        assertTrue(empty.isEmpty());
        ArrayList<SizeF> good = list(16);
        Bundle goodOptions = options(good);
        assertTrue(LiveWidgetSizes.prepare(context,goodOptions,107,true));
        assertSame(good,goodOptions.getParcelableArrayList(KEY));
    }
}
