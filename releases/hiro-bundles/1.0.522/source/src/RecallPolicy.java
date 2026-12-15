package app.zipper.knot;
import java.util.*;
import app.zipper.knot.utils.LineDBUtils;

/** Observe only confirmed LINE operations, before Knot replaces their fields. */
public final class RecallPolicy {
    // No persistence. This covers immediate conversion callbacks lacking a sender.
    private static final Set<String> confirmed = Collections.newSetFromMap(
        new LinkedHashMap<String,Boolean>() {
            protected boolean removeEldestEntry(Map.Entry<String,Boolean> e) { return size()>128; }
        });
    private static String token(Object val) {return val instanceof Enum ? ((Enum<?>)val).name() : String.valueOf(val);}
    private static boolean valid(String id) {
        if(id==null || id.length()==0 || id.length()>24) return false;
        for(int i=0;i<id.length();i++) if(id.charAt(i)<'0'||id.charAt(i)>'9') return false;
        return !id.equals("0");
    }
    public static boolean nativeOperation(Object operation,LineVersion.Config config,String id) {
        try {
            if(!valid(id) || !RecallOptions.enabled(RecallOptions.OWN)) return false;
            LineVersion.Config.Unsend u=config.unsend;
            if(!"DESTROY_MESSAGE".equals(token(Reflect.getObjectField(operation,u.operationTypeField)))) return false;
            Object p3=Reflect.getObjectField(operation,u.operationParam3Field);
            // kk8.a1.b maps strictly positive param3 to SILENT. NO_MARK is not SILENT.
            if(!(p3 instanceof String) || Integer.parseInt((String)p3)<=0) return false;
            synchronized(confirmed) {confirmed.add(id);}
            return true;
        } catch(Throwable ignored) {return false;}
    }
    public static boolean nativeMap(Object message, String id, Map<?,?> values) {
        try {
            Object silent=values.get("SILENTLY_UNSENT");
            return ("1".equals(silent)||"true".equalsIgnoreCase(String.valueOf(silent))) && self(message,id);
        } catch(Throwable ignored) { return false; }
    }
    public static boolean nativeType(Object message,String id,Object type) {
        try { return "UNSENT_SILENT".equals(token(type)) && self(message,id); }
        catch(Throwable ignored) {return false;}
    }
    private static boolean self(Object msg,String id) throws Throwable {
        if(!valid(id) || !RecallOptions.enabled(RecallOptions.OWN)) return false;
        synchronized(confirmed) { if(confirmed.contains(id)) return true; }
        // Sender field is verified only for 26.19.2. Never treat a missing MID as self.
        if(!"hi8.i".equals(msg.getClass().getName())) return false;
        Object from=Reflect.getObjectField(msg,"e");
        return from instanceof String && ((String)from).length()>0 && from.equals(LineDBUtils.getMyMid());
    }
}
