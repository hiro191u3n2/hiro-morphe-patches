package app.hiro.copysms;

/** Rules applied only after Android delivers the source SMS or notification. */
public final class DeliveryRules {
    private DeliveryRules() {}

    public static boolean expedite(int sdk) {
        // Older Android versions keep the original scheduling policy. In particular,
        // pre-31 WorkManager requires a foreground notification for expedited work.
        return sdk >= 37;
    }

    /** Keep a missing SMS address distinct from a localized display name while grouping PDUs. */
    public static String unknownOriginKey(android.content.Context context, int displayResource) {
        return android.os.Build.VERSION.SDK_INT >= 37 ? null : context.getString(displayResource);
    }

    public static String sourceForWorker(String packageName, boolean isSms) {
        // SMS is the transport, not necessarily an installed messaging app. Keep the
        // independently supplied SMS origin for ignore rules and history. "SMS" is
        // a display label, not the package name of some other installed application.
        if (isSms && (packageName == null || packageName.trim().isEmpty())) return "SMS";
        return packageName;
    }
}
