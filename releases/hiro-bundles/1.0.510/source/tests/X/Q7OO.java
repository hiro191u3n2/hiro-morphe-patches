package X;
import app.hiro.oneback.runtime.Instagram458Back;
public class Q7OO extends androidx.fragment.app.Fragment {
 public enum Source { CLIPS_TAB, CLIPS_TAB_HOMECOMING, PROFILE, DIRECT }
 public static class Config { public Source A00=Source.CLIPS_TAB; }
 public Config config=new Config();
 public Config A11(){return config;}
 public boolean sheet;
 public int calls;
 public boolean onBackPressed(){calls++;if(sheet){sheet=false;return true;}return Instagram458Back.exitRoot(this);}
}
