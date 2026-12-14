package app.hiro.mxplay;

/**
 * Bounded presentation schedule for one GL worker. The UI reads volatile
 * snapshots only. All due times are absolute nanoTime values.
 * Never submit a media PTS as a wall-clock presentation time.
 */
final class QualityClock {
    private static final long MS = 1_000_000L;
    private static final long SECOND = 1000 * MS;
    private static final long STARTUP = 3 * SECOND;
    private static final long RECOVERY = 2500 * MS;
    private static final long ONE = 1_000_000_000L;
    private static final int MASK = 255;
    private final long[] ends = new long[MASK + 1];
    private final int[] extras = new int[MASK + 1];

    private volatile int rate, mode, requested, effort;
    private volatile boolean valid, warming, throttled;
    private volatile long sample, measuredAt, stable;
    private int ceiling = 120, head, size, generated, discarded, missed;
    private int allowed, reduced, minimum;
    private boolean activated, canUse60;
    private long firstActive, period, step, carry, pressure, lastSwap, lastArrival, lastPts, lastDelta;
    private long origin, nominal, scale, lastElapsed;
    private int count;
    private boolean seeded, started, burst;
    private double tick, lead, guard;

    /**
     * Apply a new cap at a source boundary, never mid-pair. Nominal film and
     * TV rates in the 1000/1001 family retain that factor at the output.
     */
    int configure(int request, double fps, int thermal, int tier) {
        request = request == 120 || request == 60 ? request : 0;
        long ns = fps >= 10.0 && fps <= 120.01 ? Math.round(SECOND / fps) : 0;
        // Use the same threshold on the way down and on the way back up.
        // Never put 59.94/60p through a futile 60 Hz recovery stage.
        canUse60 = ns != 0 && 60 > fps * 1.02;
        // The Android thermal status and independent spatial load tier have
        // different thresholds. LIGHT only reduces search effort. MODERATE
        // uses the cheapest search and lowers output only when 60 adds frames.
        // Keep these limits out of the measured pressure state so cooling
        // can lift them immediately without erasing genuine overload.
        int thermalLimit = thermal >= 3 ? 0 : thermal == 2 && canUse60 ? 60 : 120;
        int spatialLimit = tier >= 2 ? 0 : tier == 1 && canUse60 ? 60 : 120;
        int limit = Math.min(thermalLimit, spatialLimit);
        minimum = thermal >= 2 || (tier > 0 && !canUse60) ? 2 :
                thermal == 1 || tier > 0 ? 1 : 0;
        boolean changed = requested != request;
        if (changed) {
            requested = request;
            ceiling = 120;
            reduced = 0;
            pressure = stable = 0;
        }
        // Reuse timing state across harmless round-off in the speed estimate.
        if (period != 0 && Math.abs(ns - period) < period / 100_000) ns = period;
        int goal = Math.min(request, limit);
        allowed = ns != 0 && goal > fps * 1.02 ? goal : 0;
        int cap = Math.min(allowed, ceiling);
        int next = cap == 60 && !canUse60 ? 0 : cap;
        mode = request == 0 ? 0 : ns == 0 ? 1 : request <= fps * 1.02 ? 2 :
                next < allowed ? 4 : limit < request ? (thermalLimit <= spatialLimit ? 3 : 6) : 5;
        effort = Math.max(minimum, reduced);
        throttled = next < allowed || (next > 0 && reduced > minimum);
        if (!throttled) stable = 0;
        if (changed || next != rate || ns != period) {
            // Mild VFR / playback speed updates must not erase repeated
            // losses or block a pending recovery every few input frames.
            if (!changed && next == rate && ns != 0 && period != 0 &&
                    Math.abs(ns - period) <= period / 8) resetSchedule();
            else reset();
            period = ns;
            if (next != 0) {
                double base = fps;
                double family = Math.rint(fps * 1.001);
                if ((family == 12 || family == 15 || family == 18 || family == 20 ||
                        family == 24 || family == 30 || family == 48 || family == 60 ||
                        family == 72 || family == 90 || family == 96)
                        && Math.abs(fps * 1.001 - family) < 0.003) base = family;
                else if (Math.abs(fps - Math.rint(fps)) < 0.0001) base = Math.rint(fps);
                // Preserve the ratio as a fraction. Rounding 120/90 first
                // can postpone the fourth slot past the third input frame.
                scale = Math.round(base * ONE);
                step = next * ONE;
                tick = SECOND * (double) scale / (fps * step);
                // Leave one output slot before the next arrival for integer
                // ratios. Fractional ratios share the spare time across pairs.
                int q = 1;
                while (q < 10 && (step * q) % scale != 0) q++;
                guard = Math.max(2.5 * MS, tick / q);
            }
            rate = next;
        }
        return next;
    }

    int rate() { return rate; }
    int effort() { return effort; }
    boolean warming() { return warming && rate > 0; }
    boolean throttled() { return throttled; }
    boolean recovering() { return stable > 0; }
    int recoveryMs() {
        long seen = stable;
        return seen <= 0 ? 0 : (int)((RECOVERY - seen + MS - 1) / MS);
    }

    private void resetSchedule() {
        carry = lastDelta = lastElapsed = count = 0;
        seeded = valid = false;
    }

    void reset() {
        // A seek re-primes presentation, never the session's startup grace.
        resetSchedule();
        started = burst = false;
        pressure = stable = 0;
        clearMeter();
    }

    // Only called with bounded, positive intervals. An irregular source can
    // alternate longer and shorter samples. Accept large changes in the PTS
    // spacing only if wall-clock spacing changed by a similar factor. Comparing
    // ratios also works when playback speed scales the two clocks differently.
    private boolean consistent(long delta, long elapsed) {
        if (lastDelta == 0 || (delta * 3 >= lastDelta * 2 && delta * 2 <= 3 * lastDelta))
            return true;
        long a = delta * lastElapsed, b = lastDelta * elapsed;
        return Math.abs(a - b) <= Math.min(a, b) / 4;
    }

    /**
     * One source interval. Return 0 to present the source directly, 1 to
     * present only the endpoint on the target grid, or 2..12 including it.
     * Media and wall timestamps can have different origins and scales.
     */
    int plan(long now, long pts, int merged) {
        long elapsed = now - lastArrival;
        long delta = pts - lastPts;
        boolean inOrder = seeded && pts > 0 && delta > 0 && merged == 0 &&
                elapsed >= period / 2 && elapsed <= period * 3 / 2 &&
                delta >= 4 * MS && delta <= Math.max(100 * MS, period * 3 / 2) &&
                consistent(delta, elapsed);
        lastArrival = now;
        lastPts = pts;
        seeded = pts > 0 && rate > 0;
        burst |= merged > 0;
        valid = seeded && inOrder;
        if (!valid) {
            carry = lastDelta = lastElapsed = count = 0;
            nominal = now;
            return 0;
        }
        lastDelta = delta;
        lastElapsed = elapsed;
        // A fixed-point accumulator picks 2,3,2,3 for 24->60 and keeps a
        // nonintegral ratio bounded within one output over a long playback.
        long total = carry + step;
        count = (int) (total / scale);
        lead = (1.0 - carry / (double) scale) * tick - guard;
        carry = total % scale;

        // Track producer jitter gently. Never propagate an old deadline into
        // a new source interval, and always leave headroom for the next input.
        long prediction = nominal + period;
        long offset = prediction - now;
        long range = Math.round(Math.min(guard * 0.45, tick * 0.20));
        long correction = Math.max(-range, Math.min(range, offset * 3 / 4));
        nominal = now + correction;
        origin = now;
        lead += correction;
        return count;
    }

    float phase(int index) { return (index + 1f) / count; }

    long due(int index) {
        long delay = Math.round(lead + tick * index);
        return origin + Math.max(0, Math.min(period - MS, delay));
    }

    void missed(int n) {
        if (n > 0) missed += Math.min(65535 - missed, n);
    }

    // An expired real endpoint contributes to load but is never counted as a
    // canceled synthetic image. This also detects repeated 60->120 overruns.
    void lateEndpoint() { burst = true; }

    private void clearMeter() {
        head = size = generated = discarded = missed = 0;
        sample = 0;
    }

    private void measure(long end, boolean synthetic) {
        while (size > 0 && (size > MASK || end - ends[head] > 2 * SECOND)) {
            head = (head + 1) & MASK;
            if (--size > 0) {
                generated -= extras[head] & 1;
                discarded -= extras[head] >>> 1;
            } else generated = discarded = 0;
        }
        int pos = (head + size) & MASK;
        ends[pos] = end;
        int n = size == 0 ? 0 : (missed << 1) | (synthetic ? 1 : 0);
        extras[pos] = n;
        generated += n & 1;
        discarded += n >>> 1;
        long us = (end - ends[head]) / 1000;
        // Atomic snapshot of elapsed microseconds, completed intervals,
        // generated outputs and abandoned synthesis jobs in that same window.
        sample = us < 500_000L ? 0 : us | ((long) size << 21) |
                ((long) generated << 29) | ((long) discarded << 37);
        measuredAt = end;
        size++;
    }

    private void adapt(int hz, long start, long draw, long gap) {
        long budget = hz > 0 ? SECOND / hz : period;
        long weight = Math.min(gap, 80 * MS);
        boolean lost = missed > 0 || burst;
        boolean busy = start - lastSwap <= budget / 2;
        boolean costly = busy && draw >= budget + budget / 5;
        if (hz > 0 && (lost || costly)) {
            stable = 0;
            // Apply at most one cut per source pair. Changes are committed
            // by configure() before the next motion analysis pass.
            if (hz > ceiling || reduced > effort) return;
            // Cold shader / buffer setup and initial decoder bursts may
            // lighten analysis. Only a sustained failure to submit even
            // source-rate work can reduce Hz during the first 3 seconds.
            if (warming && effort == 2 && !(busy && draw >= Math.max(period, 2 * budget))) {
                pressure = 0;
                return;
            }
            // Even at 10 -> 120, cheap intermediate swaps must not hide
            // recurring loss of the actual endpoint at the next arrival.
            pressure += weight + (lost ? Math.max(budget / 2, period / 4) : 0);
            long threshold = effort < 2 ? 260 * MS : (hz == 120 ? 520 : 680) * MS;
            if (pressure >= threshold) {
                if (effort < 2) reduced = effort + 1;
                else {
                    reduced = 2;
                    ceiling = hz == 120 && canUse60 ? 60 : 0;
                }
                pressure = 0;
            }
            return;
        }
        pressure = Math.max(0, pressure - weight / 4);
        if (throttled && !lost && pressure == 0 && draw <= budget / 2 && gap < budget * 2) {
            // Count actual clean time even on 10p (100 ms source spacing).
            long elapsed = stable + gap;
            if (elapsed >= RECOVERY) {
                // Re-enter with inexpensive analysis. Try a higher rate
                // first, then recover search detail one level at a time.
                if (hz < allowed) ceiling = hz == 0 && canUse60 ? 60 : 120;
                else if (reduced > minimum) reduced--;
                stable = 0;
            } else stable = elapsed;
        } else stable = 0;
    }

    /**
     * Successful GPU swaps only. Busy submission and lost events provide
     * pressure signals. Waiting in swap alone must not trigger degradation.
     */
    void record(long start, long submitted, long end, boolean synthetic) {
        if (requested == 0 || period == 0) return;
        long gap = end - lastSwap;
        long draw = submitted - start, cost = end - start;
        if (draw < 0 || cost < draw || cost > SECOND || (started &&
                (gap <= 0 || start - lastSwap > 300 * MS || start - lastSwap < 0))) {
            reset();
            if (draw < 0 || cost < draw || cost > SECOND) return;
        }
        int hz = rate;
        if (!activated && hz > 0) {
            firstActive = start;
            activated = warming = true;
        }
        if (warming && end - firstActive >= STARTUP) warming = false;
        measure(end, synthetic);
        if (started) adapt(hz, start, draw, gap);
        missed = 0;
        burst = false;
        started = true;
        lastSwap = end;
    }

    String stats() {
        int hz = rate;
        int state = mode;
        String reason = state == 1 ? "入力範囲外" : state == 2 ? "等倍" :
                state == 3 ? "温度" : state == 4 ? "処理遅延" : state == 6 ? "描画負荷" : "";
        if (hz == 0) return "補間なし" + (reason.isEmpty() ? "" : "（" + reason + "）");
        String title = "補間目標　" + hz + " fps" +
                (reason.isEmpty() ? "" : "（" + reason + "）") + (valid ? "" : "（時刻待ち）");
        long value = sample;
        if (value == 0) return title + "\nGPU出力　計測中";
        long us = value & 0x1fffffL;
        long fps = (((value >>> 21) & 255) * 10_000_000L + us / 2) / us;
        long span = (us + 50_000) / 100_000;
        boolean old = System.nanoTime() - measuredAt > SECOND;
        return title + "\n" + (old ? "直前の" : "") + "GPU出力　" +
                (fps/10) + "." + (fps%10) + " fps（" + (span/10) + "." + (span%10) + "秒間）" +
                "\n生成　" + ((value >>> 29) & 255) + "コマ・見送り　" + (value >>> 37) + "コマ";
    }
}
