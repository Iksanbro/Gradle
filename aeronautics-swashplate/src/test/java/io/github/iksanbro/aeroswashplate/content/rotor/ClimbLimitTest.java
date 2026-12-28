package io.github.iksanbro.aeroswashplate.content.rotor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClimbLimitTest {
    private static final double GRAVITY = 11.0;
    private static final double STEP = 0.025;

    /**
     * What a craft did on its way.
     */
    private record Climb(double over, double fastest, double settled) {
    }

    /**
     * A craft on its way from one height to another, held by a stabilizer that asks for {@code spring * left - damping * speed}.
     *
     * @param lifts the most its rotors can lift, for its weight; the least is a quarter of it
     */
    private static Climb fly(final double from, final double to, final double spring, final double damping, final double lifts, final boolean limited) {
        double height = from;
        double speed = 0.0;
        double over = 0.0;
        double fastest = 0.0;
        double settled = Double.NaN;
        for (int step = 0; step < 60.0 / STEP; step++) {
            final double left = to - height;
            final double asked = spring * left - damping * speed;
            final double wanted = limited ? ClimbLimit.limit(asked, left, speed, damping, lifts, GRAVITY) : asked;
            speed += Math.max(-0.75 * GRAVITY, Math.min((lifts - 1.0) * GRAVITY, wanted)) * STEP;
            height += speed * STEP;
            over = Math.max(over, (height - to) * Math.signum(to - from));
            fastest = Math.max(fastest, Math.abs(speed));
            if (Math.abs(to - height) > 0.05 || Math.abs(speed) > 0.05) {
                settled = Double.NaN;
            } else if (Double.isNaN(settled)) {
                settled = step * STEP;
            }
        }
        return new Climb(over, fastest, settled);
    }

    @Test
    void farUpWithoutFlyingPastIt() {
        // (this is what it is for)
        assertTrue(fly(7.0, 60.0, 10.0, 5.0, 4.0, false).over > 50.0);
        final Climb climb = fly(7.0, 60.0, 10.0, 5.0, 4.0, true);
        assertTrue(climb.over < 0.01, climb.toString());
        assertTrue(climb.fastest > 13.0 && climb.fastest <= ClimbLimit.FASTEST + 0.01, climb.toString());
        assertTrue(climb.settled < 9.0, climb.toString());
    }

    @Test
    void farDownWithRotorsThatHardlyCarryIt() {
        assertTrue(fly(60.0, 8.0, 10.0, 5.0, 1.4, false).over > 10.0);
        final Climb climb = fly(60.0, 8.0, 10.0, 5.0, 1.4, true);
        assertTrue(climb.over < 0.01, climb.toString());
        assertTrue(climb.settled < 12.0, climb.toString());
        final Climb barely = fly(60.0, 8.0, 10.0, 5.0, 1.1, true);
        assertTrue(barely.over < 0.1, barely.toString());
    }

    @Test
    void whateverTheStabilizerIsSetTo() {
        for (final double spring : new double[]{1.0, 3.0, 10.0, 40.0}) {
            for (final double damping : new double[]{0.0, 1.0, 5.0, 12.0}) {
                for (final double way : new double[]{-250.0, -40.0, -8.0, -0.5, 0.5, 8.0, 40.0, 250.0}) {
                    for (final double lifts : new double[]{1.3, 2.0, 4.0}) {
                        final Climb climb = fly(300.0, 300.0 + way, spring, damping, lifts, true);
                        // (one that hardly brakes goes past its height a little by itself)
                        assertTrue(climb.over < 0.2, spring + " " + damping + " " + way + " " + lifts + ": " + climb);
                        assertTrue(climb.fastest < ClimbLimit.FASTEST + 0.1, climb.toString());
                        // (some are that slow by themselves)
                        assertTrue(damping > 6.0 * spring || climb.settled < 50.0, spring + " " + damping + " " + way + " " + lifts + ": " + climb);
                    }
                }
            }
        }
    }

    @Test
    void closeToItsHeightItDoesWhatTheComputerSays() {
        assertEquals(1.0, ClimbLimit.limit(1.0, 0.2, 0.1, 5.0, 4.0, GRAVITY));
        assertEquals(-1.0, ClimbLimit.limit(-1.0, -0.2, -0.1, 5.0, 4.0, GRAVITY));
        assertEquals(0.5, ClimbLimit.limit(0.5, 0.0, 0.0, 5.0, 4.0, GRAVITY));
        // on its way back it is not held
        assertEquals(90.0, ClimbLimit.limit(90.0, 1.0, -16.0, 5.0, 4.0, GRAVITY), 60.0);
        assertTrue(ClimbLimit.limit(90.0, 1.0, -16.0, 5.0, 4.0, GRAVITY) > 50.0);
        // a stabilizer that only pushes up does not brake by itself
        assertTrue(ClimbLimit.limit(0.0, 1.0, 12.0, 5.0, 4.0, GRAVITY) < -10.0);
        assertEquals(0.0, ClimbLimit.limit(0.0, 30.0, 3.0, 5.0, 4.0, GRAVITY));
    }

    /**
     * It has to know about the ground as far away as it needs to stop above it.
     */
    @Test
    void stopsWithinTheWayItSays() {
        for (final double sinks : new double[]{0.5, 4.0, 15.0}) {
            for (final double lifts : new double[]{1.1, 1.5, 4.0}) {
                double left = -ClimbLimit.stops(sinks, lifts, GRAVITY);
                double speed = -sinks;
                for (int step = 0; step < 60.0 / STEP; step++) {
                    speed += Math.max(-0.75 * GRAVITY, Math.min((lifts - 1.0) * GRAVITY, ClimbLimit.towards(left, speed, 2.0, lifts, GRAVITY))) * STEP;
                    left -= speed * STEP;
                    assertTrue(left < 0.05, sinks + " " + lifts + ": " + left);
                }
                assertEquals(0.0, left, 0.05, sinks + " " + lifts);
            }
        }
        assertEquals(0.0, ClimbLimit.stops(-3.0, 2.0, GRAVITY));
    }
}
