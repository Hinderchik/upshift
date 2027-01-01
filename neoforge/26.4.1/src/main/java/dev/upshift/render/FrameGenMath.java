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
        return reproject(current, previous, dx, dy, dz, new Matrix4f(), new Matrix4f());
    }

    /** Caller owns both scratch matrices. Neither may alias the inputs or each other. */
    static Matrix4f reproject(Matrix4f current, Matrix4f previous, double dx, double dy, double dz,
                              Matrix4f inverse, Matrix4f out) {
        current.invert(inverse);
        return out.set(previous)
            .translate((float) dx, (float) dy, (float) dz)
            .mul(inverse);
    }

    // Halton(2,3) samples 1..8, centered on their exact mean in pixel space.
    private static final float[] HALTON_X = {7/128f,-25/128f,39/128f,-41/128f,23/128f,-9/128f,55/128f,-49/128f};
    private static final float[] HALTON_Y = {-1/6f,1/6f,-7/18f,-1/18f,5/18f,-5/18f,1/18f,7/18f};

    static float nativeJitter(int index, int base) {
        return (base == 2 ? HALTON_X : HALTON_Y)[index & 7];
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
