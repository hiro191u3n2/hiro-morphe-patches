package app.zipper.knot;
import android.content.SharedPreferences;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import kotlinx.coroutines.flow.*;

public final class FlowTest {
    public enum Service { FREE_CALL, GROUP_CALL }
    public static final class Connected {
        public final String id;
        public final Service service;
        Connected(String id, Service svc) { this.id=id; service=svc; }
    }
    public static final MutableStateFlow<Object> flow=StateFlowKt.MutableStateFlow("idle");
    public interface Api { Object KEY=new Object(); boolean read(); boolean write(boolean x); }
    public static class Settings implements Api {
        volatile boolean value=true;
        final List<Boolean> writes=Collections.synchronizedList(new ArrayList<>());
        public boolean read(){return value;}
        public boolean write(boolean x){writes.add(x);value=x;return true;}
    }
    static final Settings settings=new Settings();
    public static Api locate(Object key) { if(key!=Api.KEY)throw new AssertionError(); return settings; }
    static Object dummy(Class<?> i, InvocationHandler fn) {return Proxy.newProxyInstance(i.getClassLoader(),new Class<?>[]{i},fn);}
    static void await(java.util.function.BooleanSupplier predicate)throws Exception{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
        while(!predicate.getAsBoolean() && System.nanoTime()<end)Thread.sleep(10);
        if(!predicate.getAsBoolean())throw new AssertionError("state not reached: "+settings.writes);
    }
    public static void main(String[] args)throws Exception {
        Map<String,String> prefs=new ConcurrentHashMap<>();
        SharedPreferences.Editor editor=(SharedPreferences.Editor)dummy(SharedPreferences.Editor.class,(p,m,a)->{
            if(m.getName().equals("commit")) return true;
            if(m.getName().equals("remove"))prefs.remove(a[0]); else prefs.put((String)a[0],(String)a[1]);
            return p;
        });
        SharedPreferences sp=(SharedPreferences)dummy(SharedPreferences.class,(p,m,a)->m.getName().equals("edit")?editor:prefs.getOrDefault((String)a[0],""));
        Knot.module=(XposedInterface)dummy(XposedInterface.class,(p,m,a)->dummy(XposedInterface.HookBuilder.class,(p2,m2,a2)->null));
        Constructor<?> ctor=CallBindings.class.getDeclaredConstructors()[0];ctor.setAccessible(true);
        String cl=FlowTest.class.getName();
        CallBindings b=(CallBindings)ctor.newInstance(cl,"flow",Connected.class.getName(),"service","FREE_CALL",
            Api.class.getName(),"KEY",cl,"locate","java.lang.Object","read","write",Settings.class.getName(),
            "kotlin.coroutines.EmptyCoroutineContext","INSTANCE","kotlin.Unit","INSTANCE");
        CallRingMonitor monitor=new CallRingMonitor(FlowTest.class.getClassLoader(),b,sp);
        monitor.start(true);
        flow.setValue(new Connected("group",Service.GROUP_CALL));Thread.sleep(80);
        flow.setValue("connecting");Thread.sleep(80);
        if(!settings.writes.isEmpty())throw new AssertionError();
        flow.setValue(new Connected("personal",Service.FREE_CALL));await(()-> !settings.value);
        flow.setValue(new Connected("personal",Service.FREE_CALL));Thread.sleep(80);
        flow.setValue("idle");await(()->settings.value && prefs.isEmpty());
        if(!settings.writes.equals(List.of(false,true)))throw new AssertionError(settings.writes);
        System.out.println("real Kotlin StateFlow: idle, group, connecting, connected, repeated state, idle and restore passed");
    }
}
