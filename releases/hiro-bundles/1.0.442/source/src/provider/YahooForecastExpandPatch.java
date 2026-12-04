package app.hiro.yahooforecastexpand.patches;

import app.morphe.patcher.patch.ApkFileType;
import app.morphe.patcher.patch.AppTarget;
import app.morphe.patcher.patch.BytecodePatch;
import app.morphe.patcher.patch.Compatibility;
import app.morphe.patcher.patch.FormFactor;
import app.morphe.patcher.patch.PatchKt;
import java.util.List;
import kotlin.Unit;

/** Independent home-page display preference for the original Yahoo Weather Japan 11.39.0. */
public final class YahooForecastExpandPatch {
    public static final String NAME = "時間別予報と週間予報を開いた状態で表示";
    public static final BytecodePatch PATCH = PatchKt.bytecodePatch(NAME,
        "Yahoo!天気のホームで時間別予報と週間予報を開いた状態で表示します。",
        false, builder -> {
            builder.compatibleWith(new Compatibility(
                "jp.co.yahoo.android.weather.type1", "Yahoo!天気", null, ApkFileType.APKS, "#2879ED", null,
                List.of(new AppTarget("11.39.0", 11390001, false, 32, null)), FormFactor.MOBILE));
            builder.extendWith(() -> YahooForecastExpandPatch.class.getResourceAsStream("/extensions/yahoo_forecast_expand.mpe"));
            builder.execute(context -> {
                Hourly.apply(context);
                Weekly.apply(context);
                return Unit.INSTANCE;
            });
            return Unit.INSTANCE;
        });

    private YahooForecastExpandPatch() {}
}
