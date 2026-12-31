package org.hiropatches.blackprobe;

import android.app.Activity;
import android.os.Bundle;
import java.io.FileOutputStream;

public final class ProbeActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            FrameworkProbe.report.println("Android API " + android.os.Build.VERSION.SDK_INT);
            new FrameworkProbe(this).test();
            FrameworkProbe.report.println("PASS Android framework probe");
        } catch (Throwable error) {
            error.printStackTrace(FrameworkProbe.report);
        }
        FrameworkProbe.report.flush();
        try (FileOutputStream file = openFileOutput("result.txt", MODE_PRIVATE)) {
            file.write(FrameworkProbe.data.toByteArray());
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
        finish();
    }
}
