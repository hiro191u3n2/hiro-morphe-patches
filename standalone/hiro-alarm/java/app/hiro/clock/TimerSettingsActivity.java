package app.hiro.clock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;

/** Timer controls opened directly from the floating countdown. */
public final class TimerSettingsActivity extends Page {
    private CountdownPanel countdown;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) { countdown.refresh(false); }
    };

    static Intent open(Context c) {
        return new Intent(c, TimerSettingsActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        page("タイマー設定");
        countdown = new CountdownPanel(this, state == null ? -1 : state.getLong("timerDraft", -1), true);
    }

    @Override protected void onResume() {
        super.onResume();
        registerReceiver(changes, new IntentFilter("app.hiro.clock.CHANGED"), RECEIVER_NOT_EXPORTED);
        CountdownOverlay.sync(this, Countdown.read(this));
        countdown.attach();
    }

    @Override protected void onPause() {
        unregisterReceiver(changes);
        countdown.hide();
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putLong("timerDraft", countdown.draft());
    }
}
