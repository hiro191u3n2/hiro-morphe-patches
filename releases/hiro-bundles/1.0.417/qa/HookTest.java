package app.zipper.knot;
import android.content.SharedPreferences;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

public class HookTest {
    public record Row(String id, Long time) { public String getChatId(){return id;} public Long b(){ return time; } }
    public record Result(List<?> rows,Set<?> pins) {}
    static <T>T proxy(Class<T> iface,InvocationHandler h){return iface.cast(Proxy.newProxyInstance(iface.getClassLoader(),new Class<?>[]{iface},h));}
    public static void main(String[] args)throws Throwable {
        Map<String,String> db=new HashMap<>();
        SharedPreferences prefs=proxy(SharedPreferences.class,(p,m,a)->{
            if(m.getName().equals("getString"))return db.getOrDefault(a[0],(String)a[1]);
            if(m.getName().equals("edit"))return proxy(SharedPreferences.Editor.class,(e,n,b)->{
                if(n.getName().equals("putString")) {db.put((String)b[0],(String)b[1]);return e;}
                if(n.getName().equals("apply"))return null;
                throw new AssertionError(n);
            });
            throw new AssertionError(m);
        });
        db.put("test-account","a");
        Constructor<Result> constructor=Result.class.getConstructor(List.class,Set.class);
        AtomicReference<XposedInterface.Hooker> hook=new AtomicReference<>();
        Knot.module=proxy(XposedInterface.class,(p,m,a)->{
            if(!m.getName().equals("hook") || a[0]!=constructor) throw new AssertionError();
            return proxy(XposedInterface.HookBuilder.class,(b,n,c)->{hook.set((XposedInterface.Hooker)c[0]);return null;});
        });
        var ctor=FixedTalkOrderOption.class.getDeclaredConstructor(SharedPreferences.class,Method.class,Method.class);
        ctor.setAccessible(true);var reg=FixedTalkOrderOption.class.getDeclaredMethod("hook",Constructor.class);reg.setAccessible(true);
        for(int restart=0;restart<2;restart++){
            reg.invoke(ctor.newInstance(prefs,Row.class.getDeclaredMethod("getChatId"),Row.class.getDeclaredMethod("b")),constructor);
            for(int i=0;i<2;i++){
                Row a=new Row("a",10L),b=new Row("b",20L),c=new Row("c",35L);
                List<Row> rows=(restart==0 && i==0)?List.of(a,c,b):List.of(b,c,a);
                Set<String> pins=Set.of("b");Object[] original={rows,pins};
                var chain=proxy(XposedInterface.Chain.class,(obj,m,arg)->{
                    if(m.getName().equals("getArg"))return original[(int)arg[0]];
                    if(m.getName().equals("proceed"))return constructor.newInstance(arg==null?original:(Object[])arg[0]);
                    throw new AssertionError(m);
                });
                Result result=(Result)hook.get().intercept(chain);
                if(result.rows.get(0)!=a||result.rows.get(1)!=c||result.rows.get(2)!=b||result.pins!=pins)throw new AssertionError();
            }
        }
        System.out.println("Hook forwards original and substituted constructor arguments, keeps row identity, reloads the explicit order and sorts the remaining native-pinned chat by time");
    }
}
