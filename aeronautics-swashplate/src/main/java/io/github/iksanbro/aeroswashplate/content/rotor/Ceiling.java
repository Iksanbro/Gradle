package io.github.iksanbro.aeroswashplate.content.rotor;







import java.util.function.DoubleUnaryOperator;

/**
 * Keeps a craft that is to go up as far as it can from bouncing off the end of the air.
 * <p>
 * The air gets thinner the higher a craft flies, until its rotors only just carry it with all the pitch they have. Told to go on, it flew past that
 * with the speed it had, fell back into the air, and went up again, for ever. So it only climbs to where the air still carries it, and gets
 * slower on its way there.
 * <p>
 * Has no Minecraft dependencies so it can be unit tested.
 */
final class Ceiling {
    /**
     * How far it looks up and down [m]: a craft that climbs as fast as it may stops on less
     */
    static final double LOOKS = 48.0;
    /**
     * How much more than its weight the rotors have to lift
     */
    static final double SPARE = 1.08;
    /**
     * A craft that is already higher than that sinks no faster than this [m/s]: it may be only for a moment that its rotors turn too slowly
     */
    private static final double SINKS = 1.0;
    /**
     * How soon it does [1/s]
     */
    private static final double SOON = 2.0;

    private Ceiling() {
    }

    /**
     * @param air    how dense the air is that much higher than the craft is [m]
     * @param needed how dense it has to be to carry it
     * @return how much higher the air carries it [m], infinite if it does so as far as it looks; negative if it does not carry it where it is
     */
    static double room(final DoubleUnaryOperator air, final double needed) {
        if (!(needed > 0.0) || air.applyAsDouble(LOOKS) >= needed) {
            return Double.POSITIVE_INFINITY;
        }
        double carried = -LOOKS;
        double not = LOOKS;
        if (air.applyAsDouble(0.0) >= needed) {
            carried = 0.0;
        } else if (air.applyAsDouble(carried) >= needed) {
            not = 0.0;
        } else {
            return -LOOKS;
        }
        while (not - carried > 0.02) {
            final double middle = 0.5 * (carried + not);
            if (air.applyAsDouble(middle) >= needed) {
                carried = middle;
            } else {
                not = middle;
            }
        }
        return carried;
    }

    /**
     * @param room    how much higher the air carries the craft [m]
     * @param climbs  how fast it climbs [m/s]
     * @param gravity [m/s^2]
     * @return the most its speed may change by, for it to climb no further than that [m/s^2]
     */
    static double most(final double room, final double climbs, final double gravity) {
        if (room == Double.POSITIVE_INFINITY) {
            return room;
        }
        return room > 0.0 ? ClimbLimit.towards(room, climbs, SOON, SPARE, gravity) : SOON * (Math.max(-SINKS, SOON * room) - climbs);
    }
}
