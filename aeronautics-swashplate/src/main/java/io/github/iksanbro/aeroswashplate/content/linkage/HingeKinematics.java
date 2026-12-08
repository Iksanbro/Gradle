package io.github.iksanbro.aeroswashplate.content.linkage;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Where a pitch link puts a body that can only turn about one axis (a blade on its bearing).
 * <p>
 * The point {@code c0} of the body turns about the axis {@code axis} through {@code hinge}. A rod of length
 * {@code length} ties it to the point {@code target}. With r the arm of c0 around the axis, the distance is
 * |H + r_par + r_perp cos t + (a x r_perp) sin t - P|, which gives A cos t + B sin t = K with two solutions; the one
 * closer to the previous angle is kept, so the linkage moves continuously. When the rod can not reach, the angle
 * that comes closest is used.
 * <p>
 * This class has no Minecraft dependencies so it can be unit tested.
 */
public final class HingeKinematics {
    private HingeKinematics() {
    }

    /**
     * @param hinge    a point on the axis
     * @param axis     unit axis, the angle is right-handed about it
     * @param c0       the linked point of the body at angle 0
     * @param target   the other end of the rod
     * @param length   rod length
     * @param previous the angle to stay close to [rad]
     * @return the angle of the body [rad], in (previous - pi, previous + pi]
     */
    public static double solve(final Vector3dc hinge, final Vector3dc axis, final Vector3dc c0, final Vector3dc target,
                               final double length, final double previous) {
        final Vector3d r = new Vector3d(c0).sub(hinge);
        final Vector3d rPar = new Vector3d(axis).mul(r.dot(axis));
        final Vector3d rPerp = new Vector3d(r).sub(rPar);
        final double rho2 = rPerp.lengthSquared();
        if (rho2 < 1.0e-12) {
            return previous; // the linked point is on the axis: the rod can not turn the body
        }
        final Vector3d w = new Vector3d(axis).cross(rPerp);
        final Vector3d q = new Vector3d(hinge).add(rPar).sub(target);

        final double a = q.dot(rPerp);
        final double b = q.dot(w);
        final double k = (length * length - q.lengthSquared() - rho2) / 2.0;
        final double m = Math.hypot(a, b);
        if (m < 1.0e-12) {
            return previous; // every angle is as good
        }
        final double phase = Math.atan2(b, a);
        final double spread = Math.acos(Math.max(-1.0, Math.min(1.0, k / m)));
        final double first = closest(phase + spread, previous);
        final double second = closest(phase - spread, previous);
        return Math.abs(first - previous) <= Math.abs(second - previous) ? first : second;
    }

    /**
     * @return {@code angle} shifted by whole turns to lie within half a turn of {@code reference}
     */
    public static double closest(final double angle, final double reference) {
        final double twoPi = 2.0 * Math.PI;
        double shifted = angle - twoPi * Math.floor((angle - reference + Math.PI) / twoPi);
        if (shifted - reference > Math.PI) {
            shifted -= twoPi;
        }
        return shifted;
    }

    /**
     * @return the linked point at the given angle
     */
    public static Vector3d pointAt(final Vector3dc hinge, final Vector3dc axis, final Vector3dc c0, final double angle) {
        final Vector3d r = new Vector3d(c0).sub(hinge);
        final double cos = Math.cos(angle);
        final double sin = Math.sin(angle);
        final double dot = r.dot(axis);
        final Vector3d cross = new Vector3d(axis).cross(r);
        return new Vector3d(r).mul(cos).fma(sin, cross).fma(dot * (1 - cos), axis).add(hinge);
    }
}
