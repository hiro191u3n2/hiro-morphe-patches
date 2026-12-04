package app.hiro.yahoohome.patches;

import app.morphe.patcher.patch.ApkFileType;
import app.morphe.patcher.patch.AppTarget;
import app.morphe.patcher.patch.BytecodePatch;
import app.morphe.patcher.patch.Compatibility;
import app.morphe.patcher.patch.FormFactor;
import app.morphe.patcher.patch.PatchKt;
import java.util.List;
import kotlin.Unit;

public final class YahooHomePatch {
    public static final String NAME = "天気ホームの不要な欄を非表示";
    public static final BytecodePatch PATCH = PatchKt.bytecodePatch(NAME,
        "「今日のコーデ」、時間別予報の下の広告と「いまの天気」、週間予報より下のコンテンツを余白ごと非表示にします。",
        true, builder -> {
            builder.compatibleWith(new Compatibility(
                "jp.co.yahoo.android.weather.type1", "Yahoo!天気", null, ApkFileType.APKS, "#2879ED", null,
                List.of(new AppTarget("11.39.0", 11390001, false, 32, null)), FormFactor.MOBILE));
            builder.execute(context -> {
                Outfit.apply(context);
                Sections.apply(context);
                return Unit.INSTANCE;
            });
            return Unit.INSTANCE;
        });

    private YahooHomePatch() {}
}
