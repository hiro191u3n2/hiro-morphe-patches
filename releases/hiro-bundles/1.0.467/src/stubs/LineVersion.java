package app.zipper.knot;
public final class LineVersion {
    public static native String getVersionName(android.content.Context context);
    public static class Config {
        public NotificationFix notificationFix;
        public static class NotificationFix {
            public String lineFcmServiceClass, firebaseRemoteMessageClass, firebaseMessagingServiceClass, lineFcmDispatchMethod;
        }
    }
}
