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
    public static final String V1250 = "12.50.0-prod.01";
    private Targets() {}

    public static List<AppTarget> targets(boolean withOldCodes) {
        List<AppTarget> result = new ArrayList<>();
        result.add(target1250());
        result.add(new AppTarget(VERSION, Collections.singletonMap(SupportedAbi.ARM64_V8A, 312481001), false, 32, null));
        result.addAll(app.hiro.x1246.Port.targets(withOldCodes));
        return Collections.unmodifiableList(result);
    }

    public static AppTarget target1250() {
        return new AppTarget(V1250, Collections.singletonMap(SupportedAbi.ARM64_V8A, 312500001), false, 28, null);
    }

    public static boolean is1250(BytecodePatchContext context) {
        return V1250.equals(context.getPackageMetadata().getVersionName());
    }

    public static boolean is1250() {
        return V1250.equals(PatchFunctionsKt.getPackageMetadata().getVersionName());
    }

    public static boolean is1248(BytecodePatchContext context) {
        return VERSION.equals(context.getPackageMetadata().getVersionName());
    }

    public static boolean is1248() {
        return VERSION.equals(PatchFunctionsKt.getPackageMetadata().getVersionName());
    }
}
