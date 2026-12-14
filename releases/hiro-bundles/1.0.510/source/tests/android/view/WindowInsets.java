package android.view;
public class WindowInsets {
 public boolean ime;
 public boolean isVisible(int type){if (type!=8) throw new AssertionError(type); return ime;}
 public static class Type { public static int ime(){return 8;} }
}
