package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * The rotor disk as a gyroscope.
 * <p>
 * The blades of a real rotor flap on their hinges, and the disk they sweep is a gyroscope of its own: it keeps its
 * plane in space, and the air on the blades pulls it towards where the mast and the cyclic pitch put it. That takes a
 * time that falls with the speed of the rotor, about {@code LAG / spin} (16 / (Lock number &times; spin) for a real
 * rotor). When the craft tilts, the disk follows a little late, its thrust leans against the turn and slows it: a
 * spinning rotor holds its craft steady, the more the faster it turns. The hinges keep the gyroscopic moment of the
 * disk off the craft, so the craft is not turned aside by it.
 */
public final class RotorDisk {
    /**
     * Time for the disk to follow the mast, times the spin of the rotor [rad]: about 0.3 s at 64 RPM, 0.07 s at 256
     */
    public static final double LAG = 2.0;

    private RotorDisk() {
    }

    /**
     * Moves the disk one step towards where the mast and the cyclic pitch put it.
     *
     * @param normal   the normal of the disk in world space (unit), moved in place
     * @param target   where the mast and the cyclic pitch put it (unit, world space)
     * @param spin     spin of the rotor [rad/s]
     * @param timeStep length of the step [s]
     * @param maxLag   the disk never lags further behind than this [rad]
     * @return normal
     */
    public static Vector3d follow(final Vector3d normal, final Vector3dc target, final double spin, final double timeStep,
                                  final double maxLag) {
        final double speed = Math.abs(spin);
        if (speed < 1.0e-3 || !Double.isFinite(normal.x) || normal.lengthSquared() < 0.5) {
            // no disk to speak of: the blades stand where the mast puts them
            return normal.set(target);
        }
        final double keep = Math.exp(-timeStep * speed / LAG);
        normal.mul(keep).fma(1.0 - keep, target).normalize();
        final double cos = Math.max(-1.0, Math.min(1.0, normal.dot(target)));
        final double lag = Math.acos(cos);
        if (lag > maxLag) {
            // back to the limit, in the plane of the two
            final Vector3d across = new Vector3d(normal).fma(-cos, target);
            final double length = across.length();
            if (length > 1.0e-9) {
                across.div(length);
                normal.set(target).mul(Math.cos(maxLag)).fma(Math.sin(maxLag), across);
            } else {
                normal.set(target);
            }
        }
        return normal;
    }
}
