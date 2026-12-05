package app.hiro.copysms;

/** Rules applied only after Android delivers the source SMS or notification. */
public final class DeliveryRules {
    private DeliveryRules() {}

    public static boolean expedite(int sdk) {
        // Older Android versions keep the original scheduling policy. In particular,
        // pre-31 WorkManager requires a foreground notification for expedited work.
        return sdk >= 37;
    }

    public static String sourceForWorker(String packageName, boolean isSms) {
        // SMS is the transport, not necessarily an installed messaging app. Keep the
        // independently supplied SMS origin for ignore rules and history. "SMS" is
        // a display label, not the package name of some other installed application.
        if (isSms && (packageName == null || packageName.trim().isEmpty())) return "SMS";
        return packageName;
    }
}
