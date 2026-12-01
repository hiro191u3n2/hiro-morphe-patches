package app.zipper.knot;

/** Reconciled on one worker. The durable receipt is committed before changing a LINE account setting. */
final class CallRingPolicy {
    interface Settings {
        String account() throws Exception;
        String receipt();
        void receipt(String account) throws Exception;
        boolean incoming() throws Exception;
        boolean incoming(boolean allow) throws Exception;
    }
    final Settings settings;
    private boolean applied;
    private boolean skipCurrentCall;
    CallRingPolicy(Settings settings) { this.settings = settings; }
    void newCall() { skipCurrentCall = false; }
    void userChanged(boolean allow, boolean overlapped) throws Exception {
        // A write already in progress could have finished after the user's own write.
        if (overlapped && !settings.incoming(allow)) throw new IllegalStateException("Manual setting pending");
        settings.receipt("");
        applied = false;
        skipCurrentCall = true;
    }
    void reconcile(boolean connected) throws Exception {
        String owner = settings.receipt();
        if (!connected && owner.isEmpty()) { applied = false; return; }
        if (connected && skipCurrentCall) return;
        String account = settings.account();
        if (account == null || account.isEmpty()) throw new IllegalStateException("Account not ready");
        if (!owner.isEmpty() && !owner.equals(account)) return;
        if (connected) {
            if (applied && !owner.isEmpty()) return;
            if (owner.isEmpty()) {
                if (!settings.incoming()) { skipCurrentCall = true; return; }
                settings.receipt(account);
            }
            if (!settings.incoming(false)) throw new IllegalStateException("Disable pending");
            applied = true;
        } else {
            // Explicitly resync after a crash even if the local cache already reads true.
            if (!settings.incoming(true)) throw new IllegalStateException("Restore pending");
            settings.receipt("");
            applied = false;
        }
    }
}
