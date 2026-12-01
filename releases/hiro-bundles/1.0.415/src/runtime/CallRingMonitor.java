package app.zipper.knot;

import android.content.SharedPreferences;
import app.zipper.knot.utils.LineDBUtils;
import java.lang.reflect.*;
import java.util.Objects;
import java.util.concurrent.*;

/** Observe LINE's aggregate VoIP StateFlow. No audio polling, notification access or call audio is used. */
final class CallRingMonitor implements CallRingPolicy.Settings {
    private final ClassLoader loader;
    private final CallBindings b;
    private final SharedPreferences prefs;
    private final CallRingPolicy policy;
    private final ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(1, r -> {
        Thread t = new Thread(r, "Knot-incoming-call"); t.setDaemon(true); return t;
    });
    private final ThreadLocal<Boolean> ownWrite = new ThreadLocal<>();
    private final Method locate, read, write;
    private final Object key;
    private String active, lastProcessed;
    private boolean writing;
    private long changes, attempts;
    private int manualWriters, failures;
    private Boolean explicit;
    private String explicitCall;
    private boolean correctOverlap;
    private ScheduledFuture<?> next;

    CallRingMonitor(ClassLoader loader, CallBindings b, SharedPreferences prefs) throws ReflectiveOperationException {
        this.loader = loader; this.b = b; this.prefs = prefs;
        this.policy = new CallRingPolicy(this);
        worker.setRemoveOnCancelPolicy(true);
        worker.setKeepAliveTime(20, TimeUnit.SECONDS);
        worker.allowCoreThreadTimeOut(true);
        Class<?> api = type(b.settings);
        locate = type(b.locator).getMethod(b.locate, type(b.keyType));
        locate.setAccessible(true);
        key = field(api,b.key).get(null);
        read = api.getMethod(b.read);
        write = api.getMethod(b.write, boolean.class);
        read.setAccessible(true); write.setAccessible(true);
    }
    private Class<?> type(String name) throws ClassNotFoundException { return Class.forName(name, false, loader); }
    private static Field field(Class<?> cls, String name) throws ReflectiveOperationException {
        Field f = cls.getDeclaredField(name); f.setAccessible(true); return f;
    }
    private Object settings() throws ReflectiveOperationException { return locate.invoke(null, key); }
    public String account() { return LineDBUtils.getMyMid(); }
    public String receipt() { return prefs.getString(CallRingOption.JOURNAL, ""); }
    public void receipt(String account) {
        SharedPreferences.Editor e = prefs.edit();
        if (account.isEmpty()) e.remove(CallRingOption.JOURNAL); else e.putString(CallRingOption.JOURNAL, account);
        if (!e.commit()) throw new IllegalStateException("Could not save restore state");
    }
    public boolean incoming() throws Exception { return Boolean.TRUE.equals(read.invoke(settings())); }
    public boolean incoming(boolean value) throws Exception {
        ownWrite.set(true);
        try { return Boolean.TRUE.equals(write.invoke(settings(),value)); } finally { ownWrite.remove(); }
    }

    void start(boolean enabled) throws ReflectiveOperationException {
        if (!enabled) { trigger(); return; }
        Class<?> connected = type(b.connected);
        Field service = field(connected,b.serviceField);
        Field id = null;
        for (Field f : connected.getDeclaredFields()) if (f.getType() == String.class && !Modifier.isStatic(f.getModifiers())) {
            if (id != null) throw new NoSuchFieldException("Ambiguous call identifier");
            f.setAccessible(true); id=f;
        }
        if (id == null) throw new NoSuchFieldException("Missing call identifier");
        Field callId = id;
        Field aggregate = field(type(b.flowOwner), b.flowField);
        Method collect = null;
        Class<?> cont = type("kotlin.coroutines.Continuation");
        for (Method m : aggregate.getType().getMethods()) if (m.getName().equals("collect") &&
                m.getParameterCount() == 2 && m.getParameterTypes()[1] == cont) { collect = m; break; }
        if (collect == null) throw new NoSuchMethodException("Call state collect");
        collect.setAccessible(true);
        Object empty = field(type(b.emptyType),b.emptyField).get(null);
        Object unit = field(type(b.unitType),b.unitField).get(null);
        Object completion = proxy(cont,(p,m,args) -> {
            if (m.getName().equals("getContext")) return empty;
            if (m.getName().equals("resumeWith")) { onState(null); trigger(); Knot.log("Knot: LINE call observer ended"); return null; }
            throw new UnsupportedOperationException(m.getName());
        });
        Object observer = proxy(collect.getParameterTypes()[0],(p,m,args) -> {
            if (!m.getName().equals("emit")) throw new UnsupportedOperationException(m.getName());
            Object state = args[0];
            boolean personalCall = connected.isInstance(state) && b.freeCall.equals(((Enum<?>)service.get(state)).name());
            onState(personalCall ? (String)callId.get(state) : null);
            return unit;
        });
        // If the user changes LINE's own switch during the call, preserve their latest successful choice.
        Knot.module.hook(type(b.impl).getDeclaredMethod(b.write,boolean.class)).intercept(chain -> {
            if (Boolean.TRUE.equals(ownWrite.get())) return chain.proceed();
            long start; boolean concurrent; String call;
            synchronized(this) { manualWriters++; start=attempts; concurrent=writing; call=active; }
            Boolean value=null;
            try {
                Object result=chain.proceed();
                if (Boolean.TRUE.equals(result)) value=(Boolean)chain.getArg(0);
                return result;
            } finally {
                synchronized(this) {
                    manualWriters--;
                    if (value!=null && (call!=null || !receipt().isEmpty() || concurrent || start!=attempts)) {
                        explicit=value; explicitCall=call; correctOverlap |= concurrent || start!=attempts;
                    }
                    trigger();
                }
            }
        });
        try { collect.invoke(aggregate.get(null),observer,completion); }
        finally { trigger(); } // Also recover a pending restore if binding the collector fails.
    }
    private Object proxy(Class<?> iface, InvocationHandler target) {
        return Proxy.newProxyInstance(loader,new Class<?>[]{iface},(p,m,args) -> {
            if (m.getDeclaringClass() != Object.class) return target.invoke(p,m,args);
            switch(m.getName()) {
                case "hashCode": return System.identityHashCode(p);
                case "equals": return p == args[0];
                default: return "Knot LINE call observer";
            }
        });
    }
    private synchronized void onState(String callId) {
        if (!Objects.equals(active,callId)) { active=callId; trigger(); }
    }
    private synchronized void trigger() { changes++; failures=0; schedule(0); }
    private void schedule(long seconds) {
        if (next!=null) next.cancel(false);
        next=worker.schedule(this::reconcile,seconds,TimeUnit.SECONDS);
    }
    private void reconcile() {
        long revision; String call, manualCall; Boolean manual; boolean overlap;
        synchronized(this) {
            if (manualWriters!=0) return;
            revision=changes; call=active; manual=explicit; manualCall=explicitCall; overlap=correctOverlap;
            attempts++; writing=true;
        }
        try {
            if (!Objects.equals(lastProcessed,call)) { policy.newCall(); lastProcessed=call; }
            if (manual!=null) {
                policy.userChanged(manual,overlap);
                if (!Objects.equals(manualCall,call)) policy.newCall();
                synchronized(this) { if (revision==changes) { explicit=null; correctOverlap=false; } }
            }
            synchronized(this) { if (revision!=changes) return; }
            policy.reconcile(call!=null && Main.options.find(CallRingOption.KEY).enabled);
        } catch(Exception | LinkageError failure) {
            synchronized(this) {
                if (revision==changes) {
                    if (failures==0) Knot.log("Knot: Incoming call setting update pending");
                    schedule(Math.min(60,1L<<Math.min(6,failures++)));
                }
            }
        } finally { synchronized(this) { writing=false; } }
    }
}
