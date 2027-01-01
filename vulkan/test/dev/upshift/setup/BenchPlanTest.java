package dev.upshift.setup;

import org.junit.jupiter.api.Test;
import static dev.upshift.setup.BenchPlan.*;
import static org.junit.jupiter.api.Assertions.*;

class BenchPlanTest {
    private final Result base = new Result(0, 60, 22);

    @Test void nativeWinsWhenStable() {
        var nativeAA = new Result(100, 65, 16);
        assertSame(nativeAA, choose(base, nativeAA, new Result(67, 94, 12), 60));
    }

    @Test void rejectBadTailAndRespectQualityFloor() {
        var slow = new Result(100, 45, 28);
        assertEquals(77, next(Priority.QUALITY, slow, 120));
        assertEquals(67, next(Priority.BALANCE, slow, 120));
        assertEquals(50, next(Priority.SPEED, slow, 120));
        assertSame(base, choose(base, slow, new Result(50, 90, 24), 120));
        assertSame(base, choose(base, null, null, 60));
    }

    @Test void preferHigherResolutionWhenBothMeetTarget() {
        var better = new Result(77, 80, 14);
        assertSame(better, choose(base, better, new Result(67, 98, 13), 60));
    }

    @Test void percentileAndReset() {
        var plan = new BenchPlan();
        for (int i = 20; i > 0; i--) plan.add(i * 1_000_000L);
        var r = plan.finish(100);
        assertEquals(19.0, r.p95());
        assertEquals(10.5, r.ms(), 1e-6);
        assertNull(plan.finish(100));
    }
}