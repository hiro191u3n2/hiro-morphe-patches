package org.hiropatches.blackprobe;

import android.app.Instrumentation;
import android.os.Bundle;
import android.view.ContextThemeWrapper;

public final class ProbeTest extends Instrumentation {
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        runOnMainSync(() -> {
            try {
                FrameworkProbe.report.println("Android API " + android.os.Build.VERSION.SDK_INT);
                new FrameworkProbe(new ContextThemeWrapper(getTargetContext(),
                    android.R.style.Theme_Material_NoActionBar)).test();
                FrameworkProbe.report.println("PASS Android framework probe");
            } catch (Throwable error) {
                error.printStackTrace(FrameworkProbe.report);
            }
        });
        FrameworkProbe.report.flush();
        Bundle results = new Bundle();
        results.putString("stream", "\n" + FrameworkProbe.data.toString() + "\n");
        finish(android.app.Activity.RESULT_OK, results);
    }
}
