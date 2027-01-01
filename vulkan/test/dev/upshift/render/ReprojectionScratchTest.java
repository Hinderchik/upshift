package dev.upshift.render;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ReprojectionScratchTest {
    @Test
    void nativeJitterHasNoDriftAndNeverExceedsHalfAPixel() {
        for (int base : new int[]{2, 3}) {
            float sum = 0;
            for (int i = 0; i < 8; i++) {
                float offset = FrameGenMath.nativeJitter(i, base);
                assertTrue(Math.abs(offset) <= 0.5f);
                assertEquals(offset, FrameGenMath.nativeJitter(i + 8, base));
                sum += offset;
            }
            assertEquals(0f, sum, 1e-6f);
        }
    }

    @Test
    void reusingDestinationsPreservesCameraMatricesAcrossFramesAndCuts() {
        var inverse = new Matrix4f();
        var out = new Matrix4f();
        var current = new Matrix4f().setPerspective(1.3f, 1.6f, 1000f, .1f, true).rotateY(.12f);
        var previous = new Matrix4f(current).rotateX(.1f);
        var currentCopy = new Matrix4f(current);
        var previousCopy = new Matrix4f(previous);

        for (int i = 0; i < 3; i++) {
            boolean cut = i == 1;
            var source = cut ? current : previous;
            float dx = cut ? 0f : i + .5f;
            var expected = new Matrix4f(source).translate(dx, 0, -dx).mul(new Matrix4f(current).invert());
            assertSame(out, FrameGenMath.reproject(current, source, dx, 0, -dx, inverse, out));
            assertTrue(expected.equals(out, 1e-6f));
            assertEquals(currentCopy, current);
            assertEquals(previousCopy, previous);
        }
    }
}
