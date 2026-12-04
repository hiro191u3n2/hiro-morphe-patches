package app.hiro.yahooweather.card;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.DisplayMetrics;

/** Foreground of Yahoo!天気's live-temperature widget. The host supplies the background and action. */
public final class WeatherCard {
    private static final String[] LABELS = {"気温", "湿度", "風速", "雨量", "日の入り", "日照"};
    private static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    private static final Typeface HEAVY = Typeface.create("sans-serif-black", Typeface.NORMAL);

    private WeatherCard() {}

    public static int visibleMetrics(float width, float height) {
        if (wide(width, height)) return width >= 320 && height >= 135 ? 5 : 4;
        if (width < 78 || height < 78) return 0;
        return (width >= 140 && height >= 186) || (width >= 105 && height >= 220) ? 5 : 4;
    }

    private static boolean wide(float w, float h) {
        return w >= 170 && h >= 62 && w >= h * 1.62f;
    }

    public static Bitmap render(Context context, float widthDp, float heightDp, String area,
            boolean current, String time, int weatherDrawable, String[] values, String[] units,
            Integer windDirection, boolean darkCard) {
        float width = extent(widthDp, 110), height = extent(heightDp, 96);
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        // Glance can send up to 16 size variants in a RemoteViews. Share the launcher's budget.
        long screenPixels = (long) dm.widthPixels * dm.heightPixels;
        int budget = screenPixels > 0 ? (int) Math.max(1, Math.min(96000, screenPixels / 16)) : 64000;
        double density = dm.density > 0 ? dm.density : 1;
        double scale = Math.min(density, Math.sqrt(budget / ((double) width * height)));
        int pixelsWide = Math.max(1, (int) Math.floor(width * scale));
        int pixelsHigh = Math.max(1, Math.min(budget / pixelsWide, (int) Math.floor(height * scale)));
        Bitmap bitmap = Bitmap.createBitmap(pixelsWide, pixelsHigh, Bitmap.Config.ARGB_8888);
        bitmap.setDensity(Bitmap.DENSITY_NONE);
        Canvas canvas = new Canvas(bitmap);
        canvas.scale(pixelsWide / width, pixelsHigh / height);
        Face face = new Face(canvas, darkCard, values, units);
        Drawable weather = null;
        if (weatherDrawable != 0) {
            try {
                weather = context.getDrawable(weatherDrawable);
            } catch (Resources.NotFoundException ignored) {
                // The language or density split can be absent. Keep drawing the observations.
            }
        }
        face.draw(width, height, area, current, time, weather, windDirection);
        return bitmap;
    }

    private static float extent(float dp, float fallback) {
        return dp > 0 && Float.isFinite(dp) ? Math.min(2048, dp) : fallback;
    }

    private static float clamp(float value, float low, float high) {
        return Math.max(low, Math.min(high, value));
    }

    private static final class Face {
        final Canvas canvas;
        final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        final Rect ink = new Rect();
        final int foreground, secondary, accent, divider;
        final String[] values, units;

        Face(Canvas canvas, boolean dark, String[] values, String[] units) {
            this.canvas = canvas;
            foreground = dark ? 0xfffafbfc : 0xff18222a;
            secondary = dark ? 0xffc5c9ce : 0xff49545e;
            accent = dark ? 0xff9cbdd2 : 0xff3c667f;
            divider = dark ? 0xff4b5158 : 0xffb6c0c7;
            this.values = values;
            this.units = units;
        }

        void draw(float w, float h, String area, boolean current, String time,
                Drawable weather, Integer wind) {
            int count = visibleMetrics(w, h);
            if (count == 0) {
                compact(w, h, area, current, time, weather);
                return;
            }
            float pad = clamp(Math.min(w, h) * 0.055f, 3, 12);
            if (wide(w, h)) {
                float cut = w * 0.47f;
                float headH = (h - 2 * pad) * 0.36f;
                header(pad, pad, cut - 2 * pad, headH, area, current, time, weather);
                hero(pad, pad + headH, cut - 2 * pad, h - headH - 2 * pad);
                line(cut, pad, cut, h - pad);
                grid(cut + pad, pad, w - cut - 2 * pad, h - 2 * pad, count, wind, pad);
            } else {
                float innerH = h - 2 * pad;
                float headerH = Math.min(innerH * 0.225f, w * 0.235f);
                float gridH = innerH * (count == 5 ? 0.415f : 0.335f);
                float cut = h - pad - gridH;
                header(pad, pad, w - 2 * pad, headerH, area, current, time, weather);
                hero(pad, pad + headerH, w - 2 * pad, cut - pad - headerH);
                line(pad, cut, w - pad, cut);
                float gap = Math.min(3, gridH * 0.055f);
                grid(pad, cut + gap, w - 2 * pad, gridH - gap, count, wind, pad);
            }
        }

        void compact(float w, float h, String area, boolean current, String time, Drawable weather) {
            float pad = clamp(Math.min(w, h) * 0.065f, 1.5f, 5);
            float innerW = w - 2 * pad, innerH = h - 2 * pad;
            if (innerW <= 0 || innerH <= 0) return;
            if (w >= 90 && w >= h * 1.7f) {
                float left = innerW * 0.52f;
                hero(pad, pad, left - pad, innerH);
                header(pad + left, pad, innerW - left, innerH, area, current, time,
                        innerW - left >= 65 ? weather : null);
            } else if (h >= 55) {
                float headH = Math.min(innerH * 0.37f, innerW * 0.40f);
                header(pad, pad, innerW, headH, area, current, time, weather);
                hero(pad, pad + headH, innerW, innerH - headH);
            } else {
                hero(pad, pad, innerW, innerH);
            }
        }

        String value(int index) {
            String s = values != null && index < values.length ? values[index] : null;
            if (s != null && !s.isEmpty()) return s;
            return index == 4 ? "--:--" : "---";
        }

        String unit(int index) {
            if (index == 4) return ""; // Sunset is a local time.
            String s = units != null && index < units.length ? units[index] : null;
            if ("℃".equals(s)) return "°C";
            if ("％".equals(s)) return "%";
            return s == null ? "" : s;
        }

        void setText(Typeface font, float size, int color) {
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(font);
            paint.setTextSize(Math.max(0.1f, size));
            paint.setColor(color);
        }

        void header(float x, float y, float w, float h, String area, boolean current,
                String time, Drawable weather) {
            if (w <= 0 || h <= 0) return;
            float iconSize = weather == null ? 0 : Math.min(h * 0.93f, w * 0.215f);
            if (iconSize > 0) drawWeather(weather, x + w - iconSize, y + (h - iconSize) / 2, iconSize);
            float textW = w - iconSize - (iconSize == 0 ? 0 : w * 0.035f);
            float titleBase = Math.min(h * 0.47f, Math.min(23, textW * 0.20f));
            float timeBase = Math.min(h * 0.345f, Math.min(16, textW * 0.14f));
            float markerBlockH = titleBase * 1.13f + timeBase * 1.14f;
            float markerTop = y + (h - markerBlockH) / 2;
            float arrowW = current ? titleBase * 1.08f : 0;
            if (current) location(x, markerTop + titleBase * 0.2f, titleBase * 0.78f);
            float titleSize = titleBase * 1.23f;
            float timeSize = timeBase * 1.23f;
            float gap = Math.min(2, h * 0.05f);
            float lineH = titleSize * 0.97f;
            float top = y + (h - lineH - gap - timeSize * 0.97f) / 2;
            setText(MEDIUM, titleSize, foreground);
            String city = area == null || area.isEmpty() ? "—" : area;
            float max = Math.max(0, textW - arrowW);
            // Preserve an ordinary long municipality before introducing a final ellipsis.
            if (paint.measureText(city) > max) {
                // Hinted glyph advances change in steps. Measure at the fitted size so rounding
                // cannot shorten a name which fit at the former minimum.
                float low = titleBase * 0.80f, high = titleSize;
                while (high - low > 0.2f) {
                    float mid = (low + high) / 2;
                    paint.setTextSize(mid);
                    if (paint.measureText(city) <= max) low = mid;
                    else high = mid;
                }
                paint.setTextSize(low);
            }
            String shown = TextUtils.ellipsize(city, paint, max, TextUtils.TruncateAt.END).toString();
            canvas.drawText(shown, x + arrowW, top + titleSize * 0.85f, paint);
            String timeText = time == null ? "" : time;
            setText(REGULAR, timeSize, secondary);
            float largerTime = timeSize * detailScaleToWidth(timeText, timeSize, 0, textW);
            paint.setTextSize(largerTime);
            float timeBaseline = top + lineH + gap + timeSize * 0.85f;
            canvas.drawText(timeText, x, timeBaseline + Math.max(0, largerTime - timeSize) * 0.58f, paint);
        }

        // Hinting makes CJK text advances change in steps. Fit the text and its icon together,
        // especially for 日の入り on narrow launchers.
        float detailScaleToWidth(String text, float size, float icon, float available) {
            float high = 1.23f;
            paint.setTextSize(size * high);
            if (paint.measureText(text) + icon * high <= available) return high;
            paint.setTextSize(size);
            float low = paint.measureText(text) + icon <= available ? 1f : 0f;
            while (high - low > 0.01f) {
                float mid = (low + high) / 2;
                paint.setTextSize(size * mid);
                if (paint.measureText(text) + icon * mid <= available) low = mid;
                else high = mid;
            }
            return low;
        }

        void drawWeather(Drawable weather, float x, float y, float size) {
            // A single sun/moon and a multiday combination share Yahoo's wide 91:48 artboard.
            // Measure its actual ink before fitting it, preserving the shape of both kinds.
            int intrinsicW = Math.max(1, weather.getIntrinsicWidth());
            int intrinsicH = Math.max(1, weather.getIntrinsicHeight());
            float probeScale = 96f / Math.max(intrinsicW, intrinsicH);
            int w = Math.max(1, Math.round(intrinsicW * probeScale));
            int h = Math.max(1, Math.round(intrinsicH * probeScale));
            Bitmap probe = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            weather.setBounds(0, 0, w, h);
            weather.draw(new Canvas(probe));
            int[] pixels = new int[w * h];
            probe.getPixels(pixels, 0, w, 0, 0, w, h);
            probe.recycle();
            int left = w, top = h, right = 0, bottom = 0;
            for (int row = 0; row < h; row++) {
                for (int col = 0; col < w; col++) {
                    if ((pixels[row * w + col] >>> 24) <= 4) continue;
                    left = Math.min(left, col);
                    top = Math.min(top, row);
                    right = Math.max(right, col + 1);
                    bottom = Math.max(bottom, row + 1);
                }
            }
            if (right <= left || bottom <= top) return;
            float fit = size / Math.max(right - left, bottom - top);
            canvas.save();
            canvas.translate(x + size * 0.5f, y + size * 0.5f);
            canvas.scale(fit, fit);
            canvas.translate(-(left + right) * 0.5f, -(top + bottom) * 0.5f);
            weather.draw(canvas);
            canvas.restore();
        }

        void hero(float x, float y, float w, float h) {
            if (w <= 0 || h <= 0) return;
            String number = value(0), suffix = unit(0);
            setText(HEAVY, 100, foreground);
            float numberW = paint.measureText(number);
            paint.getTextBounds(number, 0, number.length(), ink);
            // Use lining numeral bounds even for a missing observation represented by dashes.
            int numTop = ink.top, numBottom = ink.bottom;
            paint.getTextBounds("70", 0, 2, ink);
            numTop = Math.min(numTop, ink.top);
            numBottom = Math.max(numBottom, ink.bottom);
            setText(BOLD, 33, foreground);
            float gap = suffix.isEmpty() ? 0 : 2;
            float widthAt100 = numberW + gap + paint.measureText(suffix);
            float scale = Math.min(w / Math.max(1, widthAt100),
                    h * 0.90f / Math.max(1, numBottom - numTop));
            float top = y + (h - (numBottom - numTop) * scale) / 2;
            setText(HEAVY, 100 * scale, foreground);
            canvas.drawText(number, x, top - numTop * scale, paint);
            setText(BOLD, 33 * scale, foreground);
            paint.getTextBounds(suffix, 0, suffix.length(), ink);
            canvas.drawText(suffix, x + (numberW + gap) * scale, top - ink.top, paint);
        }

        void line(float x, float y, float x2, float y2) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.65f);
            paint.setColor(divider);
            canvas.drawLine(x, y, x2, y2, paint);
        }

        void grid(float x, float y, float w, float h, int count, Integer wind, float outerPad) {
            int rows = (count + 1) / 2;
            float columnGap = Math.min(8, w * 0.045f);
            float cellW = (w - columnGap) * 0.5f;
            float rowH = h / rows;
            for (int i = 0; i < count; i++) {
                int metric = i + 1;
                float left = x + (i % 2) * (cellW + columnGap);
                float top = y + (i / 2) * rowH;
                boolean right = i % 2 == 1;
                metric(left, top, cellW, rowH, metric, wind,
                        right ? Math.max(0, columnGap - 1.5f) : 0,
                        right ? Math.max(0, outerPad - 2) : 0);
            }
        }

        void metric(float x, float y, float w, float h, int metric, Integer wind,
                float leftSlack, float rightSlack) {
            // Keep the icon on the label line so a five-character sunset has the full column.
            float icon = Math.min(15, Math.min(h * 0.34f, w * 0.19f));
            float gutter = Math.max(1, icon * 0.26f);
            float labelSize = Math.min(16, Math.min(h * 0.32f, w * 0.20f));
            setText(MEDIUM, labelSize, secondary);
            float labelRoom = Math.max(1, w - icon - gutter);
            labelSize *= Math.min(1, labelRoom / Math.max(1, paint.measureText(LABELS[metric])));
            float baseSize = Math.min(23, Math.min(h * 0.49f, w * 0.30f));
            float numberSize = metric == 5 ? baseSize : baseSize * 1.40f;
            float unitSize = numberSize * (metric == 5 ? 0.70f : 0.55f);
            String number = value(metric), suffix = unit(metric);
            setText(BOLD, numberSize, foreground);
            float numberW = paint.measureText(number);
            setText(MEDIUM, unitSize, foreground);
            float gap = "%".equals(suffix) || suffix.isEmpty() ? 0 : numberSize * 0.08f;
            float fit = Math.min(1, w / Math.max(1, numberW + gap + paint.measureText(suffix)));

            // Reserve equal baselines across each row even if a long observation fits at a
            // smaller size. The unit shares the numeral baseline and has its own text size.
            float headerH = Math.max(labelSize, icon);
            float gapY = Math.min(2, h * 0.055f);
            float blockH = headerH + gapY + numberSize * 0.84f;
            float top = y + (h - blockH) * 0.5f;
            setText(MEDIUM, labelSize, secondary);
            float detailScale = 1, detailX = x;
            if (metric != 5) {
                // A long 日の入り can borrow unused column and edge padding. Leave short labels
                // aligned with their values, and keep the final characters inside the card.
                paint.setTextSize(labelSize * 1.23f);
                float desiredW = icon * 1.23f + paint.measureText(LABELS[metric]);
                gutter = clamp(w - desiredW, 1, gutter);
                float overflow = Math.max(0, desiredW + gutter - w);
                float after = Math.min(overflow, rightSlack);
                float before = Math.min(overflow - after, leftSlack);
                detailX -= before;
                detailScale = detailScaleToWidth(LABELS[metric], labelSize, icon,
                        w + before + after - gutter);
            }
            float drawnIcon = icon * detailScale;
            float drawnLabel = labelSize * detailScale;
            float detailTop = top - Math.max(0, detailScale - 1) * headerH * 0.30f;
            drawIcon(metric, detailX, detailTop + (headerH - drawnIcon) * 0.5f, drawnIcon, wind, number);
            setText(MEDIUM, drawnLabel, secondary);
            canvas.drawText(LABELS[metric], detailX + drawnIcon + gutter,
                    detailTop + (headerH - drawnLabel) * 0.5f + drawnLabel * 0.88f, paint);
            float baseline = top + headerH + gapY + numberSize * 0.75f;
            setText(BOLD, numberSize * fit, foreground);
            canvas.drawText(number, x, baseline, paint);
            setText(MEDIUM, unitSize * fit, foreground);
            canvas.drawText(suffix, x + (numberW + gap) * fit, baseline, paint);
        }

        void location(float x, float y, float size) {
            Path p = new Path();
            p.moveTo(x + size, y);
            p.lineTo(x + size * 0.63f, y + size);
            p.lineTo(x + size * 0.49f, y + size * 0.54f);
            p.lineTo(x, y + size * 0.42f);
            p.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(foreground);
            canvas.drawPath(p, paint);
        }

        void drawIcon(int metric, float x, float y, float size, Integer wind, String reading) {
            if (size <= 0) return;
            canvas.save();
            canvas.translate(x, y);
            canvas.scale(size / 20, size / 20);
            paint.setColor(accent);
            paint.setStrokeWidth(1.9f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStyle(Paint.Style.STROKE);
            Path p = new Path();
            switch (metric) {
                case 1:
                    drop(p, 10, 1.5f, 14);
                    canvas.drawPath(p, paint);
                    canvas.drawLine(4.5f, 12.2f, 15.5f, 12.2f, paint);
                    break;
                case 2:
                    p.moveTo(1.5f, 9); p.lineTo(12, 9);
                    p.cubicTo(18, 9, 18, 2, 14, 2); p.quadTo(12.5f, 2, 12, 3.5f);
                    p.moveTo(1.5f, 12.5f); p.lineTo(14, 12.5f);
                    p.cubicTo(20, 12.5f, 20, 7, 18.5f, 6);
                    canvas.drawPath(p, paint);
                    if (wind != null && reading != null && !"---".equals(reading)
                            && !"0.0".equals(reading) && !"0".equals(reading)) {
                        canvas.save();
                        canvas.rotate(wind, 8, 15.5f);
                        p.reset();
                        p.moveTo(8, 19); p.lineTo(5.4f, 13); p.lineTo(8, 14.6f);
                        p.lineTo(10.6f, 13); p.close();
                        paint.setStyle(Paint.Style.FILL);
                        canvas.drawPath(p, paint);
                        canvas.restore();
                    }
                    break;
                case 3:
                    paint.setStyle(Paint.Style.FILL);
                    drop(p, 10, 0.5f, 7.0f);
                    drop(p, 4.5f, 8.2f, 6.7f);
                    drop(p, 15.5f, 8.2f, 6.7f);
                    canvas.drawPath(p, paint);
                    break;
                case 4:
                    canvas.drawArc(new RectF(4.7f, 6.8f, 15.3f, 17.4f), 180, 180, false, paint);
                    canvas.drawLine(1.0f, 12.5f, 19.0f, 12.5f, paint);
                    canvas.drawLine(3.0f, 16.0f, 17.0f, 16.0f, paint);
                    canvas.drawLine(10.0f, 2.0f, 10.0f, 4.0f, paint);
                    canvas.drawLine(3.8f, 4.8f, 5.2f, 6.2f, paint);
                    canvas.drawLine(16.2f, 4.8f, 14.8f, 6.2f, paint);
                    break;
                case 5:
                    canvas.drawCircle(10, 10, 4.2f, paint);
                    for (int j = 0; j < 8; j++) {
                        canvas.drawLine(10, 1, 10, 3.2f, paint);
                        canvas.rotate(45, 10, 10);
                    }
                    break;
                default:
                    break;
            }
            canvas.restore();
        }

        void drop(Path p, float center, float top, float w) {
            p.moveTo(center, top);
            p.cubicTo(center - w * 0.19f, top + w * 0.34f, center - w * 0.48f, top + w * 0.69f,
                    center - w * 0.48f, top + w * 0.87f);
            p.cubicTo(center - w * 0.48f, top + w * 1.48f, center + w * 0.48f, top + w * 1.48f,
                    center + w * 0.48f, top + w * 0.87f);
            p.cubicTo(center + w * 0.48f, top + w * 0.69f, center + w * 0.19f, top + w * 0.34f,
                    center, top);
            p.close();
        }
    }
}
