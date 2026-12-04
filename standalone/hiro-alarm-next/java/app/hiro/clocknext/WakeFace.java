package app.hiro.clocknext;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** The same timed-alarm controls are used in the activity and its screen-off fallback. */
final class WakeFace extends ScrollView {
    private static final int WHITE = 0xfffaf7ff, LILAC = 0xffd7c9eb;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M月d日（E）", Locale.JAPANESE);
    private final Alarm alarm;
    private final Button retry;
    private final TextView musicStatus;

    WakeFace(Context context, Alarm alarm, Runnable onStop, Runnable retryMusic) {
        super(context);
        this.alarm = alarm;
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff100c19, 0xff21172e, 0xff3b2d4a}));
        setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });

        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout body = column();
        body.setPadding(dp(16), dp(wide ? 10 : 24), dp(16), dp(wide ? 10 : 28));
        body.setGravity(wide ? Gravity.CENTER : Gravity.CENTER_HORIZONTAL);
        if (wide) body.setOrientation(LinearLayout.HORIZONTAL);
        addView(body, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout clock = column(), actions = column();
        if (wide) {
            body.addView(clock, new LinearLayout.LayoutParams(0, -2, 1));
            body.addView(actions, new LinearLayout.LayoutParams(0, -2, 1));
        } else {
            body.addView(new Space(context), new LinearLayout.LayoutParams(1, 0, 0.30f));
            body.addView(clock, -1, -2);
            body.addView(new Space(context), new LinearLayout.LayoutParams(1, 0, 0.70f));
            body.addView(actions, -1, -2);
        }

        TextView heading = text("アラーム", 15, LILAC);
        heading.setLetterSpacing(0.14f);
        clock.addView(heading);
        var when = Instant.ofEpochMilli(alarm.firedAt()).atZone(ZoneId.systemDefault());
        TextView time = text(CLOCK.format(when), 82, WHITE);
        time.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        time.setFontFeatureSettings("tnum");
        time.setLetterSpacing(-0.04f);
        time.setSingleLine();
        time.setAutoSizeTextTypeUniformWithConfiguration(32, 82, 1, TypedValue.COMPLEX_UNIT_SP);
        clock.addView(time, -1, dp(wide ? 90 : 106));
        clock.addView(text(DATE.format(when), 18, LILAC));

        if (!alarm.playlist.isEmpty()) {
            TextView music = text("Apple Music  ·  " + alarm.playlist, 14, LILAC);
            music.setPadding(dp(6), dp(16), dp(6), 0);
            music.setMaxLines(2);
            music.setEllipsize(TextUtils.TruncateAt.END);
            clock.addView(music, -1, -2);
        }
        musicStatus = text("", 14, LILAC);
        clock.addView(musicStatus);
        retry = button("登録曲を再生", 15, WHITE, retryMusic);
        retry.setBackground(ripple(shape(0xff41334e, 24)));
        clock.addView(retry, -2, -2);
        setMusicFailure(null);

        FrameLayout halo = new FrameLayout(context);
        GradientDrawable glow = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x748e77b2, 0x457c679d, 0x007c679d});
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientRadius(dp(54));
        halo.setBackground(glow);
        // Reserve the button's whole upward travel, including on short or scrollable screens.
        FrameLayout track = new FrameLayout(context);
        actions.addView(track, dp(110), dp(174));
        track.addView(halo, new FrameLayout.LayoutParams(dp(110), dp(110), Gravity.BOTTOM));
        Button stop = button("停止", 13, WHITE, onStop);
        SpannableString mark = new SpannableString("↑\n停止");
        mark.setSpan(new RelativeSizeSpan(2.35f), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        stop.setText(mark);
        stop.setContentDescription("アラームを停止");
        stop.setPadding(0, 0, 0, 0);
        GradientDrawable disc = shape(0xff2a2036, 48);
        disc.setStroke(dp(1), 0xff9c85af);
        stop.setBackground(ripple(disc));
        halo.addView(stop, new FrameLayout.LayoutParams(dp(80), dp(80), Gravity.CENTER));

        TextView hint = text("上にスワイプして停止", 15, LILAC);
        hint.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        actions.addView(hint);
        enableStopSwipe(stop, halo, hint);
    }

    private void enableStopSwipe(Button stop, View halo, TextView hint) {
        final int threshold = dp(56), travel = dp(64);
        // Touch requires a swipe. The native button click remains available to TalkBack and keyboards.
        stop.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private boolean tracking;

            @Override public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        halo.animate().cancel();
                        halo.setTranslationY(0);
                        downX = event.getRawX();
                        downY = event.getRawY();
                        float x = event.getX() - stop.getWidth() / 2f;
                        float y = event.getY() - stop.getHeight() / 2f;
                        tracking = Math.hypot(x, y) <= Math.min(stop.getWidth(), stop.getHeight()) / 2f;
                        stop.setPressed(tracking);
                        if (tracking) stop.getParent().requestDisallowInterceptTouchEvent(true);
                        break;
                    case MotionEvent.ACTION_MOVE:
                    case MotionEvent.ACTION_UP:
                        if (!tracking) break;
                        float rise = downY - event.getRawY();
                        float sideways = Math.abs(event.getRawX() - downX);
                        boolean ready = rise >= threshold && rise > sideways * 1.25f;
                        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                            reset();
                            if (ready) stop.performClick();
                        } else {
                            halo.setTranslationY(-Math.min(travel, Math.max(0, rise)));
                            hint.setText(ready ? "指を離して停止" : "上にスワイプして停止");
                        }
                        break;
                    case MotionEvent.ACTION_POINTER_DOWN:
                    case MotionEvent.ACTION_CANCEL:
                        reset();
                        break;
                }
                return true;
            }

            private void reset() {
                tracking = false;
                stop.setPressed(false);
                stop.getParent().requestDisallowInterceptTouchEvent(false);
                halo.animate().translationY(0).setDuration(120).start();
                hint.setText("上にスワイプして停止");
            }
        });
    }

    void setMusicFailure(String reason) {
        boolean failed = reason != null && !alarm.playlist.isEmpty();
        musicStatus.setText(failed ? "通常音 · " + reason : "");
        musicStatus.setVisibility(failed ? VISIBLE : GONE);
        retry.setVisibility(failed ? VISIBLE : GONE);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER_HORIZONTAL);
        return layout;
    }
    private TextView text(String value, int size, int color) {
        TextView view = new TextView(getContext());
        view.setText(value); view.setTextSize(size); view.setTextColor(color);
        view.setIncludeFontPadding(false); view.setGravity(Gravity.CENTER);
        return view;
    }
    private Button button(String label, int size, int color, Runnable click) {
        Button button = new Button(getContext());
        button.setAllCaps(false); button.setText(label); button.setTextSize(size); button.setTextColor(color);
        button.setIncludeFontPadding(false); button.setGravity(Gravity.CENTER);
        button.setPadding(dp(8), 0, dp(8), 0); button.setMinWidth(0); button.setMinimumWidth(0);
        button.setMinHeight(dp(48)); button.setMinimumHeight(dp(48));
        button.setStateListAnimator(null); button.setBackgroundTintList(null);
        button.setBackground(ripple(shape(Color.TRANSPARENT, 28)));
        button.setOnClickListener(v -> click.run());
        return button;
    }
    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private RippleDrawable ripple(GradientDrawable background) {
        return new RippleDrawable(ColorStateList.valueOf(0x3ddec6ff), background, shape(Color.WHITE, 48));
    }
}
