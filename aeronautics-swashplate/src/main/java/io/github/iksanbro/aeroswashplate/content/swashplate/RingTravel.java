package io.github.iksanbro.aeroswashplate.content.swashplate;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * How a ring gets to where its signals want it. A ring that is there within a tick makes the thrust jump with every change of
 * a signal: the lift is proportional to the pitch.
 * <p>
 * This class has no Minecraft dependencies so it can be unit tested.
 */
public final class RingTravel {
    /**
     * Part of the way left that a ring that steers goes in a tick
     */
    private static final double SOFT = 0.3;
    /**
     * A ring this close to its target is there [deg]
     */
    private static final double CLOSE = 0.01;

    private RingTravel() {
    }

    /**
     * For the height of a ring, which is the thrust: the same step in every tick, so the thrust changes evenly. The way from
     * no signal to a full one takes the same time whatever pitch it stands for; a small change is there sooner.
     *
     * @param now         where the ring stands [deg]
     * @param target      where the signals want it [deg]
     * @param range       pitch at a full signal [deg]
     * @param strokeTicks time for the way there from no signal [ticks], 0 for as quickly as it can
     * @param fastest     what can move it by at most in a tick (its shaft) [deg]
     * @return where it stands a tick later
     */
    public static double evenly(final double now, final double target, final double range, final double strokeTicks, final double fastest) {
        // (a range that was made smaller than the ring stands high does not hold it up there)
        final double stroke = Math.max(1.0, Math.max(Math.abs(range), Math.abs(now)));
        final double step = Math.min(fastest, strokeTicks > 0.0 ? stroke / strokeTicks : Double.POSITIVE_INFINITY);
        return now + clamp(target - now, step);
    }

    /**
     * For what steers the craft (tilt, differential) and leaves the thrust as it is: most of the way within a few ticks. A
     * signal given for a moment turns the craft as far as it always did, only spread over a few more ticks: what this adds at
     * the end is what it takes away at the beginning. A limited speed would swallow short signals.
     *
     * @param fastest what can move it by at most in a tick (its shaft) [deg]
     */
    public static double softly(final double now, final double target, final double fastest) {
        final double left = target - now;
        return Math.abs(left) <= CLOSE ? now + clamp(left, fastest) : now + clamp(SOFT * left, fastest);
    }

    /**
     * The same for a tilt.
     *
     * @param now where the ring stands [deg], set to where it stands a tick later
     */
    public static void softly(final Vector3d now, final Vector3dc target) {
        if (now.distanceSquared(target) <= CLOSE * CLOSE) {
            now.set(target);
        } else {
            now.lerp(target, SOFT);
        }
    }

    private static double clamp(final double value, final double limit) {
        return Math.max(-limit, Math.min(limit, value));
    }
}
