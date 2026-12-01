package app.zipper.knot;
import android.content.Context;
import org.json.JSONObject;
public class SettingsStore {
    public static Context getContext(){return null;}
    public static boolean get(String key, boolean fallback){return fallback;}
    public static JSONObject loadReadHistory(){return null;}
    public static void saveReadHistory(JSONObject value){}
}
