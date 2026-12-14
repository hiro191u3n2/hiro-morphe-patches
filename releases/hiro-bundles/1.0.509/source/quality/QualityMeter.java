package app.hiro.mxplay;

/**
 * One writer on the GL thread, one occasional reader on the UI thread.
 * Observe completed EGL swaps only. Neither decoder PTS nor display Hz is
 * evidence that an intermediate picture was produced.
 */
final class QualityMeter {
    private static final long SECOND = 1_000_000_000L;
    private static final long STALL = 400_000_000L;
    private static final long MIN_SPAN = 400_000_000L;
    private static final int MASK = 255;
    private final long[] times = new long[MASK+1];
    private final byte[] kinds = new byte[MASK+1];

    // Low byte counts valid entries. High bits give the next write index and
    // an epoch. Keep a spare slot so the newest published window stays intact
    // during the next write. A reset publishes a new epoch with no samples.
    private volatile long cursor;

    void reset() {
        cursor = (cursor + 256L) & ~255L;
    }

    // source is the first successful swap for this input. It may itself be a
    // synthetic frame. A phase skipped by the scheduler never calls record().
    void record(long now, boolean source, boolean synthetic) {
        long old = cursor;
        int size = (int)old & MASK;
        int pos = (int)(old >>> 8) & MASK;
        if (size > 0) {
            long gap = now - times[(pos-1) & MASK];
            if (gap <= 0 || gap > STALL) size = 0;
        }
        times[pos] = now;
        kinds[pos] = (byte)((source ? 1 : 0) | (synthetic ? 2 : 0));
        cursor = ((old + 256L) & ~255L) | Math.min(size+1, MASK);
    }

    boolean recent(long now) {
        long snap = cursor;
        // The GL thread may have swapped since the caller captured now.
        int count = (int)snap & MASK, pos = (int)(snap >>> 8);
        for (int i=1; i<=count; i++) {
            long age = now - times[(pos-i) & MASK];
            if (age >= 0) return age <= STALL;
        }
        return false;
    }

    private static String rate(int count, long span) {
        if (count < 2 || span < MIN_SPAN) return "計測中";
        long tenths = ((count-1)*10L*SECOND + span/2) / span;
        return (tenths/10) + "." + (tenths%10) + "fps";
    }

    // Formatting, counting and rate division are done only for a visible HUD.
    String summary(long now, int requested, int effective, String reason) {
        for (int attempt=0; attempt<3; attempt++) {
            long snap = cursor;
            int count = (int)snap & MASK, pos = (int)(snap >>> 8);
            int frames=0, sources=0, generated=0;
            long first=0, last=0, firstInput=0, lastInput=0;
            for (int i=1; i<=count; i++) {
                int slot = (pos-i) & MASK;
                long time = times[slot], age = now-time;
                if (age < 0) continue; // New swap arrived during the UI query.
                if (age > SECOND || (frames==0 && age > STALL)) break;
                if (frames++==0) last=time;
                first=time;
                int flags=kinds[slot];
                if ((flags & 1)!=0) {
                    if (sources++==0) lastInput=time;
                    firstInput=time;
                }
                // At exactly one second the oldest swap anchors the rate,
                // but belongs to the previous count interval.
                if ((flags & 2)!=0 && age < SECOND) generated++;
            }
            if (snap!=cursor) continue;
            String status;
            if (requested==0) status="オフ";
            else if (effective==0 && ("切替中".equals(reason) || "再生待ち".equals(reason)
                    || "入力を計測中".equals(reason))) status="待機（"+reason+"）";
            else if (effective==0)
                status="停止" + (reason==null || reason.isEmpty() ? "" : "（"+reason+"）");
            else if (frames==0) status="待機（出力待ち）";
            else if (generated==0) status="待機 " + effective + "fps目標・生成0コマ";
            else status="動作中 " + effective + "fps目標・生成" + generated + "コマ";
            String input = sources==0 || now-lastInput > STALL ? "計測中" :
                    rate(sources,lastInput-firstInput);
            return "補間　" + status + "\n入力 " + input + "　GPU " + rate(frames,last-first);
        }
        return "補間　待機（再計測）\n入力 計測中　GPU 計測中";
    }
}
