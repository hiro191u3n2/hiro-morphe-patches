import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.text.format.DateFormat;
import app.hiro.yahooweather.card.WeatherCard;

/** Bridge from the supported Yahoo!天気 live widget's composition into a single Glance Image. */
public final class HiroLiveWeatherCard {
    private static final String[] LABELS = {"気温", "湿度", "風速", "雨量", "日の入り", "日照時間"};
    private HiroLiveWeatherCard() {}

    public static boolean show(ja7 state, u66 palette, sya openWeather, e34 composer) {
        if (state.d != h66.b || state.g == null) return false;
        long size = ((bu2) composer.j(sf4.a)).a;
        float width = bu2.b(size);
        float height = bu2.a(size);
        if (!(Float.isFinite(width) && Float.isFinite(height) && width > 0 && height > 0)) return false;

        Context context = (Context) composer.j(wn1.b);
        boolean current = "current".equals(state.a);
        String time = state.g.a == 0 ? "--:--" : DateFormat.format("H:mm", state.g.a).toString();
        time += " " + context.getString(0x7f12052f);
        boolean night = false;
        if (state.j >= 0) {
            int hour = z72.c(i86.Companion, state.j).a.getHour();
            night = hour < 6 || hour >= 18;
        }
        int icon = yoc.d(state.h, night, false);
        int nightMode = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean dark = state.e == u0d.c || (state.e == u0d.e && nightMode == Configuration.UI_MODE_NIGHT_YES);

        h66[] metrics = {h66.b, h66.c, h66.d, h66.e, null, h66.g};
        String[] values = new String[metrics.length];
        String[] units = new String[metrics.length];
        for (int i = 0; i < metrics.length; i++) {
            if (i == 4) {
                values[i] = HiroSunset.read(context, state);
                units[i] = "";
                continue;
            }
            h38 reading = wi1.a0(state.g, metrics[i], composer);
            values[i] = (String) reading.a;
            units[i] = (String) reading.b;
        }
        Bitmap card = WeatherCard.render(context, width, height, state.b, current, time, icon, values,
                units, state.g.g, dark);
        if (card == null) return false;
        StringBuilder spoken = new StringBuilder();
        if (current) spoken.append("現在地、");
        if (state.b != null && !state.b.isEmpty()) spoken.append(state.b).append("、");
        spoken.append(time);
        if (state.i != null && !state.i.isEmpty()) spoken.append("、").append(state.i);
        int visible = WeatherCard.visibleMetrics(width, height);
        for (int i = 0; i <= visible; i++) {
            spoken.append("、").append(LABELS[i]).append(" ").append(values[i]).append(units[i]);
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
