package io.github.iksanbro.aeroswashplate.content.swashplate;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * The tilt and height of a swashplate, expressed as blade pitch.
 * <p>
 * The pitch a blade receives depends on where it is around the rotor disk:
 * {@code pitch(d) = collective + cyclic . d}, where {@code d} is the unit direction from the rotor axis to the blade,
 * in the (non-rotating) frame of the swashplate. This is exactly what the rotating ring of a real swashplate does:
 * the height of the tilted plate under a pitch link is the pitch of its blade.
 *
 * @param collectiveDeg pitch added to every blade [deg]
 * @param cyclicDeg     cyclic tilt vector [deg per unit of direction], perpendicular to the rotor axis
 */
public record SwashplateState(double collectiveDeg, Vector3dc cyclicDeg) {

    public static final SwashplateState NEUTRAL = new SwashplateState(0.0, new Vector3d());

    /**
     * How redstone signals on the swashplate faces are interpreted.
     */
    public enum Mixing {
        /**
         * Equal signals on every face give collective pitch; a face with a stronger signal tilts the plate towards it
         * (that side gets less pitch), and the thrust and the craft tilt that way too (like the 4 servos of a real
         * swashplate, the stick pushed towards that face).
         */
        SERVOS,
        /**
         * The same under a ring of its own for the thrust: what all four faces have in common still raises the plate, but one
         * face alone only tilts it. With {@link #SERVOS} every tilt raises the plate, too, by a quarter of the signal, and a
         * craft that hovers with one or two degrees of pitch was thrown up whenever it was tilted.
         */
        SERVOS_UNDER_THRUST_RING,
        /**
         * Only tilt: the plate tilts towards powered faces, opposite faces cancel. No collective.
         */
        CYCLIC_ONLY,
        /**
         * Only height: the strongest signal sets collective pitch for every blade. No cyclic.
         */
        COLLECTIVE_ONLY
    }

    /**
     * Builds the swashplate state from how strong the signal on each side face is.
     *
     * @param levels     part of a full signal per face, 0..1 (redstone 15 is a full one)
     * @param directions unit direction of each face (perpendicular to the rotor axis)
     * @param rangeDeg   pitch produced by a full signal
     * @param mixing     how to combine the faces
     */
    public static SwashplateState fromLevels(final double[] levels, final Vector3dc[] directions, final double rangeDeg,
                                             final Mixing mixing) {
        if (levels.length != directions.length) {
            throw new IllegalArgumentException("levels and directions must have the same length");
        }

        final int count = levels.length;
        if (count == 0) {
            return NEUTRAL;
        }

        double sum = 0.0;
        double max = 0.0;
        double common = Double.POSITIVE_INFINITY;
        final Vector3d tilt = new Vector3d();

        for (int i = 0; i < count; i++) {
            final double height = Math.max(0.0, Math.min(1.0, levels[i])) * rangeDeg;
            sum += height;
            // (the range is negative for a plate that works the other way round)
            max = Math.abs(height) > Math.abs(max) ? height : max;
            common = Math.abs(height) < Math.abs(common) ? height : common;
            tilt.fma(height, directions[i]);
        }

        // The plate tilts towards the stronger faces: less pitch on that side. The rotor disk dips where its blades have
        // less pitch, so its thrust, and the craft, tilt towards the powered face, whatever the rotor.
        return switch (mixing) {
            // least-squares plane through the servo heights: h(d) = mean + (sum h_i d_i) / 2 . d (for 4 servos at 90 degrees)
            case SERVOS -> new SwashplateState(sum / count, tilt.mul(-2.0 / count));
            case SERVOS_UNDER_THRUST_RING -> new SwashplateState(common, tilt.mul(-2.0 / count));
            // full signal on one face gives the full range of tilt
            case CYCLIC_ONLY -> new SwashplateState(0.0, clampLength(tilt.negate(), Math.abs(rangeDeg)));
            case COLLECTIVE_ONLY -> new SwashplateState(max, new Vector3d());
        };
    }

    private static Vector3d clampLength(final Vector3d vector, final double maxLength) {
        final double length = vector.length();
        if (length > maxLength && length > 0.0) {
            vector.mul(maxLength / length);
        }
        return vector;
    }

    /**
     * @param directionInPlateFrame unit direction from the rotor axis towards the blade, in the swashplate frame
     * @return the pitch offset for a blade in that direction [deg]
     */
    public double pitchAt(final Vector3dc directionInPlateFrame) {
        return this.collectiveDeg + this.cyclicDeg.dot(directionInPlateFrame);
    }

    /**
     * @return this state with more collective pitch
     */
    public SwashplateState plusCollective(final double degrees) {
        return degrees == 0.0 ? this : new SwashplateState(this.collectiveDeg + degrees, new Vector3d(this.cyclicDeg));
    }

    public boolean isNeutral() {
        return this.collectiveDeg == 0.0 && this.cyclicDeg.lengthSquared() == 0.0;
    }
}
