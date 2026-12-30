package dev.upshift.render;

import org.joml.Quaternionf;
import org.joml.Matrix4f;

/**
 * Small, dependency-free helpers used by the frame generator. Kept separate from
 * {@link FrameGenPresenter} so the maths can be unit tested without booting the
 * game or touching GPU state.
 */
public final class FrameGenMath {
    private FrameGenMath() {
    }

    /** Convert a current clip coordinate into the previous camera's clip space. */
    public static Matrix4f reproject(Matrix4f current, Matrix4f previous, double dx, double dy, double dz) {
        return new Matrix4f(previous)
            .translate((float) dx, (float) dy, (float) dz)
            .mul(new Matrix4f(current).invert());
    }

    /** Apply subpixel jitter after perspective division without changing camera state. */
    public static Matrix4f jitter(Matrix4f projection, float x, float y, Matrix4f destination) {
        return destination.translation(2 * x, -2 * y, 0).mul(projection);
    }

    /**
     * Angle of a quaternion in radians, folded into the 0..PI range.
     */
    public static float stepAngle(Quaternionf quaternion) {
        float w = Math.min(1.0f, Math.abs(quaternion.w));
        return 2.0f * (float)Math.acos(w);
    }
}
