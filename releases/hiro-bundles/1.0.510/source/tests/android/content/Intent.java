package android.content;
import java.util.HashMap;
public class Intent {
 public static final int FLAG_ACTIVITY_CLEAR_TOP=0x04000000,FLAG_ACTIVITY_NEW_TASK=0x10000000;
 public String pkg,cls; public int flags; public HashMap<String,Object> extras=new HashMap<>();
 public Intent setClassName(String p,String c){pkg=p;cls=c;return this;}
 public Intent addFlags(int f){flags|=f;return this;}
 public Intent putExtra(String key,String v){extras.put(key,v);return this;}
 public Intent putExtra(String key,boolean v){extras.put(key,v);return this;}
}
