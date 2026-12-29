package dev.modernarsenal.optics;

import org.joml.Vector3f;

import java.util.Optional;

/** Pure aiming geometry, no game classes. */
public final class AimMath {

    private static final float EPS = 1e-4F;

    /**
     * Angle to turn about {@code axis} (right-hand rule) so that {@code from} lands on {@code to}, in radians,
     * both projected onto the plane of rotation. Empty when either is (nearly) along the axis.
     */
    public static Optional<Float> signedAngle(Vector3f axis, Vector3f from, Vector3f to) {
        Vector3f n = new Vector3f(axis).normalize();
        Vector3f a = new Vector3f(from).fma(-from.dot(n), n);
        Vector3f b = new Vector3f(to).fma(-to.dot(n), n);
        if (a.lengthSquared() < EPS || b.lengthSquared() < EPS) return Optional.empty();
        Vector3f cross = a.cross(b, new Vector3f());
        return Optional.of((float) Math.atan2(n.dot(cross), a.dot(b)));
    }

    private AimMath() {}
}
