package app.hiro.yahooweather.runtime;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;

public final class LiveWidgetSizes {
    private static final String LIVE = "jp.co.yahoo.android.weather.feature.widget.LiveWidgetReceiver";
    private static final int MAX_LAYOUTS = 16; // RemoteViews(Map<SizeF, RemoteViews>) platform limit

    private LiveWidgetSizes() {}

    public static boolean prepare(Context context, Bundle options, int widgetId, boolean keepNativeSizes) {
        if (Build.VERSION.SDK_INT < 31 || context == null || options == null || widgetId <= 0) {
            return false;
        }
        try {
            if (keepNativeSizes) {
                ArrayList<?> host = options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);
                if (usableNativeOptions(options, host)) return true;
            }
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

    private static boolean usableNativeOptions(Bundle options, ArrayList<?> host) {
        if (host == null || host.isEmpty()) {
            int minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
            int maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH);
            int minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
            int maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
            // The legacy host API subtracts padding without clamping. Glance treats any
            // nonzero value as a dimension, including a negative width or height.
            if (minWidth < 0 || maxWidth < 0 || minHeight < 0 || maxHeight < 0) return false;
            boolean portrait = minWidth > 0 && maxHeight > 0;
            boolean landscape = maxWidth > 0 && minHeight > 0;
            return portrait == landscape;
        }
        if (host.size() > MAX_LAYOUTS) return false;
        for (Object entry : host) {
            if (!(entry instanceof SizeF)) return false;
            SizeF size = (SizeF) entry;
            if (!positive(size.getWidth()) || !positive(size.getHeight())) return false;
        }
        return true;
    }

    static boolean prepareOptions(Bundle options) {
        ArrayList<?> host = options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);
        ArrayList<SizeF> sizes = new ArrayList<>();
        if (host != null) {
            LinkedHashSet<SizeF> distinct = new LinkedHashSet<>();
            for (Object entry : host) {
                if (entry instanceof SizeF) {
                    SizeF size = (SizeF) entry;
                    if (positive(size.getWidth()) && positive(size.getHeight())) {
                        distinct.add(size);
                    }
                }
            }
            sizes.addAll(distinct);
            if (sizes.size() > MAX_LAYOUTS) sizes = representatives(sizes);
            if (!sizes.isEmpty()) {
                if (sizes.size() != host.size()) {
                    options.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, sizes);
                }
                return true;
            }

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

    // Preserve real host dimensions when a launcher offers more variants than RemoteViews
    // accepts. Keep the smallest and largest layouts and sample the other shapes by width
    // and height; rotations and fold postures can have the same area but different shapes.
    private static ArrayList<SizeF> representatives(ArrayList<SizeF> sizes) {
        int smallest = 0, largest = 0;
        double minArea = Double.POSITIVE_INFINITY, maxArea = 0;
        double minW = Double.POSITIVE_INFINITY, minH = Double.POSITIVE_INFINITY, maxW = 0, maxH = 0;
        for (int i = 0; i < sizes.size(); i++) {
            SizeF s = sizes.get(i);
            double width = s.getWidth(), height = s.getHeight(), area = width * height;
            if (area < minArea) { minArea = area; smallest = i; }
            if (area > maxArea) { maxArea = area; largest = i; }
            minW = Math.min(minW, width); maxW = Math.max(maxW, width);
            minH = Math.min(minH, height); maxH = Math.max(maxH, height);
        }
        double spanW = maxW == minW ? 1 : maxW - minW;
        double spanH = maxH == minH ? 1 : maxH - minH;
        double[] nearest = new double[sizes.size()];
        Arrays.fill(nearest, Double.POSITIVE_INFINITY);
        int next = smallest;
        ArrayList<SizeF> selected = new ArrayList<>(MAX_LAYOUTS);
        while (selected.size() < MAX_LAYOUTS) {
            SizeF point = sizes.get(next);
            selected.add(point);
            nearest[next] = -1;
            int farthest = -1;
            for (int i = 0; i < sizes.size(); i++) {
                if (nearest[i] < 0) continue;
                SizeF other = sizes.get(i);
                double dx = ((double) other.getWidth() - point.getWidth()) / spanW;
                double dy = ((double) other.getHeight() - point.getHeight()) / spanH;
                nearest[i] = Math.min(nearest[i], dx * dx + dy * dy);
                if (farthest < 0 || nearest[i] > nearest[farthest]) farthest = i;
            }
            next = selected.size() == 1 && largest != smallest ? largest : farthest;
        }
        return selected;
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
