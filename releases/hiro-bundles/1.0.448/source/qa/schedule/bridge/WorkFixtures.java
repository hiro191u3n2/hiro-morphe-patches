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
    boolean a(String key){return Boolean.TRUE.equals(values.get(key));}
}
class w42 {x42 input=new x42();w42(byte marker){} void c(String k,Object v){input.values.put(k,v);} x42 a(){return input;} }
class w8d {}
class qy7 extends w8d {x42 input;Class<?> type;a9d spec;}
class a9d {wr1 j;}
class ma6 {
    Object b=new a9d();qy7 req=new qy7();
    ma6(Class<?> type){req.type=type;req.spec=(a9d)b;}
    ma6 f(x42 input){req.input=input;return this;}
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
class HiroLiveSchedule {static int starts;static void workerStarted(Context c){starts++;}}
