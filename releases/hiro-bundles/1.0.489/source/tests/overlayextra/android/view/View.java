package android.view;
public class View {
    public static final int VISIBLE = 0, GONE = 8;
    public int visibility;
    public Object animation, tag;
    public int getVisibility() { return visibility; }
    public Object getAnimation() { return animation; }
    public Object getTag() { return tag; }
}
