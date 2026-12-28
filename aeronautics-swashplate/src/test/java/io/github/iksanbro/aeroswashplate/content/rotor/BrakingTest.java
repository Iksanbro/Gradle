package io.github.iksanbro.aeroswashplate.content.rotor;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.function.DoubleUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A craft that turns to its heading, as its flight computer wants, with rotors that cannot do that much.
 */
class BrakingTest {
    private static final double STEP = 0.025;
    private static final Vector3d UP = new Vector3d(0.0, 1.0, 0.0);
    /**
     * The pitch of the rings goes after what it should be with this delay [s]
     */
    private static final double DELAY = 0.12;

    /**
     * @param over    how far the craft turned past its heading at most [rad]
     * @param settled when it had it for good, within one degree [s]
     * @param behind  how far it was off its heading at most in the last second [rad]
     */
    private record Turned(double over, double settled, double behind) {
    }

    /**
     * @param heading where the craft should point at each time [rad]; it points to 0 first
     * @param rate    how fast it turns first [rad/s]
     * @param most    how hard the rotors can turn it [rad/s^2]
     */
    private static Turned turn(final DoubleUnaryOperator heading, final double rate, final double spring, final double damping, final double most, final boolean limited) {
        final HeadingRate follows = new HeadingRate();
        double at = 0.0;
        double speed = rate;
        double done = 0.0;
        double over = 0.0;
        double settled = 0.0;
        double behind = 0.0;
        final double seconds = 40.0;
        for (int step = 0; step < seconds / STEP; step++) {
            // (a new heading comes once per tick)
            final double to = heading.applyAsDouble(step / 2 * 2 * STEP);
            final double left = to - at;
            final double asked = spring * left - damping * speed;
            final double goes = follows.follow(left, new Quaterniond().rotationY(at), UP, step / 2, STEP);
            final double wanted = limited ? Braking.limit(asked, left, speed - goes, 0.0, 0.7 * most, 2.0) : asked;
            done += (Math.max(-most, Math.min(most, wanted)) - done) * (1.0 - Math.exp(-STEP / DELAY));
            speed += done * STEP;
            at += speed * STEP;
            if (rate == 0.0) {
                over = Math.max(over, (at - to) * Math.signum(to));
            }
            if (Math.abs(to - at) > Math.toRadians(1.0)) {
                settled = step * STEP;
            }
            if (step * STEP > seconds - 1.0) {
                behind = Math.max(behind, Math.abs(to - at));
            }
        }
        return new Turned(over, settled, behind);
    }

    @Test
    void turnsToItsHeadingWithoutTurningPastIt() {
        for (final double most : new double[] {0.15, 0.5, 2.0}) {
            for (final double way : new double[] {0.2, 0.8, 1.5, 3.0}) {
                final String what = "can " + most + " way " + way;
                final Turned loose = turn(t -> way, 0.0, 5.0, 1.0, most, false);
                final Turned turned = turn(t -> way, 0.0, 5.0, 1.0, most, true);
                assertTrue(turned.over < Math.toRadians(1.0), what + ": " + turned);
                // hardly longer than it takes to turn half the way faster and half the way slower
                assertTrue(turned.settled < 1.35 * 2.0 * Math.sqrt(way / most) + 3.0, what + ": " + turned);
                assertTrue(turned.settled < loose.settled, what + ": " + turned + " " + loose);
                assertTrue(turned.behind < Math.toRadians(0.1), what + ": " + turned);
            }
        }
        // (this is what it is for: a long craft swings to and fro for half a minute)
        final Turned swings = turn(t -> 1.5, 0.0, 5.0, 1.0, 0.15, false);
        assertTrue(swings.over > 0.9 && swings.settled > 25.0, swings.toString());
    }

    @Test
    void stopsAfterAHit() {
        for (final double most : new double[] {0.15, 0.5, 2.0}) {
            final Turned loose = turn(t -> 0.0, 0.8, 5.0, 1.0, most, false);
            final Turned stopped = turn(t -> 0.0, 0.8, 5.0, 1.0, most, true);
            assertTrue(stopped.settled < 0.75 * loose.settled, most + ": " + stopped + " " + loose);
            assertTrue(stopped.behind < Math.toRadians(0.1), most + ": " + stopped);
        }
    }

    /**
     * On a curve the heading turns by itself: it is not further behind than without.
     */
    @Test
    void keepsUpWithAHeadingThatTurns() {
        for (final double rate : new double[] {-0.4, 0.1, 0.2, 0.7}) {
            final Turned loose = turn(t -> rate * t, 0.0, 5.0, 1.0, 0.5, false);
            final Turned turned = turn(t -> rate * t, 0.0, 5.0, 1.0, 0.5, true);
            assertEquals(Math.abs(rate) / 5.0, loose.behind, 0.02, "without it");
            assertTrue(turned.behind < loose.behind + Math.toRadians(0.6), rate + ": " + turned + " " + loose);
        }
        // and one that stops all at once, sooner than the craft can (0.3^2 / (2 * 0.5) = 0.09), or jumps
        final Turned stops = turn(t -> 0.3 * Math.min(t, 10.0), 0.0, 5.0, 1.0, 0.5, true);
        assertTrue(stops.over < 0.11 && stops.settled < 14.0 && stops.behind < Math.toRadians(0.1), stops.toString());
        final Turned jumps = turn(t -> t < 8.0 ? 0.0 : 1.5, 0.0, 5.0, 1.0, 0.5, true);
        assertTrue(jumps.over < Math.toRadians(1.0) && jumps.settled < 16.0, jumps.toString());
    }

    @Test
    void knowsHowFastAHeadingTurns() {
        final HeadingRate heading = new HeadingRate();
        double rate = 0.0;
        for (int step = 0; step < 200; step++) {
            // the craft turns too, and leans
            final double at = 0.3 * Math.sin(0.05 * step);
            rate = heading.follow(0.25 * step / 2 * 2 * STEP - at, new Quaterniond().rotationY(at).rotateX(0.1), UP, step / 2, STEP);
        }
        assertEquals(0.25, rate, 0.04);
        // half round and on: the shorter way
        final double before = rate;
        assertEquals(before, heading.follow(-2.0, new Quaterniond(), UP, 100, STEP), 1.0e-12);
        // what was known long ago counts no more
        assertEquals(0.0, heading.follow(0.5, new Quaterniond(), UP, 200, STEP), 1.0e-12);
    }

    @Test
    void saysHowFarItGoesOn() {
        assertEquals(0.0, Braking.stops(-1.0, 3.0));
        for (final double speed : new double[] {0.3, 2.0, 9.0}) {
            double left = Braking.stops(speed, 1.5);
            double now = speed;
            for (int step = 0; step < 40.0 / STEP; step++) {
                now += Math.max(-1.6, Braking.towards(left, now, 0.0, 1.5, 100.0)) * STEP;
                left -= now * STEP;
                assertTrue(left > -0.05, speed + ": " + left);
            }
            assertEquals(0.0, left, 0.05);
        }
    }
}
