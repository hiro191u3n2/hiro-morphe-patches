package app.hiro.tiktokcomments4813.runtime;

import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.LinearLayout;

/** Only the non-editing bar inside a vertical 48.1.3 comment page. */
public final class CommentGap implements View.OnAttachStateChangeListener,
        ViewTreeObserver.OnGlobalLayoutListener, Runnable {
    private static final int SLOT=0x7f0a2b5b, COLUMN=0x7f0a4c52, FRAME=0x7f0a2e21;
    private static final int PAGER=0x7f0a190a, LIST=0x7f0a2e22, MANAGE=0x7f0a18df;
    private final View bar;
    private ViewTreeObserver tree;
    private boolean pending;
    private int remaining;
    private CommentGap(View view) { bar=view; }

    public static void bind(View view) {
        if (view==null || Build.VERSION.SDK_INT<30) return;
        CommentGap listener=new CommentGap(view);
        view.addOnAttachStateChangeListener(listener);
        if (view.isAttachedToWindow()) listener.onViewAttachedToWindow(view);
    }

    @Override public void onViewAttachedToWindow(View v) {
        tree=v.getViewTreeObserver();
        tree.addOnGlobalLayoutListener(this);
        onGlobalLayout();
    }
    @Override public void onViewDetachedFromWindow(View v) {
        if (tree!=null && tree.isAlive()) tree.removeOnGlobalLayoutListener(this);
        tree=null;
        v.removeCallbacks(this);
        pending=false;
    }
    @Override public void onGlobalLayout() {
        if (!pending && bar.isShown()) {
            remaining=1;
            schedule(56);
        }
    }
    private void schedule(int delay) {
        pending=true;
        bar.postDelayed(this,delay);
    }
    @Override public void run() {
        pending=false;
        if (tree==null || !bar.isAttachedToWindow() || !bar.isShown()) return;
        try {
            if (Build.VERSION.SDK_INT>=30) Api30.check(bar);
        } catch (RuntimeException ignored) {
            // The page can detach or be replaced between layout and this posted callback.
        }
        // Check once more after TikTok's first layout and its posted bottom margin change.
        if (remaining-- > 0 && tree!=null) schedule(300);
    }
    private static final class Api30 {
        static void check(View v) {
            WindowInsets insets=v.getRootWindowInsets();
            if (insets==null || insets.isVisible(WindowInsets.Type.ime())
                    || insets.getInsets(WindowInsets.Type.ime()).bottom>0) return;
            int mask=WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()
                    |WindowInsets.Type.mandatorySystemGestures();
            adjust(v, insets.getInsets(mask).bottom);
        }
    }
    private static View ancestor(View child,int id) {
        for (int i=0; child!=null && i<12; ++i) {
            ViewParent parent=child.getParent();
            if (!(parent instanceof View)) return null;
            child=(View)parent;
            if (child.getId()==id) return child;
        }
        return null;
    }
    private static int bottom(View view,int[] xy) {
        view.getLocationInWindow(xy);
        return xy[1]+view.getHeight();
    }
    private static boolean vertical(View view) {
        return view instanceof LinearLayout && ((LinearLayout)view).getOrientation()==LinearLayout.VERTICAL;
    }
    private static void pad(View v,int amount) {
        if (v.getPaddingBottom()!=amount)
            v.setPadding(v.getPaddingLeft(),v.getPaddingTop(),v.getPaddingRight(),amount);
    }

    static boolean adjust(View bar,int safeBottom) {
        View root=bar.getRootView();
        int h=root.getHeight(), w=root.getWidth();
        if (h<=w || w<=0 || safeBottom<0 || safeBottom>=h/4 || bar.getHeight()<=0
                || bar.getWidth()<w*3/4 || bar.hasFocus() || !bar.isShown()) return false;
        View slot=ancestor(bar,SLOT), inner=ancestor(slot,COLUMN), pager=ancestor(inner,PAGER);
        View panel=ancestor(pager,COLUMN), frame=ancestor(panel,FRAME);
        if (!vertical(inner) || !vertical(panel) || frame==null || pager.getParent()!=panel
                || panel.getParent()!=frame || slot.getParent()!=inner
                || inner.findViewById(LIST)==null || bar.findViewById(0x7f0a18a7)==null) return false;
        View manage=inner.findViewById(MANAGE);
        if (manage!=null && manage.isShown() && manage.getHeight()>0) return false;
        if (bar.getAnimation()!=null || pager.getAnimation()!=null || panel.getAnimation()!=null
                || Math.abs(bar.getTranslationY())>1 || Math.abs(pager.getTranslationY())>1
                || Math.abs(panel.getTranslationY())>1 || Math.abs(frame.getTranslationY())>1) return false;
        float density=bar.getResources().getDisplayMetrics().density;
        int threshold=Math.max(Math.round(48*density),h/20), tolerance=Math.max(3,Math.round(6*density));
        int[] xy=new int[2];
        int windowEnd=bottom(root,xy), target=windowEnd-safeBottom;
        int end=bottom(bar,xy), gap=target-end;
        if (gap<threshold || gap>h/3 || Math.abs(bottom(slot,xy)-end)>tolerance) return false;
        int panelEnd=bottom(panel,xy), pagerEnd=bottom(pager,xy);
        if (panelEnd<target-tolerance || panelEnd>windowEnd+h/4
                || panel.getHeight()<h/3 || pager.getHeight()<=0) return false;
        // A separate inner list column can reserve the same bottom inset.
        int innerEnd=bottom(inner,xy);
        if (innerEnd>=target-tolerance && Math.abs(innerEnd-inner.getPaddingBottom()-end)<=tolerance
                && inner.getPaddingBottom()>=threshold && inner.getLayoutParams().height==-1) {
            int reduced=Math.max(0,innerEnd-target);
            if (inner.getPaddingBottom()-reduced>=threshold-tolerance) {
                pad(inner,reduced);
                return true;
            }
        }
        if (Math.abs(pagerEnd-end)>tolerance || Math.abs(innerEnd-pagerEnd)>tolerance
                || !(pager.getLayoutParams() instanceof LinearLayout.LayoutParams)) return false;
        LinearLayout group=(LinearLayout)panel;
        if (group.indexOfChild(pager)!=group.getChildCount()-1) return false;
        LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)pager.getLayoutParams();
        if (lp.bottomMargin!=0 || lp.topMargin<0) return false;
        // Keep any part of the panel that extends past the usable window covered.
        int needed=Math.max(0,panelEnd-target);
        int slack=panel.getHeight()-pager.getBottom()-panel.getPaddingBottom();
        int delta=panel.getPaddingBottom()-needed;
        if (slack < -tolerance || Math.abs(slack+delta-gap)>tolerance) return false;
        boolean fixed=lp.height>0 && lp.weight==0;
        boolean weighted=lp.height==0 && lp.weight==1f;
        if (!fixed && !weighted) return false;
        if (panel.getLayoutParams().height==ViewGroup.LayoutParams.WRAP_CONTENT) {
            if (!fixed || Math.abs(slack)>tolerance || delta<threshold) return false;
            // Preserve the measured sheet height and its top edge in wrap-content mode.
            lp.height=pager.getHeight()+delta;
            pager.setLayoutParams(lp);
        } else if (fixed) {
            // Same sizing model as DefaultCommentPageContainerFragment.RY in ratio mode.
            lp.height=0;
            lp.weight=1f;
            pager.setLayoutParams(lp);
        } else if (Math.abs(slack)>tolerance || delta<threshold) return false;
        pad(panel,needed);
        return true;
    }
}
