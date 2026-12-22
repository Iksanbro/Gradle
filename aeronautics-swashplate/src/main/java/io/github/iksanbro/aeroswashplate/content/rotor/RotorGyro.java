package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * The angular momentum of a rotor that its craft feels.
 * <p>
 * The rotor spins relative to the craft at {@code spin} about {@code axis}: its angular momentum relative to the craft
 * is L = I &omega; along the axis. When the drive changes the spin, the craft gives the rotor that momentum and turns the
 * other way. Two alike rotors turning against each other cancel. The disk of the rotor as a gyroscope, which keeps its
 * plane while the craft turns, is {@link RotorDisk}: on its hinges it does not twist the craft aside.
 * <p>
 * The part of the rotor's momentum that comes from the craft turning (the rotor is held at its speed relative to the
 * craft) is part of the craft itself: Sable carries the mass of the rotor with the craft.
 */
public final class RotorGyro {
    private RotorGyro() {
    }

    /**
     * @param axis     the rotor axis, a unit vector in world space
     * @param inertia  moment of inertia of the rotor about its axis [kpg m^2]
     * @param spin     spin of the rotor relative to the craft about the axis now [rad/s]
     * @param lastSpin that spin one step ago, NaN if the rotor was not turning then (no spin-up torque)
     * @param dest     set to the angular impulse on the craft over the step, in world space [Nms]
     * @return dest
     */
    public static Vector3d craftImpulse(final Vector3dc axis, final double inertia, final double spin, final double lastSpin,
                                        final Vector3d dest) {
        dest.zero();
        if (!Double.isNaN(lastSpin)) {
            // the momentum the drive gives the rotor comes from the craft
            dest.fma(-inertia * (spin - lastSpin), axis);
        }
        return dest;
    }
}
