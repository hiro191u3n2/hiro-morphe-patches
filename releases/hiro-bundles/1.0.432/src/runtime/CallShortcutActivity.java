package app.zipper.knot;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.os.Bundle;

public final class CallShortcutActivity extends Activity {
    static final String TOKEN = "app.zipper.knot.extra.CALL_SHORTCUT_ID";
    private static final int STOCK_REQUEST = 17;

    @Override protected void onCreate(Bundle savedState) {
        boolean run = CallShortcut.RUN.equals(getIntent().getAction());
        setTheme(run ? android.R.style.Theme_NoDisplay : android.R.style.Theme_DeviceDefault_Dialog_Alert);
        super.onCreate(savedState);
        if (run) {
            if (savedState == null) runShortcut(this);
            finish();
            overridePendingTransition(0, 0);
            return;
        }
        if (savedState != null && savedState.getBoolean("stockPicker")) {
            stockPicker = true;
            return;
        }
        // All other launchers retain LINE's normal contact shortcut picker.
        if (!"com.samsung.android.sidegesturepad".equals(getCallingPackage())) {
            openStockPicker();
            return;
        }
        new AlertDialog.Builder(this).setTitle("LINE ショートカット")
                .setItems(new String[] {CallShortcut.label(), "LINE標準のショートカット"}, (dialog, choice) -> {
                    if (choice == 0) returnShortcut(); else openStockPicker();
                }).setOnCancelListener(dialog -> finish()).show();
    }

    private boolean stockPicker;
    private void openStockPicker() {
        stockPicker = true;
        Intent intent = new Intent(Intent.ACTION_CREATE_SHORTCUT).setClassName(this, CallShortcut.CREATOR)
                .putExtra(CallShortcut.STOCK, true);
        startActivityForResult(intent, STOCK_REQUEST);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("stockPicker", stockPicker);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == STOCK_REQUEST) { setResult(result, data); finish(); }
    }

    static void runShortcut(Activity activity) {
        try {
            if (CallShortcut.enabled() && ShortcutRegistration.authorized(activity, activity.getIntent()))
                ConnectedLineCall.end(activity.getApplicationContext(), activity.getClassLoader());
        } catch (ReflectiveOperationException | android.app.PendingIntent.CanceledException | RuntimeException | LinkageError e) {
            Knot.log("Knot: call shortcut unavailable", e);
        }
    }

    private void returnShortcut() {
        ShortcutInfo info = ShortcutRegistration.build(this);
        Intent run = info.getIntent();
        int icon = getApplicationInfo().icon;
        ShortcutManager manager = getSystemService(ShortcutManager.class);
        Intent result = null;
        if (manager != null) {
            try { result = manager.createShortcutResultIntent(info); }
            catch (IllegalStateException | SecurityException ignored) { /* The legacy picker uses the extras below. */ }
        }
        if (result == null) result = new Intent();
        result.putExtra(Intent.EXTRA_SHORTCUT_NAME, CallShortcut.label());
        result.putExtra(Intent.EXTRA_SHORTCUT_INTENT, run);
        result.putExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE, Intent.ShortcutIconResource.fromContext(this, icon));
        setResult(RESULT_OK, result);
        finish();
    }
}
