package app.hiro.yradar;

import android.content.Context;
import android.os.CancellationSignal;
import java.util.Arrays;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Platform tests replace only the network renderer, retaining the production provider and scheduler. */
public final class RadarRenderer {
    static final BlockingQueue<int[]> calls = new LinkedBlockingQueue<>();
    static volatile CancellationSignal lastSignal;
    static volatile CountDownLatch block;
    static void update(Context context, int[] ids, CancellationSignal signal) throws InterruptedException {
        lastSignal = signal;
        CountDownLatch gate = block;
        if (gate != null) signal.setOnCancelListener(gate::countDown);
        calls.add(Arrays.copyOf(ids, ids.length));
        if (gate != null) gate.await(8, TimeUnit.SECONDS);
    }
}
