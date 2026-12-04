package app.hiro.clocknext;

import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.Space;
import android.widget.TextView;

/** The duration picker and live countdown on the alarm list. */
final class CountdownPanel {
    final Page page;
    private final boolean settingsScreen;
    final LinearLayout card;
    final Handler handler = new Handler(Looper.getMainLooper());
    Countdown timer;
    NumberPicker hours, minutes, seconds;
    private TextView remaining;
    private android.widget.Switch overlayToggle, vibrationToggle;
    private Bundle restoredState;
    private boolean visible, requestedFire;
    private final Runnable tick = this::tick;

    CountdownPanel(Page page, Bundle restoredState, boolean settingsScreen) {
        this.page = page;
        this.settingsScreen = settingsScreen;
        this.restoredState = restoredState;
        card = new LinearLayout(page);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(page.bg(Page.DARK, 18));
        card.setPadding(page.dp(12), page.dp(16), page.dp(12), page.dp(12));
        card.setFocusableInTouchMode(true);
    }

    void attach() {
        if (card.getParent() != null) ((ViewGroup) card.getParent()).removeView(card);
        page.body.addView(card, -1, -2);
        visible = true;
        refresh(false);
    }

    void hide() {
        visible = false;
        handler.removeCallbacks(tick);
    }

    long draft() {
        if (hours == null) return -1;
        hours.clearFocus(); minutes.clearFocus(); seconds.clearFocus();
        return ((hours.getValue() * 60L + minutes.getValue()) * 60 + seconds.getValue()) * 1000;
    }

    void saveDraft(Bundle state) {
        if (hours == null || timer == null) return;
        state.putLong("timerDraft",draft());
        state.putLong("timerDraftGeneration",timer.generation);
        state.putInt("timerDraftPhase",timer.phase);
        state.putLong("timerDraftDuration",timer.duration);
    }

    void refresh(boolean force) {
        Countdown next = Countdown.read(page);
        if (!force && timer != null && next.phase == timer.phase && next.generation == timer.generation &&
                next.deadline == timer.deadline && next.duration == timer.duration) {
            overlayToggle.setChecked(CountdownOverlay.enabled(page));
            vibrationToggle.setChecked(next.vibrate);
            timer = next;
            if (next.phase == Countdown.RUNNING) tick();
            return;
        }
        long draft = -1;
        if (restoredState != null && restoredState.getLong("timerDraftGeneration",-1) == next.generation &&
                restoredState.getInt("timerDraftPhase",-1) == next.phase &&
                restoredState.getLong("timerDraftDuration",-1) == next.duration) {
            draft = restoredState.getLong("timerDraft",-1);
        }
        restoredState = null;
        timer = next;
        requestedFire = false;
        handler.removeCallbacks(tick);
        card.removeAllViews();
        hours = minutes = seconds = null;
        remaining = null;
        if (!settingsScreen) {
            TextView heading = page.label("カウントダウン", 19, Page.WHITE);
            heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            card.addView(heading);
        }
        overlayToggle = new android.widget.Switch(page);
        overlayToggle.setText("残り時間を右上に表示");
        overlayToggle.setTextColor(Page.WHITE);
        overlayToggle.setMinHeight(page.dp(48));
        overlayToggle.setChecked(CountdownOverlay.enabled(page));
        overlayToggle.setOnClickListener(v -> {
            boolean show = overlayToggle.isChecked();
            Timetable.prefs(page).edit().putBoolean(CountdownOverlay.PREFERENCE, show).apply();
            if (show && !android.provider.Settings.canDrawOverlays(page)) {
                page.launchSettings(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + page.getPackageName())));
            }
            overlayToggle.setChecked(CountdownOverlay.enabled(page));
            CountdownOverlay.sync(page, Countdown.read(page));
            Timetable.notifyScreens(page, true);
        });
        card.addView(overlayToggle, -1, -2);
        vibrationToggle = page.vibrationSwitch(timer.vibrate);
        vibrationToggle.setOnClickListener(v -> Countdown.setVibration(page, vibrationToggle.isChecked()));
        card.addView(vibrationToggle, -1, -2);
        if (timer.phase == Countdown.IDLE) {
            showPicker(draft >= 0 ? draft : timer.duration);
        } else {
            String status = timer.phase == Countdown.RUNNING ? "残り時間" :
                    timer.phase == Countdown.PAUSED ? "一時停止中" : "時間になりました";
            TextView caption = page.label(status, 14, Page.GRAY);
            caption.setGravity(Gravity.CENTER);
            caption.setPadding(0, page.dp(14), 0, 0);
            card.addView(caption);
            remaining = page.label(Countdown.format(timer.left()), 42, Page.MINT);
            remaining.setGravity(Gravity.CENTER);
            remaining.setFontFeatureSettings("tnum");
            remaining.setPadding(0, 0, 0, page.dp(12));
            card.addView(remaining);
        }
        LinearLayout actions = row();
        if (timer.phase == Countdown.RINGING) {
            addButton(actions, "停止", true, () -> {
                Countdown active=Countdown.read(page);
                if (active.phase==Countdown.RINGING && active.ringing==next.ringing && !active.dismiss(page,next.ringing))
                    page.message("停止を保存できませんでした");
                refresh(true);
            });
        } else {
            addButton(actions, "リセット", false, () -> {
                Countdown active=Countdown.read(page);
                if(matches(active,next) && !active.reset(page))page.message("リセットを保存できませんでした");
                refresh(true);
            });
            String title = timer.phase == Countdown.RUNNING ? "一時停止" :
                    timer.phase == Countdown.PAUSED ? "再開" : "開始";
            addButton(actions, title, true, () -> startOrPause(next));
        }
        if (settingsScreen && (timer.phase == Countdown.RUNNING || timer.phase == Countdown.PAUSED)) {
            showPicker(draft >= 0 ? draft : timer.duration);
            card.addView(page.actionButton("この時間で再スタート", true, () -> restart(next)), -1, -2);
        }
        if (timer.phase == Countdown.RUNNING) tick();
    }

    private boolean matches(Countdown active, Countdown shown) {
        return active.phase==shown.phase && active.generation==shown.generation;
    }

    private void restart(Countdown shown) {
        Countdown active = Countdown.read(page);
        if (!matches(active,shown)) { refresh(true); return; }
        try {
            if (!active.restart(page, draft())) {
                page.message(active.phase==Countdown.RUNNING && active.left()==0 ?
                        "時間になりました。停止してから新しいタイマーを開始してください" : "1秒以上の時間を指定してください");
                return;
            }
        } catch (SecurityException | IllegalStateException denied) {
            page.message("カウントダウンを予約できませんでした");
            return;
        }
        refresh(true);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(page);
        row.setGravity(Gravity.CENTER);
        card.addView(row, -1, -2);
        return row;
    }

    private void showPicker(long millis) {
        LinearLayout wheels = row();
        wheels.setPadding(0, page.dp(10), 0, 0);
        int total = (int) (millis / 1000);
        hours = wheel(wheels, "時間", 99, total / 3600);
        separator(wheels);
        minutes = wheel(wheels, "分", 59, total / 60 % 60);
        separator(wheels);
        seconds = wheel(wheels, "秒", 59, total % 60);
        LinearLayout presets = row();
        for (int value : new int[] {10, 15, 30}) {
            addButton(presets, value + "分", false, () -> {
                card.requestFocus();
                hours.setValue(0); minutes.setValue(value); seconds.setValue(0);
            });
        }
    }

    private NumberPicker wheel(LinearLayout row, String unit, int max, int value) {
        LinearLayout column = new LinearLayout(page);
        column.setGravity(Gravity.CENTER);
        column.setOrientation(LinearLayout.VERTICAL);
        row.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
        TextView caption = page.label(unit, 13, Page.GRAY);
        caption.setGravity(Gravity.CENTER);
        column.addView(caption);
        NumberPicker picker = page.timeWheel(unit, max, value, 36);
        picker.setTextColor(Page.MINT);
        picker.setSelectionDividerHeight(0);
        column.addView(picker, -1, page.dp(122));
        return picker;
    }

    private void separator(LinearLayout row) {
        TextView colon = page.label(":", 24, Page.GRAY);
        colon.setPadding(0, page.dp(16), 0, 0);
        colon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(colon);
    }

    private void addButton(LinearLayout row, String text, boolean primary, Runnable action) {
        if (row.getChildCount() > 0) row.addView(new Space(page), page.dp(5), 1);
        Button button = page.actionButton(text, primary, action);
        if (!primary) {
            button.setTextSize(15);
            android.graphics.drawable.RippleDrawable ripple = new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x3300d9b2), page.bg(0xff293234, 18), null);
            button.setBackgroundTintList(null);
            button.setBackground(new android.graphics.drawable.InsetDrawable(ripple, 0, page.dp(4), 0, page.dp(4)));
        }
        row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void startOrPause(Countdown shown) {
        Countdown active = Countdown.read(page);
        if (!matches(active,shown)) { refresh(true); return; }
        if (active.phase == Countdown.RUNNING) {
            if(!active.pause(page))page.message("一時停止を保存できませんでした");
        } else {
            try {
                if (!active.start(page, active.phase == Countdown.PAUSED ? active.remaining : draft())) {
                    page.message("1秒以上の時間を指定してください");
                    return;
                }
            } catch (SecurityException | IllegalStateException denied) {
                page.message("カウントダウンを予約できませんでした");
                return;
            }
        }
        refresh(true);
    }

    private void tick() {
        handler.removeCallbacks(tick);
        if (!visible || timer.phase != Countdown.RUNNING) return;
        long left = timer.left();
        remaining.setText(Countdown.format(left));
        if (left > 0) handler.postDelayed(tick, (left - 1) % 1000 + 1);
        else if (!requestedFire) {
            requestedFire = true;
            timer.requestExpiry(page);
        }
    }
}
