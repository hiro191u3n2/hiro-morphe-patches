package app.zipper.knot.ui.settings;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ReplacementSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import app.zipper.knot.KnotConfig;

/** Inline source badge. No additional views, listeners, tags, preferences or timers. */
public final class HiroBadge extends ReplacementSpan {
    private static final String TEXT = "hiro";
    private final boolean dark;

    private HiroBadge(boolean dark) {
        this.dark = dark;
    }

    public static void bind(View row, KnotConfig.Item item) {
        try {
            if (row != null && item != null && owned(item.key)) {
                decorate(row, item.key, item.label());
            }
        } catch (RuntimeException | LinkageError ignored) {
            // An unexpected host layout must never prevent the original option from being added.
        }
    }

    private static boolean owned(String key) {
        if (key == null || !key.startsWith("hiro_")) return false;
        switch (key) {
            case "hiro_hide_talk_list_search":
            case "hiro_hide_chat_friends_tab":
            case "hiro_hide_home_keep_memo":
            case "hiro_hide_home_notifications":
            case "hiro_hide_home_search":
            case "hiro_keep_chat_list_on_reselect":
            case "hiro_open_chat_list_on_launch":
            case "hiro_show_hidden_line_labs":
            case "hiro_hide_room_calendar":
            case "hiro_hide_room_keyword_assist":
            case "hiro_hide_room_microphone":
            case "hiro_fixed_talk_order":
            case "hiro_edit_fixed_talk_order":
            case "hiro_room_recipient_card":
            case "hiro_private_call_audio":
            case "hiro_line_call_end_tone":
            case "hiro_line_outgoing_answer_vibration":
            case "hiro_line_connected_end_vibration":
            case "hiro_call_end_shortcut":
            case "hiro_pin_call_end_shortcut":
                return true;
            default:
                return false;
        }
    }

    static void decorate(View row, String key, String label) {
        if (row == null || !owned(key) || TextUtils.isEmpty(label)) return;
        TextView title = locate(row, label);
        if (title == null) return;
        // Use the host title color so that a LINE theme can override the system night mode.
        int c = title.getCurrentTextColor();
        boolean dark = 299 * ((c >> 16) & 255) + 587 * ((c >> 8) & 255) + 114 * (c & 255) >= 150000;
        SpannableStringBuilder value = new SpannableStringBuilder(title.getText());
        value.append(' ');
        int start = value.length();
        value.append(TEXT);
        value.setSpan(new HiroBadge(dark), start, value.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        // A long title can wrap at the badge. Do not truncate it to a single line.
        if (title.getMaxLines() > 0 || title.getEllipsize() != null) {
            title.setSingleLine(false);
            title.setMaxLines(Integer.MAX_VALUE);
            title.setEllipsize(null);
        }
        title.setText(value, TextView.BufferType.SPANNABLE);
    }

    private static TextView locate(View view, String label) {
        if (view instanceof TextView) {
            TextView t = (TextView) view;
            return TextUtils.equals(label, t.getText()) ? t : null;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); ++i) {
                TextView result = locate(group.getChildAt(i), label);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static Paint lettering(Paint original) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(original.getTextSize() * .72f);
        return p;
    }

    @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
        if (fm != null) paint.getFontMetricsInt(fm);
        return (int) Math.ceil(lettering(paint).measureText(TEXT) + .78f * paint.getTextSize());
    }

    @Override public void draw(Canvas canvas, CharSequence text, int start, int end, float x,
                               int top, int y, int bottom, Paint paint) {
        final float em = paint.getTextSize();
        final float center = y + (paint.ascent() + paint.descent()) * .5f;
        final float radius = .525f * em;
        Paint p = lettering(paint);
        float width = p.measureText(TEXT) + .78f * em;
        p.setColor(dark ? 0xff213859 : 0xffe6efff);
        p.setAlpha(paint.getAlpha());
        canvas.drawRoundRect(x, center-radius, x+width, center+radius, radius, radius, p);
        p.setColor(dark ? 0xffb6d6ff : 0xff124fc9);
        p.setAlpha(paint.getAlpha());
        canvas.drawText(TEXT, x + .39f * em, center - (p.ascent()+p.descent())*.5f, p);
    }
}
