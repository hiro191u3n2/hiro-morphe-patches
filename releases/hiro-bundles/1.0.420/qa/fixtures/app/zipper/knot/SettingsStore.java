package app.zipper.knot;
import android.content.Context;
import org.json.JSONObject;
public class SettingsStore {
    static Context ctx;
    static JSONObject history;
    static int saves;
    static boolean enabled=true;
    public static Context getContext(){return ctx;}
    public static boolean get(String k,boolean def){return enabled;}
    public static JSONObject loadReadHistory(){return history;}
    public static void saveReadHistory(JSONObject h){history=h; saves++;}
}
