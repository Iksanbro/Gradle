package io.github.iksanbro.aeroswashplate.foundation;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * A rotor is a body of its own. When it is assembled, its blocks face the same way as those of the craft. The craft can be turned as
 * blocks after that: it lands facing another way and is put back into the world, or a schematic of a craft that stands in the world is
 * turned. The rotor is only turned as a body then, its blocks keep their places. For a mast that stands upright this is just another angle
 * of the rotor. The axis of one that lies on its side (a tail rotor) runs along other blocks of the craft than before, or along the same
 * ones the other way round: besides the angle of the rotor there is a turn between the two.
 */
public final class MastTurn {
    private MastTurn() {
    }

    /**
     * @param rotorAxis the way the hub faces among the blocks of the rotor
     * @param craftAxis the way the mount faces among the blocks of the craft
     * @return what takes a direction among the blocks of the rotor to the one among those of the craft, with the rotor at angle 0
     */
    public static Quaterniond between(final Vector3dc rotorAxis, final Vector3dc craftAxis) {
        final double along = rotorAxis.dot(craftAxis);
        if (along > 0.5) {
            return new Quaterniond();
        }
        if (along < -0.5) {
            // half a turn: blocks are only turned about the vertical
            return Math.abs(rotorAxis.y()) < 0.5 ? new Quaterniond(0.0, 1.0, 0.0, 0.0) : new Quaterniond(1.0, 0.0, 0.0, 0.0);
        }
        final Vector3d about = rotorAxis.cross(craftAxis, new Vector3d()).normalize();
        return new Quaterniond().fromAxisAngleRad(about.x, about.y, about.z, Math.PI / 2.0);
    }

    /**
     * @param relative orientation of the rotor, seen from the craft
     * @param turn     the turn {@link #between} their blocks
     * @param axis     what the angle is counted about (right-handed), among the blocks of the craft
     * @return the angle of the rotor [rad]
     */
    public static double angle(final Quaterniondc relative, final Quaterniondc turn, final Vector3dc axis) {
        final Quaterniond spin = turn.conjugate(new Quaterniond()).premul(relative);
        return 2.0 * Math.atan2(spin.x * axis.x() + spin.y * axis.y() + spin.z * axis.z(), spin.w);
    }
}
