package app.zipper.knot;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Method;

/** Track only the fragment's own app bar and header. LINE inserts the Lite header after inflation. */
final class HomeHeader implements View.OnAttachStateChangeListener, View.OnLayoutChangeListener {
    private final View header, searchArea;
    private final int keep, notifications, search, margin;


    static void install(ClassLoader loader, String fragment, boolean search, boolean keep,
                        boolean notifications) throws ReflectiveOperationException {
        Class<?> type = Class.forName("jp.naver.line.android.activity.homev2.view." + fragment, false, loader);
        Method create = type.getDeclaredMethod("onCreateView", LayoutInflater.class, ViewGroup.class, Bundle.class);
        boolean lite = fragment.equals("HomeLiteFragment");
        Knot.module.hook(create).intercept(chain -> {
            Object result = chain.proceed();
            if (result instanceof View) watch((View) result, lite, search, keep, notifications);
            return result;
        });
    }

    static void watch(View root, boolean lite, boolean search, boolean keep, boolean notifications) {
        HomeHeader controller = new HomeHeader(root, lite, search, keep, notifications);
        if (controller.header == null && controller.searchArea == null) return;
        controller.bind(controller.header);
        controller.bind(controller.searchArea);
    }

    private HomeHeader(View root, boolean lite, boolean hideSearch, boolean hideKeep, boolean hideNotifications) {
        header = hideKeep || hideNotifications ? find(root, id(root, lite ? "home_tab_header_container" : "header")) : null;
        searchArea = hideSearch ? find(root, id(root, lite ? "app_bar_for_search_bar" : "app_bar_layout")) : null;
        keep = hideKeep ? id(root, "keep_header_button") : 0;
        notifications = hideNotifications ? id(root, "notification_header_button") : 0;
        search = hideSearch ? id(root, lite ? "search_bar_layout" : "search_bar_container") : 0;
        margin = hideSearch && lite ? id(root, "search_bar_layout_margin") : 0;
    }

    private static int id(View root, String name) {
        return root.getResources().getIdentifier(name, "id", root.getContext().getPackageName());
    }

    private static View find(View root, int id) {
        return root == null || id == 0 ? null : root.findViewById(id);
    }

    private static void hide(View parent, int id) {
        View child = find(parent, id);
        if (child != null && child.getVisibility() != View.GONE) child.setVisibility(View.GONE);
    }

    private void bind(View region) {
        if (region == null) return;
        region.addOnAttachStateChangeListener(this);
        region.addOnLayoutChangeListener(this);
        apply(region);
    }

    private void apply(View region) {
        if (region == header) {
            hide(header, keep);
            hide(header, notifications);
        }
        if (region == searchArea) {
            hide(searchArea, search);
            hide(searchArea, margin);
        }
    }

    @Override public void onViewAttachedToWindow(View region) { apply(region); }
    @Override public void onViewDetachedFromWindow(View region) {}

    @Override public void onLayoutChange(View region, int left, int top, int right, int bottom,
            int oldLeft, int oldTop, int oldRight, int oldBottom) {
        apply(region);
    }
}
