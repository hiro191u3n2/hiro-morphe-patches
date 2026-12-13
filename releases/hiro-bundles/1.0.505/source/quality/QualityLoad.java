package app.hiro.mxplay;

/**
 * A session-local relay meter. Only the GL worker mutates its history. The UI
 * sets the requested rate and reads compact snapshots, without blocking GL.
 * All times supplied to record() are monotonic nanoseconds. No source PTS,
 * decode rate or display refresh rate is used to count output frames.
 */
final class QualityLoad {
    private static final long MS = 1_000_000L;
    private static final long SECOND = 1000 * MS;
    private static final long WINDOW = 2 * SECOND;
    private static final int MASK = 255; // 241 endpoints at 120 fps over two seconds.
    private final long[] stamps = new long[MASK + 1];
    private final int[] merged = new int[MASK + 1];
    private int head, size;
    private long extra;
    private volatile long meter, measuredAt;
    private volatile int level;
    private int floor;

    // Low word is the desired nanosecond period. Incrementing the high word
    // also distinguishes pause / resume with no intervening rendered frame.
    private volatile long request;
    private long active = request;
    private long previousCost, previousDraw, previousEnd, pressure, stable;
    private long lastMotionEnd, motionStable;
    private static final long RETRY = 2500 * MS;
    private boolean started;

    void cadence(double fps) {
        if (!(fps >= 0.0 && fps <= 120.01)) return;
        long period = fps == 0 ? 0 : Math.min(2 * SECOND, Math.round(SECOND / fps));
        long before = request;
        long old = before & 0xffffffffL;
        // Ignore tiny updates such as 59.94 / 60.00 and short input jitter.
        if (Math.abs(period - old) > old / 20)
            request = ((before + (1L << 32)) & ~0xffffffffL) | period;
    }

    int tier() { return level; }

    void floor(int minimumTier) {
        floor = Math.min(2, Math.max(0, minimumTier));
        if (level < floor) switchTo(floor);
    }

    private void switchTo(int next) {
        level = next;
        pressure = stable = 0;
    }

    // A seek invalidates the cadence sample. It cannot by itself lift a
    // thermal limit or return a previously overloaded renderer to full cost.
    void reset() {
        started = false;
        lastMotionEnd = motionStable = 0;
        pressure = stable = 0;
        head = size = 0;
        extra = meter = 0;
    }

    private void measure(long end, int added) {
        while (size > 0 && (size > MASK || end - stamps[head] > WINDOW)) {
            head = (head + 1) & MASK;
            if (--size > 0) extra -= merged[head];
            else extra = 0;
        }
        int slot = (head + size) & MASK;
        stamps[slot] = end;
        // The first swap is an anchor. Include callbacks only for the
        // intervals between that anchor and the latest completed swap.
        merged[slot] = size == 0 ? 0 : added;
        extra += merged[slot];
        long span = end - stamps[head];
        // One coherent snapshot with estimated skipped updates, elapsed
        // microseconds and the number of completed swap intervals.
        meter = span < 500 * MS ? 0 :
                (Math.min(extra, Integer.MAX_VALUE) << 32) | ((span / 1000) << 8) | size;
        measuredAt = end;
        size++;
    }

    // A balanced spatial pass can coexist with motion. Count only the first
    // swap of each source frame here. The motion controller counts all swaps.
    void motionDraw(long start, long submitted, long end, int mergedCallbacks, boolean limited) {
        long gap = end - lastMotionEnd;
        long period = request & 0xffffffffL;
        if (started || active != request) {
            active = request;
            reset();
        }
        if (level == 1 && floor == 0 && !limited && period > 0 && lastMotionEnd != 0 &&
                mergedCallbacks == 0 && start >= lastMotionEnd && submitted >= start &&
                submitted <= end && submitted - start < period / 2 && gap > 0 && gap < period * 2) {
            motionStable += Math.min(gap, 80 * MS);
            if (motionStable >= RETRY) switchTo(0);
        } else motionStable = 0;
        lastMotionEnd = end;
    }

    boolean record(long start, long submitted, long end, int mergedCallbacks) {
        return record(start, submitted, end, mergedCallbacks, false);
    }

    /**
     * Called once after a successful swap. mergedCallbacks excludes the
     * first callback consumed by this draw. False asks MX to restore direct
     * video after sustained overload at the lowest processing cost.
     */
    boolean record(long start, long submitted, long end, int mergedCallbacks, boolean motionRequested) {
        lastMotionEnd = motionStable = 0;
        long command = request;
        long period = command & 0xffffffffL;
        if (period == 0) return true;
        long draw = submitted - start, cost = end - start;
        long idle = start - previousEnd, elapsed = end - previousEnd;
        if (active != command || (started && (idle < 0 || elapsed <= 0 ||
                idle > Math.max(300 * MS, 4 * period)))) {
            active = command;
            reset();
        }
        if (draw < 0 || cost < draw || cost > 10 * SECOND) {
            reset();
            return true;
        }
        int added = Math.max(0, mergedCallbacks);
        measure(end, added);
        boolean keep = true;
        if (started) {
            // A shader's CPU submission time alone is not a GPU timer.
            // Waits in eglSwapBuffers alone are not evidence of overload.
            // A queued burst belongs to the preceding draw, not this one.
            boolean busy = idle <= Math.min(8 * MS, period / 4);
            boolean missed = busy && added > 0 && previousCost > period;
            boolean late = busy && draw > period + period / 10;
            boolean hard = late || (missed && previousDraw >= period / 3);
            boolean soft = level < 2 && (missed || (busy && draw >= period * 9 / 10));
            long tick = Math.min(elapsed, 80 * MS);
            if (hard || soft) {
                stable = 0;
                pressure += hard ? tick : tick / 2;
                long limit = (level == 0 ? 400 : level == 1 ? 520 : 1250) * MS;
                if (pressure >= limit) {
                    if (level < 2) switchTo(level + 1);
                    else keep = false;
                }
            } else {
                pressure = Math.max(0, pressure - tick / 3);
                if (level > floor && pressure == 0 && added == 0 && draw < period / 2 &&
                        (!busy || cost <= period + period / 8)) {
                    stable += tick;
                    if (stable >= (motionRequested ? RETRY : 4 * SECOND)) switchTo(level - 1);
                } else {
                    stable = 0;
                }
            }
        }
        started = true;
        previousEnd = end;
        previousCost = cost;
        previousDraw = draw;
        return keep;
    }

    // Format on demand on the UI thread, never in the frame loop.
    String stats() {
        int t = level;
        String mode = t == 0 ? "高画質" : t == 1 ? "バランス" : "軽量";
        long data = meter;
        if (data == 0) return "補正　" + mode + "　出力を計測中";
        long us = (data >>> 8) & 0xffffffL;
        long rate = ((data & 255L) * 10_000_000L + us / 2) / us;
        long duration = (us + 50_000L) / 100_000L;
        boolean old = (request & 0xffffffffL) == 0 || System.nanoTime() - measuredAt > SECOND;
        return "補正　" + mode + "\n" + (old ? "直前の" : "") +
            "GPU出力　" + (rate / 10) + "." + (rate % 10) + " fps（" +
            (duration / 10) + "." + (duration % 10) + "秒間）" +
            "\n間引き推定　" + (data >>> 32) + "コマ（通知の集約分）";
    }
}
