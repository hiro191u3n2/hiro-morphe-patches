package android.app;
import android.content.Intent;
import android.view.Window;
public class Activity {
 public boolean finishing,destroyed,changing;
 public int removes,starts;
 public Window window=new Window();
 public Intent current=new Intent(),launched;
 public String getPackageName(){return "com.instagram.android";}
 public Window getWindow(){return window;}
 public ClassLoader getClassLoader(){return getClass().getClassLoader();}
 public boolean isDestroyed(){return destroyed;}
 public boolean isFinishing(){return finishing;}
 public boolean isChangingConfigurations(){return changing;}
 public void finishAndRemoveTask(){removes++;finishing=true;}
 public void finish(){finishing=true;}
 public void startActivity(Intent i){starts++;launched=i;}
 public Intent getIntent(){return current;}
}
