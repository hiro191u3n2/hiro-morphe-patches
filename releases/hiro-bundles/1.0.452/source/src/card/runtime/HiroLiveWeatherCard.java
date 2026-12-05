import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import app.hiro.yahooweather.card.WeatherCard;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Bridge from the supported Yahoo!天気 live widget's composition into a single Glance Image. */
public final class HiroLiveWeatherCard {
    private static final String[] LABELS = {"気温", "湿度", "風速", "雨量", "日の入り", "日照時間"};
    private static final String[] COMPASS = {"北", "北北東", "北東", "東北東", "東", "東南東", "南東", "南南東",
            "南", "南南西", "南西", "西南西", "西", "西北西", "北西", "北北西"};
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("H:mm", Locale.JAPAN);
    private static final DateTimeFormatter DATED_CLOCK = DateTimeFormatter.ofPattern("M/d H:mm", Locale.JAPAN);
    private HiroLiveWeatherCard() {}

    private static String observationTime(Context context, long observedAt, long now) {
        if (observedAt <= 0) return "観測時刻不明";
        ZonedDateTime observation = Instant.ofEpochMilli(observedAt).atZone(HiroSunset.JAPAN);
        ZonedDateTime current = Instant.ofEpochMilli(now).atZone(HiroSunset.JAPAN);
        if (!observation.toLocalDate().equals(current.toLocalDate())) {
            String year = observation.getYear() == current.getYear() ? "" : observation.getYear() + "/";
            return year + DATED_CLOCK.format(observation) + " 観測";
        }
        boolean recent = observedAt <= now && now - observedAt < 30 * 60_000L;
        return CLOCK.format(observation) + " " + (recent ? context.getString(0x7f12052f) : "観測");
    }

    private static boolean missing(String value) {
        return value == null || value.isEmpty() || "---".equals(value) || "--:--".equals(value)
                || "NaN".equals(value) || "Infinity".equals(value) || "-Infinity".equals(value);
    }

    private static boolean invalidReading(vh sample, int metric) {
        // The stock formatter handles null. Check raw measurements before humidity is
        // rounded and before a negative accumulation or speed reaches either output.
        if (metric == 1 && sample.d != null) return !(sample.d >= 0 && sample.d <= 100);
        if (metric == 2 && sample.f != null) return !(Float.isFinite(sample.f) && sample.f >= 0);
        if (metric == 3 && sample.e != null) return !(Float.isFinite(sample.e) && sample.e >= 0);
        return metric == 5 && sample.h != null && sample.h < 0;
    }

    private static Integer observedWind(Integer degrees, String speed) {
        if (degrees == null || degrees < 0 || degrees > 360 || missing(speed)) return null;
        try {
            return Float.parseFloat(speed) > 0 ? degrees : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    static boolean isDark(Context context, u0d appearance) {
        return appearance == u0d.c || (appearance == u0d.e &&
                (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                        == Configuration.UI_MODE_NIGHT_YES);
    }

    public static boolean show(ja7 state, u66 palette, sya openWeather, e34 composer) {
        return show(state, palette, openWeather, composer, System.currentTimeMillis());
    }

    static boolean show(ja7 state, u66 palette, sya openWeather, e34 composer, long now) {
        if (state.d != h66.b || state.g == null) return false;
        long size = ((bu2) composer.j(sf4.a)).a;
        float width = bu2.b(size);
        float height = bu2.a(size);
        if (!(Float.isFinite(width) && Float.isFinite(height) && width > 0 && height > 0)) return false;

        Context context = (Context) composer.j(wn1.b);
        boolean current = "current".equals(state.a);
        boolean areaMatches = HiroSunset.matchesDisplayArea(context, state);
        // A host can recompose a saved widget after an unresolved GPS lookup skipped its worker.
        long observed = areaMatches && HiroLiveObservations.recent(state.g.a, now) ? state.g.a : 0;
        String time = observationTime(context, observed, now);
        ZonedDateTime renderingTime = Instant.ofEpochMilli(now).atZone(HiroSunset.JAPAN);
        // A successful forecast can have an earlier issue time than the observations.
        boolean condition = areaMatches && state.j > 0 && state.j <= now
                && (observed > 0 || HiroLiveObservations.recent(state.j, now));
        int icon = 0;
        if (condition) {
            // The hourly forecast's reference is its publication time, which can be on the
            // other side of dawn or dusk even for a fresh condition.
            int hour = renderingTime.getHour();
            icon = yoc.d(state.h, hour < 6 || hour >= 18, false);
        }
        boolean dark = isDark(context, state.e);

        h66[] metrics = {h66.b, h66.c, h66.d, h66.e, null, h66.g};
        String[] values = new String[metrics.length];
        String[] units = new String[metrics.length];
        for (int i = 0; i < metrics.length; i++) {
            if (i == 4) {
                values[i] = areaMatches ? HiroSunset.readAt(context, state, renderingTime.toLocalDateTime()) : "--:--";
                units[i] = "";
                continue;
            }
            h38 reading = wi1.a0(state.g, metrics[i], composer);
            String value = (String) reading.a;
            values[i] = observed == 0 || missing(value) || invalidReading(state.g, i) ? "---" : value;
            units[i] = reading.b == null ? "" : (String) reading.b;
        }
        Integer wind = observedWind(state.g.g, values[2]);
        String displayedArea = areaMatches ? state.b : "現在地";
        Bitmap card = WeatherCard.render(context, width, height, displayedArea, current, time, icon, values,
                units, wind, dark);
        if (card == null) return false;
        StringBuilder spoken = new StringBuilder();
        if (current) spoken.append("現在地、");
        if (areaMatches && state.b != null && !state.b.isEmpty()) spoken.append(state.b).append("、");
        spoken.append(time);
        if (condition && state.i != null && !state.i.isEmpty()) spoken.append("、").append(state.i);
        int visible = WeatherCard.visibleMetrics(width, height);
        for (int i = 0; i <= visible; i++) {
            spoken.append("、").append(LABELS[i]).append(" ");
            if (missing(values[i])) spoken.append("データなし");
            else spoken.append(values[i]).append(units[i]);
            if (i == 2 && wind != null) {
                spoken.append("、風向 ").append(COMPASS[Math.round(wind / 22.5f) % 16]);
            }
        }
        nf4 modifier = li6.z(lf4.a);
        // The host can reapply a saved RemoteViews after a day/night switch before Glance
        // renders new pixels. Pair this image with the corresponding stock color and alpha.
        tg1 background = palette.c;
        if (state.e == u0d.e && background instanceof k92) {
            k92 dayNight = (k92) background;
            background = new di3(dark ? dayNight.b : dayNight.a);
        }
        modifier = mu1.q(modifier, background);
        modifier = pm1.t(modifier).d(ky.a);
        modifier = ju6.x(modifier, openWeather);
        pm1.f(new gq0(card), spoken.toString(), modifier, 0, null, composer, 0, 24);
        return true;
    }
}
