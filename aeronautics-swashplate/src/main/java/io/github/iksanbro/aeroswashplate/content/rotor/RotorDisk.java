package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * The rotor disk as a gyroscope.
 * <p>
 * The blades of a rotor flap: they rise where they have more pitch instead of lifting harder there. The disk they sweep
 * is a gyroscope of its own. It keeps its plane in space, and the air on the blades pulls it towards where the mast and
 * the cyclic pitch put it: the heavier the blades against the air on them, the later it follows ({@link #followTime}).
 * <p>
 * The craft hangs on that disk in two ways. The thrust leans with the disk, and the blades, held half a block off the
 * axis, pull outwards in the plane of the disk: when it is not square to the mast, their centrifugal force turns the
 * craft after it ({@link #hubStiffness}), by the square of the speed. So a turning rotor holds its craft: when something
 * tilts the craft the disk stays behind and pulls it back, the harder the faster it turns. This goes the same way
 * whichever way the rotor turns: the two rotors of a coaxial pair add up, while what would turn the craft aside (the
 * precession of a gyroscope) cancels between them.
 */
public final class RotorDisk {
    /**
     * Time for the disk of a rotor whose blades are part of it (not carried by a hub, their mass not known) to follow
     * the mast, times the spin of the rotor [rad]
     */
    public static final double LAG = 2.0;
    /**
     * A disk that hardly feels the air (no air, blades edge-on) follows no later than this [s]
     */
    private static final double SLOWEST = 0.6;

    private RotorDisk() {
    }

    /**
     * @param inertia   moment of inertia of the blades about the rotor axis [kpg m^2]
     * @param spin      spin of the rotor [rad/s]
     * @param airMoment moment of the air on the blades per radian of cyclic pitch [Nm/rad]
     * @return time constant the disk follows the mast and the cyclic pitch with [s]: its angular momentum against the
     * moment that turns it. The air on the blades grows with the speed like the angular momentum does (the forces of
     * sails are linear in speed), so this hardly depends on the speed.
     */
    public static double followTime(final double inertia, final double spin, final double airMoment) {
        final double momentum = inertia * Math.abs(spin);
        if (!(momentum > 0.0)) {
            return 0.0;
        }
        return airMoment > momentum / SLOWEST ? momentum / airMoment : SLOWEST;
    }

    /**
     * @param hubMoment half the sum over the blades of mass, distance of its center from its hinge and distance of the
     *                  hinge from the axis [kpg m^2]
     * @param spin      spin of the rotor [rad/s]
     * @return moment that turns the craft after a disk not square to the mast [Nm/rad]
     */
    public static double hubStiffness(final double hubMoment, final double spin) {
        return hubMoment * spin * spin;
    }

    /**
     * Moves the disk one step towards where the mast and the cyclic pitch put it.
     *
     * @param normal   the normal of the disk in world space (unit), moved in place
     * @param target   where the mast and the cyclic pitch put it (unit, world space)
     * @param time     time constant it follows with [s], 0 for a disk that stands where the mast puts it
     * @param timeStep length of the step [s]
     * @param maxLag   the disk never lags further behind than this [rad]
     * @return normal
     */
    public static Vector3d follow(final Vector3d normal, final Vector3dc target, final double time, final double timeStep,
                                  final double maxLag) {
        if (!(time > 1.0e-4) || !Double.isFinite(normal.x) || normal.lengthSquared() < 0.5) {
            return normal.set(target);
        }
        final double keep = Math.exp(-timeStep / time);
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
