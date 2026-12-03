package app.zipper.knot;
public class SettingsStore {
    static String stored="";
    public static String getString(String key,String d){return stored;}
    public static void save(String key,String value){stored=value;}
    public static boolean get(String key,boolean d){return d;}
    public static android.content.Context getContext(){return null;}
}
