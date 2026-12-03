package app.zipper.knot;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import java.io.File;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class ColdStartHost {
    private static volatile boolean verified;
    static boolean active() { return verified; }

    public static LineVersion.Config direct(Context context) {
        if (context == null || !"jp.naver.line.android".equals(context.getPackageName())) return null;
        try {
            PackageInfo pkg = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            if (!"26.19.2".equals(pkg.versionName) || pkg.getLongVersionCode() != 261920183L) return null;
            File apk = new File(context.getApplicationInfo().sourceDir);
            String identity = apk.getAbsolutePath()+"|"+apk.length()+"|"+apk.lastModified()+"|"+pkg.lastUpdateTime;
            SharedPreferences prefs = context.getSharedPreferences("hiro_knot_cold_start_v1", Context.MODE_PRIVATE);
            if (!identity.equals(prefs.getString("verified_8c1cff90", ""))) {
                if (!matches(apk)) return null;
                prefs.edit().putString("verified_8c1cff90",identity).apply();
            }
            LineVersion.Config config = VerifiedTable.create();
            verified = true;
            return config;
        } catch (Exception | LinkageError e) {
            return null; // A new build, loader or missing input uses Knot's own resolver.
        }
    }

    static boolean matches(File apk) throws IOException {
        try (ZipFile zip = new ZipFile(apk)) {
            for (String path : new String[]{"assets/lspatch/origin.apk","assets/npatch/origin.apk"}) {
                ZipEntry origin = zip.getEntry(path);
                if (origin != null) return origin.getSize() == ORIGINAL_SIZE && origin.getCrc() == ORIGINAL_CRC;
            }
            // Re-signing or recompressing preserves the DEX and resource entry CRCs.
            for (int i=0; i<DEX.length; i++) {
                String name = i==0 ? "classes.dex" : "classes"+(i+1)+".dex";
                ZipEntry dex = zip.getEntry(name);
                if (dex==null || dex.getCrc()!=DEX[i]) return false;
            }
            if (zip.getEntry("classes"+(DEX.length+1)+".dex") != null) return false;
            ZipEntry res = zip.getEntry("resources.arsc");
            return res!=null && res.getCrc()==RESOURCE_CRC;
        }
    }
    private static final long ORIGINAL_SIZE = 161759535L, ORIGINAL_CRC = 420116444L, RESOURCE_CRC = 2637805556L;
    private static final long[] DEX = {2241760879L,2418962655L,957079862L,2829700442L,3133539331L,244493232L,3590457781L,3272182735L,1399538942L,3286404771L,739928649L,87978628L,1347824936L,2463826881L};
}
