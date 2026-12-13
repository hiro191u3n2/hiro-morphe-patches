package app.hiro.mxplay;

import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.DisplayCutout;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;

/**
 * List windows only. The root still consumes system insets, outside the toolbar.
 * Do not hide or change any system UI. Recheck geometry only on insets and layout.
 */
public final class TopBar implements View.OnApplyWindowInsetsListener, View.OnLayoutChangeListener {
    static final int TOOLBAR = 0x7f0a083d, TITLE = 0x7f0a0985;
    private final RelativeLayout root;
    private final int[] xy = new int[2];
    private ViewGroup bar;
    private TextView title;
    private int naturalWidth;
    private int fullTop;
    private Rect hole;
    private final float scale;

    private TopBar(RelativeLayout list) {
        root = list;
        scale = list.getResources().getDisplayMetrics().density;
    }
    private int dp(int value) { return Math.round(scale*value); }

    public static void install(RelativeLayout list) {
        TopBar row = new TopBar(list);
        if (Build.VERSION.SDK_INT >= 30) list.setOnApplyWindowInsetsListener(row);
        list.addOnLayoutChangeListener(row);
        row.bind();
        if (list.isAttachedToWindow()) list.requestApplyInsets();
    }

    // The app also replaces its Toolbar after a theme change.
    private void bind() {
        View current = root.findViewById(TOOLBAR);
        if (current == bar) return;
        if (bar != null) bar.removeOnLayoutChangeListener(this);
        bar = current instanceof ViewGroup ? (ViewGroup)current : null;
        title = null;
        if (bar == null) return;
        bar.addOnLayoutChangeListener(this);
        View found = bar.findViewById(TITLE);
        if (!(found instanceof TextView)) return;
        title = (TextView) found;
        naturalWidth = title.getMaxWidth();
        ViewGroup.LayoutParams lp = bar.getLayoutParams();
        int wanted = Math.max(dp(48), titleHeight() + dp(4));
        if (lp != null && lp.height > 0 && lp.height != wanted) {
            bar.setMinimumHeight(wanted);
            lp.height = wanted;
            bar.setLayoutParams(lp);
        }
    }

    private int titleHeight() {
        android.graphics.Paint.FontMetricsInt f = title.getPaint().getFontMetricsInt();
        return Math.max(title.getLineHeight(), f.bottom - f.top);
    }

    @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
        bind();
        WindowInsets result = v.onApplyWindowInsets(insets);
        fullTop = v.getPaddingTop();
        hole = null;
        if (Build.VERSION.SDK_INT >= 30) {
            DisplayCutout cut = insets.getDisplayCutout();
            // Some edge-to-edge windows report no legacy status padding even
            // when the top cutout intersects the list.
            if (cut != null) {
                fullTop = Math.max(fullTop,cut.getSafeInsetTop());
                v.setPadding(Math.max(v.getPaddingLeft(),cut.getSafeInsetLeft()),fullTop,
                        Math.max(v.getPaddingRight(),cut.getSafeInsetRight()),
                        Math.max(v.getPaddingBottom(),cut.getSafeInsetBottom()));
            }
            if (cut != null && fullTop > 0 && cut.getSafeInsetTop() == fullTop
                    && cut.getWaterfallInsets().top == 0 && !insets.isVisible(WindowInsets.Type.statusBars())
                    && insets.getInsets(WindowInsets.Type.systemBars()).top == 0) {
                Rect r = cut.getBoundingRectTop();
                if (!r.isEmpty() && r.bottom <= dp(48) && r.width() <= dp(60)) {
                    hole = new Rect(r);
                    hole.inset(-dp(3), 0);
                }
            }
        }
        if (bar != null && bar.isLaidOut() && !bar.isLayoutRequested()) adjust();
        return result;
    }

    @Override public void onLayoutChange(View view, int l,int t,int r,int b,int ol,int ot,int or,int ob) {
        if (view == root) bind();
        if (bar != null && bar.isLaidOut()) adjust();
        else if (bar == null && hole != null) top(fullTop);
    }

    private void top(int target) {
        if (root.getPaddingTop() != target)
            root.setPadding(root.getPaddingLeft(), target, root.getPaddingRight(), root.getPaddingBottom());
    }

    // Reserve the camera inside the empty space between title and actions only
    // when the status bar is hidden. Otherwise use the normal safe inset.
    private int cameraLimit() {
        if (hole == null || title == null || naturalWidth < 0 || title.getVisibility() != View.VISIBLE
                || title.getParent() != bar || title.getWidth() <= 0 || bar.getWidth() == 0
                || bar.getVisibility() != View.VISIBLE) return -1;
        bar.getLocationInWindow(xy);
        int center = xy[0] + bar.getWidth()/2;
        if (Math.abs(hole.centerX() - center) > dp(8)) return -1;
        for (int i=0;i<bar.getChildCount();i++) {
            View child = bar.getChildAt(i);
            if (child == title || child.getVisibility() != View.VISIBLE || child.getWidth() <= 0) continue;
            child.getLocationInWindow(xy);
            if (xy[0] < hole.right && xy[0]+child.getWidth() > hole.left) return -1;
        }
        title.getLocationInWindow(xy);
        int max = bar.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL
                ? xy[0]+title.getWidth()-hole.right : hole.left-xy[0];
        return max >= dp(48) ? max : -1;
    }

    private void adjust() {
        int limit = cameraLimit();
        if (hole != null) top(limit >= 0 ? 0 : fullTop);
        if (title == null) return;
        int width = limit >= 0 && naturalWidth >= 0 ? Math.min(limit,naturalWidth) : naturalWidth;
        if (width >= 0 && width != title.getMaxWidth()) title.setMaxWidth(width);
        int band = Math.max(dp(32),titleHeight()+dp(4));
        for(int i=0;i<bar.getChildCount();i++) {
            View child = bar.getChildAt(i);
            if (child.getVisibility()!=View.VISIBLE) continue;
            if (child == title || child instanceof ImageView) {
                align(child,band);
            } else if (child instanceof ViewGroup && child.getClass().getName().endsWith(".ActionMenuView")) {
                ViewGroup menu = (ViewGroup)child;
                for(int j=0;j<menu.getChildCount();j++) align(menu.getChildAt(j),band);
            }
        }
    }

    // Move only the painted contents, not their hit rectangles or the menu pop-up anchors.
    private void align(View leaf,int band) {
        if (leaf.getVisibility()!=View.VISIBLE || leaf.getHeight()<=0) return;
        int glyph;
        if (leaf == title) glyph = titleHeight();
        else if (leaf instanceof TextView) {
            TextView item=(TextView)leaf;
            if (item.length()!=0) return;
            glyph=0;
            for (Drawable d:item.getCompoundDrawables()) if(d!=null) glyph=Math.max(glyph,d.getBounds().height());
        } else if (leaf instanceof ImageView) {
            Drawable d=((ImageView)leaf).getDrawable();
            if (d==null) return;
            glyph=d.getIntrinsicHeight();
        } else return;
        if (glyph <= 0) return;
        int shift = Math.max(0,(leaf.getHeight()-Math.max(glyph+dp(4),band)
                +leaf.getPaddingTop()-leaf.getPaddingBottom())/2);
        if (leaf instanceof TextView && leaf!=title) {
            // TextView deliberately cancels its scroll offset for compound drawables.
            // Reposition their bounds without changing size, padding or hit testing.
            for (Drawable d:((TextView)leaf).getCompoundDrawables()) if (d!=null) {
                Rect r=d.getBounds();
                if (r.top!=-shift) {
                    d.setBounds(r.left,-shift,r.right,r.height()-shift);
                    leaf.invalidate();
                }
            }
        } else if (leaf.getScrollY()!=shift) leaf.scrollTo(leaf.getScrollX(),shift);
    }
}
