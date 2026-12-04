package app.hiro.yahooweather.runtime;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;

import java.util.ArrayList;

public final class LiveWidgetSizes {
    private static final String LIVE = "jp.co.yahoo.android.weather.feature.widget.LiveWidgetReceiver";
    private static final int MAX_LAYOUTS = 16; // RemoteViews(Map<SizeF, RemoteViews>) platform limit

    private LiveWidgetSizes() {}

    public static boolean prepare(Context context, Bundle options, int widgetId) {
        if (Build.VERSION.SDK_INT < 31 || context == null || options == null || widgetId <= 0) {
            return false;
        }
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            AppWidgetProviderInfo info = manager == null ? null : manager.getAppWidgetInfo(widgetId);
            ComponentName provider = info == null ? null : info.provider;
            return provider != null && LIVE.equals(provider.getClassName())
                    && context.getPackageName().equals(provider.getPackageName())
                    && prepareOptions(options);
        } catch (RuntimeException unreadableOptionsOrProvider) {
            return false;
        }
    }

    static boolean prepareOptions(Bundle options) {
        ArrayList<?> host = options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);
        ArrayList<SizeF> sizes = new ArrayList<>();
        if (host != null) {
            for (Object entry : host) {
                if (entry instanceof SizeF) {
                    SizeF size = (SizeF) entry;
                    if (positive(size.getWidth()) && positive(size.getHeight()) && !sizes.contains(size)) {
                        sizes.add(size);
                        if (sizes.size() > MAX_LAYOUTS) break;
                    }
                }
            }
            if (!sizes.isEmpty() && sizes.size() <= MAX_LAYOUTS) {
                if (sizes.size() != host.size()) {
                    options.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, sizes);
                }
                return true;
            }
            sizes.clear();
        }

        int minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH);
        int minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
        int maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        if ((minW <= 0 || maxW <= 0 || minW <= maxW) && (minH <= 0 || maxH <= 0 || minH <= maxH)) {
            addPair(sizes, minW, maxH);
            addPair(sizes, maxW, minH);
        }
        if (sizes.isEmpty()) {
            // Glance uses its own minimum size when no usable host dimensions are available.
            options.remove(AppWidgetManager.OPTION_APPWIDGET_SIZES);
            options.remove(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
            options.remove(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH);
            options.remove(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
            options.remove(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        } else {
            options.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, sizes);
        }
        return true;
    }

    private static boolean positive(float value) {
        return Float.isFinite(value) && value > 0;
    }

    private static void addPair(ArrayList<SizeF> sizes, int width, int height) {
        if (width <= 0 || height <= 0) return;
        SizeF size = new SizeF(width, height);
        if (!sizes.contains(size)) sizes.add(size);
    }
}
