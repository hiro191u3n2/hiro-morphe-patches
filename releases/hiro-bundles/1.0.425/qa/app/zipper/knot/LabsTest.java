package app.zipper.knot;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedInterface.*;
import java.lang.reflect.*;
import java.util.*;

public class LabsTest {
    static <T> T proxy(Class<T> type, InvocationHandler h) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, h));
    }
    static Object call(Hooker hook,Object target,Object original) throws Throwable {
        int[] proceeded={0};
        Object out=hook.intercept(proxy(Chain.class,(p,m,a)->{
            switch(m.getName()){
                case "getThisObject":return target;
                case "getArg":return new Object();
                case "proceed":proceeded[0]++;return original;
                default:throw new AssertionError(m);
            }
        }));
        if(proceeded[0]!=1) throw new AssertionError("original call count");
        return out;
    }
    public static void main(String[] args) throws Throwable {
        Map<Class<?>,Hooker> hooks=new HashMap<>();
        XposedInterface module=proxy(XposedInterface.class,(p,m,a)->{
            if(!m.getName().equals("hook"))throw new AssertionError(m);
            Class<?> owner=((Method)a[0]).getDeclaringClass();
            return proxy(HookBuilder.class,(b,intercept,h)->{
                if(!intercept.getName().equals("intercept"))throw new AssertionError(intercept);
                hooks.put(owner,(Hooker)h[0]);return proxy(HookHandle.class,(obj,method,v)->hooks.remove(owner));
            });
        });
        LabsVisibility.hookRows(module,LabsTest.class.getClassLoader());
        if(hooks.size()!=2)throw new AssertionError();
        Object pending=new Object();
        for(Object state:new Object[]{Boolean.FALSE,Boolean.TRUE,pending})
            if(call(hooks.get(on5.o.class),new on5.o(),state)!=(state==Boolean.FALSE?Boolean.TRUE:state))throw new AssertionError();
        for(boolean eligible:new boolean[]{true,false})
            for(boolean stockSwitch:new boolean[]{true,false})
                if(!Boolean.valueOf(eligible && stockSwitch).equals(call(hooks.get(on5.p.class),new on5.p(eligible),stockSwitch))) throw new AssertionError();
        List<KnotConfig.Item> items=new ArrayList<>(); LabsVisibility.register(items);
        if(items.size()!=1||items.get(0).enabled)throw new AssertionError();
        Locale.setDefault(Locale.JAPANESE);
        if(!"非表示のラボ項目を表示".equals(LabsVisibility.customText(-49511))||LabsVisibility.customText(-41901)!=null)throw new AssertionError();
        System.out.println("PASS default off, option labels, hidden/visible rows, coroutine passthrough and all four switch states");
    }
}
