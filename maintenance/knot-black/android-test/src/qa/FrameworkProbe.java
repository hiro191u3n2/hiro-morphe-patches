package org.hiropatches.blackprobe;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import app.zipper.knot.Main;
import jp.naver.line.android.common.view.header.BottomAlignedImageView;

import java.lang.reflect.Method;
import java.util.Locale;

/** Exercises the actual extension DEX, with synthetic views on the Android main thread. */
public final class FrameworkProbe {
    static final int DARK = 0xff111111, BLACK = Color.BLACK, DOWN = 0xff335577;
    static final int HEADER = 0x7f0b1019, BOTTOM = 0x7f0b0352, CHAT = 0x7f0b0686;
    static final int CHAT_HEADER = 0x7f0b067e, STATUS = 0x7f0b205a, PSEUDO = 0x7f0b06f5;
    static final int DIRECTORY = 0x7f0b116b, OTHER = 0x7f0b1234;
    static final int W = 1080, H = 225, TOP = 32;
    private final Context context;
    private final Method correct, correctDirectory, correctChatStatus;

    FrameworkProbe(Context context) throws Exception {
        this.context = context;
        Class<?> c = Class.forName("app.zipper.knot.hooks.PureBlack");
        correct = c.getDeclaredMethod("correct", View.class);
        correctDirectory = c.getDeclaredMethod("correctDirectory", View.class);
        correctChatStatus = c.getDeclaredMethod("correctChatStatus", View.class);
        correctChatStatus.setAccessible(true);
        correct.setAccessible(true);
        correctDirectory.setAccessible(true);
    }

    static final java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
    static final java.io.PrintStream report = new java.io.PrintStream(data);

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static void expect(String label, int actual, int expected) {
        if (actual != expected) {
            throw new AssertionError(String.format(Locale.ROOT,
                "%s expected #%08x, got #%08x", label, expected, actual));
        }
    }

    static Bitmap render(View v, int width, int height) {
        v.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, width, height);
        v.jumpDrawablesToCurrentState();
        Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        image.setDensity(v.getResources().getDisplayMetrics().densityDpi);
        image.eraseColor(Color.TRANSPARENT);
        v.draw(new Canvas(image));
        return image;
    }

    static void pixel(View v, String label, int expected) {
        Bitmap image = render(v, 40, 24);
        int color = image.getPixel(20, 12);
        image.recycle();
        expect(label, color, expected);
        report.printf(Locale.ROOT, "%s #%08x%n", label, color);
    }

    void flat(View v, int id, int color, int expected, String label) throws Exception {
        v.setId(id);
        v.setBackground(new ColorDrawable(color));
        pixel(v, label + " before", color);
        correct.invoke(null, v);
        pixel(v, label + " after", expected);
        correct.invoke(null, v);
        pixel(v, label + " repeated", expected);
    }

    static void bitmapPixels(ImageView v, int expected, String label) {
        Bitmap out = render(v, W, H);
        for (int x : new int[]{W / 4, W / 2, 3 * W / 4}) {
            expect(label + " transparent top", out.getPixel(x, TOP / 2), Color.TRANSPARENT);
            expect(label + " lower area", out.getPixel(x, H * 3 / 4), expected);
        }
        report.printf(Locale.ROOT, "%s top #%08x lower #%08x%n", label,
                out.getPixel(W / 2, TOP / 2), out.getPixel(W / 2, H * 3 / 4));
        out.recycle();
    }

    void bottom(int id, int expected, String label) throws Exception {
        Bitmap source = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        source.setDensity(context.getResources().getDisplayMetrics().densityDpi);
        source.eraseColor(Color.TRANSPARENT);
        Paint paint = new Paint();
        paint.setColor(DARK);
        new Canvas(source).drawRect(0, TOP, W, H, paint);
        BitmapDrawable drawable = new BitmapDrawable(context.getResources(), source);
        ImageView v = new ImageView(context);
        v.setId(id);
        v.setBackground(drawable);
        bitmapPixels(v, DARK, label + " before");
        correct.invoke(null, v);
        bitmapPixels(v, expected, label + " after");
        correct.invoke(null, v);
        bitmapPixels(v, expected, label + " repeated");
        expect(label + " original bitmap", source.getPixel(W / 2, H * 3 / 4), DARK);
    }

    void directory() throws Exception {
        LinearLayout row = new LinearLayout(context);
        row.setId(DIRECTORY);
        row.setEnabled(true);
        row.setClickable(true);
        StateListDrawable selector = new StateListDrawable();
        selector.addState(new int[]{android.R.attr.state_pressed}, new ColorDrawable(DOWN));
        selector.addState(new int[0], new ColorDrawable(DARK));
        row.setBackground(selector);
        pixel(row, "directory normal before", DARK);
        row.setPressed(true);
        pixel(row, "directory pressed before", DOWN);
        row.setPressed(false);
        correctDirectory.invoke(null, row);
        pixel(row, "directory normal after", BLACK);
        row.setPressed(true);
        pixel(row, "directory pressed after", DOWN);
        row.setPressed(false);
        pixel(row, "directory released", BLACK);
        correctDirectory.invoke(null, row);
        pixel(row, "directory repeated", BLACK);
    }

    // Mirrors the chat header's nested status view and a separate transparent spacer.
    // Real Android views and drawables are sampled with a software Canvas.
    void status(View bar, int headerId, int barId, int before, int after, String label)
            throws Exception {
        FrameLayout header = new FrameLayout(context);
        header.setId(headerId);
        FrameLayout layer = new FrameLayout(context);
        header.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        bar.setId(barId);
        bar.setBackgroundColor(before);
        layer.addView(bar, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout spacer = new FrameLayout(context);
        spacer.setId(PSEUDO);
        spacer.setBackgroundColor(Color.TRANSPARENT);
        header.addView(spacer, new FrameLayout.LayoutParams(-1, -1));
        pixel(header, label + " before", before);
        correctChatStatus.invoke(null, header);
        pixel(header, label + " after", after);
        pixel(bar, label + " backing", after);
        correctChatStatus.invoke(null, header);
        pixel(header, label + " repeated", after);
        if (after == BLACK) {
            pixel(spacer, label + " spacer", Color.TRANSPARENT);
            bar.setBackgroundColor(DARK);
            pixel(header, label + " repainted", BLACK);

            // A different initial color confirms that ObjectAnimator calls the setter.
            bar.setBackgroundColor(DOWN);
            pixel(header, label + " custom repaint", DOWN);
            ObjectAnimator paint = ObjectAnimator.ofArgb(bar, "backgroundColor", DARK, DARK);
            paint.setDuration(200);
            paint.setCurrentPlayTime(100);
            pixel(header, label + " animation halfway", BLACK);
            paint.setCurrentPlayTime(200);
            pixel(header, label + " animation end", BLACK);
            bar.setBackgroundColor(0x78111111);
            pixel(header, label + " partial repaint", 0x78111111);
            bar.setBackgroundColor(Color.TRANSPARENT);
            pixel(header, label + " transparent repaint", Color.TRANSPARENT);
            boolean previous = Main.options.useAmoledTheme.enabled;
            try {
                Main.options.useAmoledTheme.enabled = false;
                bar.setBackgroundColor(DARK);
                pixel(header, label + " disabled", DARK);
            } finally {
                Main.options.useAmoledTheme.enabled = previous;
            }
            bar.setBackgroundColor(DARK);
            pixel(header, label + " reenabled", BLACK);
        }
    }

    void chatStatus() throws Exception {
        status(new BottomAlignedImageView(context), CHAT_HEADER, STATUS, DARK, BLACK, "status");
        status(new BottomAlignedImageView(context), CHAT_HEADER, STATUS, BLACK, BLACK, "status black");
        status(new BottomAlignedImageView(context), CHAT_HEADER, STATUS, Color.WHITE, Color.WHITE, "status white");
        status(new BottomAlignedImageView(context), CHAT_HEADER, STATUS, DOWN, DOWN, "status custom");
        status(new BottomAlignedImageView(context), CHAT_HEADER, STATUS, 0, 0, "status transparent");
        // Chosen so the premultiplied bitmap encodes each #11 component exactly.
        status(new BottomAlignedImageView(context), CHAT_HEADER, STATUS, 0x78111111, 0x78111111, "status partial");
        status(new BottomAlignedImageView(context), OTHER, STATUS, DARK, DARK, "status unrelated header");
        status(new BottomAlignedImageView(context), CHAT_HEADER, OTHER, DARK, DARK, "status unrelated image");
        status(new View(context), CHAT_HEADER, STATUS, DARK, DARK, "status unrelated type");
        status(new ImageView(context), CHAT_HEADER, STATUS, DARK, DARK, "status unrelated image type");
    }

    void test() throws Exception {
        flat(new FrameLayout(context), OTHER, DARK, BLACK, "group");
        flat(new View(context), HEADER, DARK, BLACK, "header");
        flat(new LinearLayout(context), CHAT, DARK, BLACK, "chat");
        flat(new View(context), OTHER, DARK, DARK, "unrelated view");
        flat(new FrameLayout(context), OTHER, DOWN, DOWN, "unrelated color");
        bottom(BOTTOM, BLACK, "bottom");
        bottom(OTHER, DARK, "unrelated image");
        directory();
        chatStatus();
    }

}
