package dev.upshift.setup;

import java.util.Arrays;

/** Pure decision logic, independent of Minecraft and the render thread. */
public final class BenchPlan {
    public static final long PHASE = 3_000_000_000L;
    public static final long STALL = 600_000_000L;
    public enum Priority { QUALITY, BALANCE, SPEED }

    public record Result(int scale, double fps, double p95) {
        public boolean stable(int hz) { return fps >= hz && p95 <= 1000.0 / hz; }
        public double ms() { return 1000.0 / fps; }
    }

    private final long[] frames = new long[16384];
    private int count;
    private long elapsed;

    public void add(long ns) {
        if (ns <= 0 || count == frames.length) return;
        frames[count++] = ns;
        elapsed += ns;
    }

    public Result finish(int scale) {
        if (count < 4) { reset(); return null; }
        Arrays.sort(frames, 0, count);
        var result = new Result(scale, count * 1e9 / elapsed, frames[(count * 95 - 1) / 100] / 1e6);
        reset();
        return result;
    }

    public void reset() { count = 0; elapsed = 0; }

    public static int first(Priority priority, Result base, int hz) {
        if (base.fps >= hz || priority == Priority.QUALITY) return 100;
        return priority == Priority.SPEED && base.fps < hz * .65 ? 59 : 77;
    }

    public static int next(Priority priority, Result first, int hz) {
        if (first.stable(hz)) return 100;
        return switch (priority) {
            case QUALITY -> 77;
            case BALANCE -> first.scale == 100 && first.fps >= .85 * hz ? 77 : 67;
            case SPEED -> first.scale <= 59 || first.fps < hz * .60 ? 50 :
                first.fps < hz * .80 ? 59 : 67;
        };
    }

    public static Result choose(Result base, Result a, Result b, int hz) {
        // For a repeated profile keep the less optimistic of the two trials.
        if (a != null && b != null && a.scale == b.scale) {
            a = new Result(a.scale, Math.min(a.fps, b.fps), Math.max(a.p95, b.p95));
            b = null;
        }
        Result best = base;
        for (Result r : new Result[]{a,b}) {
            if (r == null || r.scale == 0) continue;
            if (r.scale == 100 && r.stable(hz)) return r;
            if (r.p95 > base.p95 || r.fps <= base.fps) continue;
            if (best == base || (r.stable(hz) && best.stable(hz) ? r.scale > best.scale : r.fps > best.fps))
                best = r;
        }
        return best;
    }
}