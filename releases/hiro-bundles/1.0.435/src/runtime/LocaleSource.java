package app.zipper.knot;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import app.zipper.knot.utils.ModuleResources;
import java.io.File;
import java.io.IOException;

/** Keep the original module APK open so lazy locale switches also work after an in-place update. */
public final class LocaleSource {
    private static ParcelFileDescriptor file;
    private static ApplicationInfo original;

    public static synchronized boolean pin(Context host) {
        if (Build.VERSION.SDK_INT < 31 || host == null) return false;
        if (file != null) return true;
        try {
            ApplicationInfo info = ModuleResources.applicationInfo(host);
            if (info == null || info.publicSourceDir == null) return false;
            file = ParcelFileDescriptor.open(new File(info.publicSourceDir), ParcelFileDescriptor.MODE_READ_ONLY);
            original = new ApplicationInfo(info);
            return true;
        } catch (IOException | RuntimeException error) {
            return false;
        }
    }

    public static synchronized ApplicationInfo info(Context host) {
        if (original == null) return ModuleResources.applicationInfo(host);
        if (new File(original.publicSourceDir).isFile()) return original;
        ApplicationInfo retained = new ApplicationInfo(original);
        retained.sourceDir = retained.publicSourceDir = "/proc/self/fd/" + file.getFd();
        return retained;
    }
}
