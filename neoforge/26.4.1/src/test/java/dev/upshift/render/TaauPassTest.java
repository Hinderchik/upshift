package dev.upshift.render;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TaauPassTest {
    private static Matrix4f projection() {
        return new Matrix4f().setPerspective((float) Math.toRadians(90), 1f, 1000f, 0.1f, true);
    }

    @Test
    void invertedProjectionPreservesReversedDepth() {
        var p = projection();
        var inverse = new Matrix4f(p).invert();
        for (float distance : new float[]{0.1f, 2f, 1000f}) {
            var ndc = p.transformProject(new Vector3f(0, 0, -distance));
            if (distance == 0.1f) assertEquals(1f, ndc.z, 1e-5f);
            if (distance == 1000f) assertEquals(0f, ndc.z, 1e-5f);
            assertEquals(-distance, inverse.transformProject(ndc).z, distance * 1e-4f);
        }
    }

    @Test
    void currentToPreviousIncludesTranslationRotationAndFov() {
        var current = projection().rotateY(0.13f);
        var previous = new Matrix4f().setPerspective(1.25f, 1.6f, 1000f, 0.1f, true).rotateX(0.08f);
        var point = new Vector3f(0.5f, 0.25f, -5f);
        var ndc = current.transformProject(new Vector3f(point));
        var warp = FrameGenMath.reproject(current, previous, 1, -0.5, 0.2);
        var expected = previous.transformProject(point.add(1f, -0.5f, 0.2f));
        assertTrue(expected.equals(warp.transformProject(ndc), 1e-5f));
    }

    @Test
    void jitterIsIndependentOfDepthAndDoesNotAccumulate() {
        var clean = projection();
        var shifted = new Matrix4f();
        for (float z : new float[]{-1f, -100f}) {
            FrameGenMath.jitter(clean, 0.001f, 0.002f, shifted);
            var position = shifted.transformProject(new Vector3f(0, 0, z));
            assertEquals(0.002f, position.x, 1e-6f);
            assertEquals(-0.004f, position.y, 1e-6f);
            assertEquals(projection(), clean);
        }
    }
}
