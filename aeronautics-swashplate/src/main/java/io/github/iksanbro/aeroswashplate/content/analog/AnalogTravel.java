package io.github.iksanbro.aeroswashplate.content.analog;

/**
 * Where the plate of an analog bearing should stand, and how it gets there: it starts and stops gently, so that neither
 * what is on it nor the craft it sits on gets a jerk from a signal that jumps.
 * <p>
 * This class has no Minecraft dependencies so it can be unit tested.
 */
public final class AnalogTravel {
    /**
     * Time from standstill to full speed, and back [ticks]
     */
    static final double START_TICKS = 5.0;
    /**
     * A plate that has to stop short or turn back slows down this many times as hard
     */
    static final double BRAKE = 2.0;
    /**
     * This close is there [deg]
     */
    private static final double CLOSE = 1.0e-6;

    private AnalogTravel() {
    }

    /**
     * @param towards how strong the signal of the face is the mark turns to by a positive angle, 0..1
     * @param away    how strong that of the opposite face is, 0..1
     * @param range   angle at a difference of a full signal [deg]
     * @return the angle for these signals, towards the face with the stronger one [deg]
     */
    public static double wanted(final double towards, final double away, final double range) {
        return range * Math.max(-1.0, Math.min(1.0, towards - away));
    }

    /**
     * One tick on the way.
     *
     * @param angle   where the plate stands [deg]
     * @param rate    how far it moved in the last tick [deg]
     * @param wanted  where it should stand [deg]
     * @param fastest how far it can move in a tick [deg]
     * @return how far it moves in this tick [deg]
     */
    public static double step(final double angle, final double rate, final double wanted, final double fastest) {
        final double left = wanted - angle;
        final double distance = Math.abs(left);
        final double sense = distance > CLOSE ? Math.signum(left) : -Math.signum(rate);
        final double gain = fastest / START_TICKS;
        // as fast as it can be and still slow down to a stop there, by the same gain in every tick
        final double stoppable = gain * (Math.sqrt(0.25 + 2.0 * distance / gain) - 0.5);
        final double most = Math.min(distance, Math.min(stoppable, fastest));

        final double speed = rate * sense;
        final double next;
        if (speed < 0.0) {
            // on its way to somewhere else: it has to turn back
            next = Math.min(speed + BRAKE * gain, Math.min(gain, most));
        } else {
            next = Math.max(Math.min(speed + gain, most), speed - BRAKE * gain);
        }
        return next * sense;
    }

    /**
     * @return whether a plate that stands (or passes) this close to where it should be is there
     */
    public static boolean isThere(final double angle, final double wanted) {
        return Math.abs(wanted - angle) <= CLOSE;
    }
}
