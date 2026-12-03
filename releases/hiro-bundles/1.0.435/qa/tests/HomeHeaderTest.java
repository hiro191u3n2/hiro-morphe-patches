package app.zipper.knot;

import static org.junit.Assert.*;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk=35)
public class HomeHeaderTest {
    static final List<String> NAMES = Arrays.asList("header", "home_tab_header_container", "app_bar_layout",
            "app_bar_for_search_bar", "search_bar_container", "search_bar_layout", "search_bar_layout_margin",
            "keep_header_button", "notification_header_button", "settings_header_button",
            "add_friends_header_button", "home_tab_profile_toolbar", "friends_list");
    static int id(String name) { return 1000 + NAMES.indexOf(name); }
    static Context context(Activity a) {
        Resources r = new Resources(a.getAssets(), a.getResources().getDisplayMetrics(), a.getResources().getConfiguration()) {
            @Override public int getIdentifier(String s, String type, String pkg) {
                return NAMES.contains(s) && "id".equals(type) ? id(s) : super.getIdentifier(s, type, pkg);
            }
        };
        return new ContextWrapper(a) { @Override public Resources getResources() { return r; } };
    }
    static LinearLayout add(LinearLayout root,String name) {
        LinearLayout v=new LinearLayout(root.getContext());
        v.setId(id(name)); v.setMinimumHeight(20); v.setOrientation(LinearLayout.VERTICAL); root.addView(v); return v;
    }
    static void visibility(View v, boolean hide) { assertEquals(hide ? View.GONE : View.VISIBLE, v.getVisibility()); }

    static void layout(View root) {
        int width=View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY);
        int height=View.MeasureSpec.makeMeasureSpec(1280,View.MeasureSpec.EXACTLY);
        root.measure(width,height);
        root.layout(0,0,720,1280);
    }
    @Test public void everyCombinationOnBothHomeLayouts() {
        Activity activity=Robolectric.buildActivity(Activity.class).setup().get();
        Context c=context(activity);
        for(boolean lite:new boolean[]{true,false}) for(int mask=0;mask<8;mask++) {
            LinearLayout root=new LinearLayout(c);
            root.setOrientation(LinearLayout.VERTICAL);
            LinearLayout header=add(root,lite ? "home_tab_header_container" : "header");
            LinearLayout area=add(root,lite ? "app_bar_for_search_bar" : "app_bar_layout");
            View profile=add(area,"home_tab_profile_toolbar");
            View search=add(area,lite ? "search_bar_layout" : "search_bar_container");
            View margin=lite ? add(area,"search_bar_layout_margin") : null;
            View friendList=add(root,"friends_list");
            View unrelated=add(root,"search_bar_layout");
            boolean s=(mask&1)!=0, k=(mask&2)!=0, n=(mask&4)!=0;
            HomeHeader.watch(root,lite,s,k,n);
            activity.setContentView(root);
            // Lite builds its toolbar after onCreateView; badges may subsequently rebind a button.
            View keep=add(header,"keep_header_button"), notice=add(header,"notification_header_button");
            View settings=add(header,"settings_header_button"), addFriend=add(header,"add_friends_header_button");
            layout(root);
            visibility(keep,k); visibility(notice,n); visibility(search,s);
            if (lite) visibility(margin,s);
            visibility(settings,false); visibility(addFriend,false); visibility(profile,false);
            visibility(friendList,false); visibility(unrelated,false);
            keep.setVisibility(View.VISIBLE); notice.setVisibility(View.VISIBLE);
            root.getViewTreeObserver().dispatchOnGlobalLayout();
            visibility(keep,false); visibility(notice,false);
            layout(root);
            visibility(keep,k); visibility(notice,n);
            activity.setContentView(new FrameLayout(c));
            activity.setContentView(root);
            layout(root);
            visibility(search,s); visibility(keep,k); visibility(notice,n);
            header.removeView(keep);
            View replacement=add(header,"keep_header_button");
            layout(root); visibility(replacement,k);
        }
    }
}
