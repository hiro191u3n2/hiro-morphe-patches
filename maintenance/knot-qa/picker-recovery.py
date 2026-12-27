from zipfile import ZipFile
from pathlib import Path
import subprocess
def probe(version):
    with ZipFile("releases/hiro-bundles/"+version+"/source.zip") as z:
        source=z.read("stock/runtime/app/zipper/knot/hooks/StockExtrasHooks.java").decode()
    body=source[source.index("    public static List<?> request("):source.index("    public static boolean filtered(")]
    prefix="""
import java.util.*;
import java.lang.reflect.*;
import java.lang.ref.WeakReference;
public class Retest {
    static int shows=0,empty=0,mode;
    static class Looper {static int myLooper(){return 1;}static int getMainLooper(){return 1;}}
    static class Activity {String current="x";boolean closed=false;boolean isFinishing(){return closed;}boolean isDestroyed(){return false;}}
    static class ImageView {boolean attached=true;boolean isAttachedToWindow(){return attached;}boolean isShown(){return true;}}
    static class Task {
        ArrayDeque<Runnable> q=new ArrayDeque<>();
        void execute(Runnable r){q.add(r);}void post(Runnable r){q.add(r);}
        void next(){q.remove().run();}
    }
    static class Picker {static Task ui=new Task(),work=new Task();static Map<ImageView,String> pending=new WeakHashMap<>();}
    static class Knot {static Object currentApplication(){return null;}static void log(String message){throw new AssertionError(message);}}
    static class LineVersion$Config {}
    static class LineVersion {static LineVersion$Config get(){return null;}}
    static class LineDBUtils {static String getMyMid(){return "self";}static List<?> getChatMembers(String id){if(mode==2)throw new IllegalStateException("fallback");return List.of("one");}}
    static List<?> members(Object app,String id,String me){if(mode==2||mode==1)throw new IllegalStateException("primary");return mode==3?List.of():List.of("ok");}
    static boolean filtered(String id){return false;}
    static class Reflect {static Method findMethodExact(Class<?> c,String s,Class<?>...p)throws Exception{return c.getDeclaredMethod(s,p);}}
    static class ModuleResources {static String get(int key){return "";}}
    static class R$string {static int search_by_member_empty=0;}
    static class Toast {static int LENGTH_SHORT=0;static Toast makeText(Activity a,String s,int i){return new Toast();}void show(){empty++;}}
    static class SearchByMemberHook {
        String resolveChatId(Activity a,LineVersion$Config v){return a.current;}
        void showMemberPicker(Activity a,String id,List<?> names,ImageView v){if(!a.current.equals(id)||names.isEmpty())throw new AssertionError();shows++;}
    }
"""
    suffix="""
    static void need(boolean match){if(!match)throw new AssertionError();}
    public static void main(String[] argv){
        Activity a=new Activity();ImageView v=new ImageView();SearchByMemberHook h=new SearchByMemberHook();
        mode=2;
        request(h,a,"x",v);request(h,a,"x",v);need(Picker.work.q.size()==1);
        try{Picker.work.next();}catch(IllegalStateException failed){need("fallback".equals(failed.getMessage()));}
        if(!Picker.ui.q.isEmpty())Picker.ui.next();
        need(shows==0&&empty==0);
        mode=0;request(h,a,"x",v);
        if(Picker.work.q.isEmpty()){need(Picker.pending.containsKey(v));System.out.println("STALLED");return;}
        Picker.work.next();Picker.ui.next();need(shows==1&&Picker.pending.isEmpty());
        mode=1;request(h,a,"x",v);Picker.work.next();Picker.ui.next();need(shows==2);
        mode=3;request(h,a,"x",v);Picker.work.next();Picker.ui.next();need(empty==1);
        mode=0;request(h,a,"x",v);Picker.work.next();a.current="y";request(h,a,"y",v);Picker.work.next();
        Picker.ui.next();need(shows==2&&Picker.pending.containsKey(v));Picker.ui.next();need(shows==3);
        request(h,a,"y",v);v.attached=false;Picker.work.next();Picker.ui.next();need(shows==3&&Picker.pending.isEmpty());
        v.attached=true;request(h,a,"y",v);a.closed=true;Picker.work.next();Picker.ui.next();need(shows==3&&Picker.pending.isEmpty());
        System.out.println("RECOVERED");
    }
}
"""
    Path("Retest.java").write_text(prefix+body+suffix)
    subprocess.run(["javac","Retest.java"],check=True)
    observed=subprocess.check_output(["java","Retest"],text=True).strip()
    print("Member picker, simulated read and UI queues",version,observed)
    return observed
assert probe("1.0.594")=="STALLED"
assert probe("1.0.595")=="RECOVERED"
