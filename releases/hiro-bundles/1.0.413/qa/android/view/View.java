package android.view;

public class View {
    public static final int VISIBLE = 0, INVISIBLE = 4, GONE = 8;
    private int visibility;
    private int accessibility;
    private OnAttachStateChangeListener listener;
    private ViewGroup.LayoutParams params;
    public int getVisibility() { return visibility; }
    public void setVisibility(int v) { visibility = v; }
    public void setImportantForAccessibility(int v) { accessibility = v; }
    public int getImportantForAccessibility() { return accessibility; }
    public ViewGroup.LayoutParams getLayoutParams() { return params; }
    public void setLayoutParams(ViewGroup.LayoutParams p) { params = p; }
    public void addOnAttachStateChangeListener(OnAttachStateChangeListener l) { listener = l; }
    public void attach() { listener.onViewAttachedToWindow(this); }
    public interface OnAttachStateChangeListener {
        void onViewAttachedToWindow(View v);
        void onViewDetachedFromWindow(View v);
    }
}
