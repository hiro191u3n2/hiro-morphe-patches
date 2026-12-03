package app.zipper.knot;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.media.AudioAttributes;
import java.util.Map;
import java.lang.reflect.*;
import java.util.List;
import app.zipper.knot.utils.ModuleResources;

public final class CallEndTone {
    private static final String KEY = "hiro_line_call_end_tone";
    private static final int LABEL = -42801;
    private static final String ANSWER = "hiro_line_outgoing_answer_vibration";
    private static final String END = "hiro_line_connected_end_vibration";
    private static final int VIB_LABEL = -42911;
    private static boolean installed;
    public static void register(List<KnotConfig.Item> items) {
        items.add(new KnotConfig.Item(KEY, LABEL, LABEL - 1, true, KnotConfig.Category.NOTIFICATION, R.string.sec_call));
        items.add(new KnotConfig.Item(ANSWER, VIB_LABEL, VIB_LABEL-1, true, KnotConfig.Category.NOTIFICATION, R.string.sec_call));
        items.add(new KnotConfig.Item(END, VIB_LABEL-2, VIB_LABEL-3, true, KnotConfig.Category.NOTIFICATION, R.string.sec_call));
    }
    public static String customText(int id) {
        if (id <= VIB_LABEL && id >= VIB_LABEL-3) {
            String lang=ModuleResources.language();
            String[] labels;
            if (lang!=null && lang.startsWith("en")) labels=new String[]{"Vibrate when answered","One short pulse when the other person answers your call.","Vibrate when a call ends","Two short pulses when a connected call ends."};
            else if(lang!=null && lang.startsWith("zh")) labels=new String[]{"對方接聽時震動","對方接聽撥出的通話時短震一次。","通話結束時震動","已接通的通話結束時短震兩次。"};
            else labels=new String[]{"相手が通話に出た時に振動","発信した1対1の通話に相手が応答すると短く1回振動します。","通話が切れた時に振動","つながった1対1の通話が終了すると短く2回振動します。"};
            return labels[VIB_LABEL-id];
        }
        if (id != LABEL && id != LABEL - 1) return null;
        String lang = ModuleResources.language();
        if (lang != null && lang.startsWith("en")) return id == LABEL ? "Call end tone" : "Play a short tone locally when a connected LINE call ends.";
        if (lang != null && lang.startsWith("zh")) return id == LABEL ? "通話結束提示音" : "已接通的 LINE 通話結束時，在本機播放短音。";
        return id == LABEL ? "通話終了音を鳴らす" : "つながったLINE通話が終了したとき、自分の端末で短い音を1回鳴らします。";
    }
    static final class State {
        private boolean connected;
        boolean update(boolean live, boolean idle) {
            if (live) connected = true;
            if (!idle) return false;
            boolean ended = connected;
            connected = false;
            return ended;
        }
    }
    public static synchronized void install(LoadParam host) {
        if (installed || !host.packageName.equals(host.processName)) return;
        Context context = SettingsStore.getContext();
        String version = LineVersion.getVersionName(context);
        String flow, connected, empty, unit;
        switch (version == null ? "" : version) {
            case "26.19.2":
                flow="yj7.n"; connected="mi7.c$a"; empty="qm8.j"; unit="lm8.j0"; break;
            case "26.19.1": case "26.19.0":
                flow="yj7.n"; connected="mi7.c$a"; empty="qm8.i"; unit="lm8.i0"; break;
            case "26.18.2":
                flow="ur7.n"; connected="iq7.c$a"; empty="pu8.h"; unit="ku8.i0"; break;
            case "26.17.1":
                flow="qr7.n"; connected="eq7.c$a"; empty="su8.i"; unit="nu8.i0"; break;
            case "26.15.1":
                flow="io7.n"; connected="wm7.c$a"; empty="op8.i"; unit="ip8.i0"; break;
            default: return;
        }
        Handler main = new Handler(Looper.getMainLooper());
        installed = true;
        main.post(() -> {
            try { subscribe(host.classLoader, flow, connected, empty, unit, main, "26.19.2".equals(version)); }
            catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                synchronized (CallEndTone.class) { installed = false; }
                Knot.log("Knot: call end state unavailable", e);
            }
        });
    }

    private static void subscribe(ClassLoader loader, String owner, String connectedName, String emptyName,
                                  String unitName, Handler main, boolean hapticsSupported) throws ReflectiveOperationException {
        Class<?> connected = loader.loadClass(connectedName);
        Class<?> idle = loader.loadClass(connectedName.substring(0, connectedName.length()-1) + "c");
        Class<?> continuation = loader.loadClass("kotlin.coroutines.Continuation");
        Object empty = constant(loader.loadClass(emptyName), "a"), unit = constant(loader.loadClass(unitName), "a");
        Field flow = loader.loadClass(owner).getDeclaredField("c");
        flow.setAccessible(true);
        for (Method collect : flow.getType().getMethods()) {
            if (!collect.getName().equals("collect") || collect.getParameterCount() != 2 ||
                    collect.getParameterTypes()[1] != continuation) continue;
            collect.setAccessible(true);
            State state = new State();
            CallVibration edges = new CallVibration();
            Directions directions = hapticsSupported ? Directions.tryLoad(loader, owner, connected) : null;
            Object sink = proxy(loader, collect.getParameterTypes()[0], (p, method, args) -> {
                if (!method.getName().equals("emit")) throw new UnsupportedOperationException(method.getName());
                if (state.update(connected.isInstance(args[0]), idle.isInstance(args[0])) && Main.options.find(KEY).enabled)
                    main.post(() -> play(main));
                if (directions != null) {
                    try {
                        Object event=args[0];
                        boolean live=connected.isInstance(event), ended=idle.isInstance(event);
                        String id=live ? (String)directions.id.get(event) : null;
                        boolean free=live && "FREE_CALL".equals(((Enum<?>)directions.service.get(event)).name());
                        int edge=edges.update(id,free,live,ended,free && directions.outgoing(id));
                        if((edge & CallVibration.END)!=0 && Main.options.find(END).enabled) vibrate(false);
                        if((edge & CallVibration.ANSWER)!=0 && Main.options.find(ANSWER).enabled) vibrate(true);
                    } catch(ReflectiveOperationException | RuntimeException e) {Knot.log("Knot: call vibration unavailable",e);}
                }
                return unit;
            });
            Object completion = proxy(loader, continuation, (p, method, args) -> {
                if (method.getName().equals("getContext")) return empty;
                if (method.getName().equals("resumeWith")) return null;
                throw new UnsupportedOperationException(method.getName());
            });
            collect.invoke(flow.get(null), sink, completion);
            return;
        }
        throw new NoSuchMethodException("LINE StateFlow.collect");
    }
    // The global call state supplies the session ID; the active session supplies its direction.
    static final class Directions {
        final Field sessions, info, id, service;
        final Method callId;
        final Class<?> outgoingType;
        Directions(ClassLoader cl,String registry,Class<?> connected) throws ReflectiveOperationException {
            sessions=field(cl.loadClass(registry),"a"); info=field(cl.loadClass("yj7.c"),"b");
            id=field(connected,"a");service=field(connected,"b");
            callId=info.getType().getDeclaredMethod("t");callId.setAccessible(true);
            outgoingType=cl.loadClass("com.linecorp.voip2.access.connect.VoIPFreeCallOutgoingConnectInfo");
        }
        static Field field(Class<?> c,String name) throws ReflectiveOperationException {
            Field f=c.getDeclaredField(name);f.setAccessible(true);return f;
        }
        static Directions tryLoad(ClassLoader cl,String registry,Class<?> connected) {
            try{return new Directions(cl,registry,connected);}
            catch(ReflectiveOperationException | RuntimeException e){Knot.log("Knot: call direction unavailable",e);return null;}
        }
        boolean outgoing(String id) throws ReflectiveOperationException {
            if(id==null)return false;
            for(Object session:((Map<?,?>)sessions.get(null)).values()){
                Object connection=info.get(session);
                if(outgoingType.isInstance(connection) && id.equals(callId.invoke(connection)))return true;
            }
            return false;
        }
    }
    private static void vibrate(boolean answer) {
        Vibrator motor=(Vibrator)SettingsStore.getContext().getSystemService(Context.VIBRATOR_SERVICE);
        if(motor==null || !motor.hasVibrator())return;
        VibrationEffect effect=answer ? VibrationEffect.createOneShot(90,VibrationEffect.DEFAULT_AMPLITUDE)
            : VibrationEffect.createWaveform(new long[]{0,65,85,65},-1);
        motor.vibrate(effect,new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build());
    }
    private static Object constant(Class<?> owner, String name) throws ReflectiveOperationException {
        Field f = owner.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(null);
    }
    private static Object proxy(ClassLoader loader, Class<?> iface, InvocationHandler handler) {
        return Proxy.newProxyInstance(loader, new Class<?>[]{iface}, (p,m,args) -> {
            if (m.getDeclaringClass() != Object.class) return handler.invoke(p,m,args);
            switch(m.getName()) {
                case "hashCode": return System.identityHashCode(p);
                case "equals": return p == args[0];
                default: return "Knot call end tone observer";
            }
        });
    }
    private static void play(Handler main) {
        try {
            ToneGenerator tone = new ToneGenerator(AudioManager.STREAM_VOICE_CALL, 55);
            try { tone.startTone(ToneGenerator.TONE_PROP_ACK, 150); }
            finally { main.postDelayed(tone::release, 300); }
        } catch (RuntimeException e) { Knot.log("Knot: call end tone unavailable", e); }
    }
}
