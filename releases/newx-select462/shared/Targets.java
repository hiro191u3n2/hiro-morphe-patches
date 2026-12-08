package app.hiro.x1248;

import app.morphe.patcher.patch.AppTarget;
import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.patch.PatchFunctionsKt;
import app.morphe.patcher.patch.SupportedAbi;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class Targets {
    public static final String VERSION = "12.48.1-prod.01";
    private Targets() {}

    public static List<AppTarget> targets(boolean withOldCodes) {
        List<AppTarget> result = new ArrayList<>();
        result.add(new AppTarget(VERSION, Collections.singletonMap(SupportedAbi.ARM64_V8A, 312481001), false, 32, null));
        result.addAll(app.hiro.x1246.Port.targets(withOldCodes));
        return Collections.unmodifiableList(result);
    }

    public static boolean is1248(BytecodePatchContext context) {
        return VERSION.equals(context.getPackageMetadata().getVersionName());
    }

    public static boolean is1248() {
        return VERSION.equals(PatchFunctionsKt.getPackageMetadata().getVersionName());
    }
}
