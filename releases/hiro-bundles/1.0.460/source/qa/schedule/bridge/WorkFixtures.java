import android.content.Context;
import android.net.NetworkRequest;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;

/** Replays the WorkManager ABI embedded in the supported target, without an external weather call. */
class x42 {
    final Map<String,Object> values=new HashMap<>();
    String f(String key){return (String)values.get(key);} double c(String key){return (Double)values.getOrDefault(key,0.0);}
    int[] e(){return (int[])values.get("KEY_APP_WIDGET_IDS");}
    boolean a(String key){return Boolean.TRUE.equals(values.get(key));}
}
class w42 {x42 input=new x42();w42(byte marker){} void c(String k,Object v){input.values.put(k,v);} x42 a(){return input;} }
class w8d {}
class qy7 extends w8d {x42 input;Class<?> type;a9d spec;}
class a9d {wr1 j;long delay; boolean q; c18 r=c18.defaultPolicy;}
class c18 {static final c18 a=new c18(), b=new c18(); static c18 defaultPolicy=a;}
class ma6 {
    Object b=new a9d();qy7 req=new qy7();
    ma6(Class<?> type){req.type=type;req.spec=(a9d)b;}
    ma6 f(x42 input){req.input=input;return this;}
    ma6 e(long delay,java.util.concurrent.TimeUnit unit){req.spec.delay=unit.toMillis(delay);return this;}
    w8d b(){return req;}
}
class py7 extends ma6 {py7(Class<?> type){super(type);}}
class cl7 {cl7(NetworkRequest request){}}
class il7 {static il7 b=new il7();}
class wr1 {
    il7 network;
    wr1(cl7 request,il7 net,boolean charging,boolean idle,boolean battery,boolean disk,long delay,long max,Set<?> triggers){network=net;}
}
class v93 {static v93 a=new v93(),b=new v93();}
interface w46 extends Future<Object>{void a(Runnable task,Executor executor);}
class WorkFuture extends CompletableFuture<Object> implements w46 {
    public void a(Runnable task,Executor executor){whenComplete((result,error)->executor.execute(task));}
}
class e08 {Object a;e08(WorkFuture f){a=f;}}
class l8d {
    static l8d instance;
    String name,cancelled;v93 policy;qy7 request;WorkFuture future;boolean preFail,throwNow;
    static l8d f(Context context){return instance;}
    e08 e(String name,v93 policy,qy7 request){
        if(throwNow)throw new IllegalStateException("test synchronous rejection");
        this.name=name;this.policy=policy;this.request=request;future=new WorkFuture();
        if(preFail)future.completeExceptionally(new IllegalStateException("test immediate future rejection"));
        return new e08(future);
    }
    e08 b(String name){cancelled=name;return new e08(new WorkFuture());}
}
class HiroLiveSchedule {static int starts;static long next,caught; static long nextRegularDeadline(Context c){return next;} static android.content.SharedPreferences preferences(Context c){return c.getSharedPreferences("timing",0);} static void publicationCaughtUp(Context c,long stamp,String token){caught=stamp;}static boolean screen=true;static boolean interactive(Context c){return screen;}static void workerStarted(Context c){starts++;}}

interface au1 {}
abstract class sm0 implements au1 {
    final au1 parent;
    sm0(au1 parent) { this.parent=parent; }
    au1 getCompletion() { return parent; }
}
class cu1 extends sm0 { cu1(au1 parent) { super(parent); } }
class ny {
    final int id;
    ny(int id) { this.id=id; }
    int a() { return id; }
}
class yx9 {
    final Throwable a;
    yx9(Throwable a) { this.a=a; }
}

class i86 { final long stamp; i86(long stamp){this.stamp=stamp;} }
class sh { static final sh i=new sh(0);final i86 a; sh(long stamp){a=new i86(stamp);} }
class z72 { static long s(i86 date){return date.stamp;} }
