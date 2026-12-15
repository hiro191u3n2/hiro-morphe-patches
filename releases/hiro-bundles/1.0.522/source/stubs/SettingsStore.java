package app.zipper.knot;
public class SettingsStore {
    public static final java.util.Map<String,Boolean> settings=new java.util.HashMap<>();
    public static boolean get(String k,boolean d) { return settings.containsKey(k)?settings.get(k):d; }
}
