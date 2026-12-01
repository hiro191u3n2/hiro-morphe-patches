package app.zipper.knot;
import android.content.Context;
public class LineVersion {
    public static Config get(){return null;}
    public static String getVersionName(Context ctx){return null;}
    public static class Config {
        public EventBus eventBus; public Services services; public PermanentHideChat permanentHideChat;
        public static class EventBus {public String busClass, providerField, methodPost;}
        public static class Services {public String locatorClass, methodLocate;}
        public static class PermanentHideChat {public String updateViewEventClass, updateViewEventChatList;}
    }
}
