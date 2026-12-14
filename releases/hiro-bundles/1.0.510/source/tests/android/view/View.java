package android.view;
import android.graphics.Rect;
public class View {
 public int w=1440,h=3120;
 public boolean attached=true,shown=true,focused=true;
 public View root=this;
 public WindowInsets insets=new WindowInsets();
 public boolean isAttachedToWindow(){return attached;}
 public boolean isShown(){return shown;}
 public boolean hasWindowFocus(){return focused;}
 public View getRootView(){return root;}
 public WindowInsets getRootWindowInsets(){return insets;}
 public int getWidth(){return w;}
 public int getHeight(){return h;}
 public boolean getGlobalVisibleRect(Rect r){r.w=w;r.h=h;return shown;}
}
