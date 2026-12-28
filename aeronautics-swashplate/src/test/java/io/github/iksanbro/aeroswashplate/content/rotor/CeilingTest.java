package io.github.iksanbro.aeroswashplate.content.rotor;

import org.junit.jupiter.api.Test;

import java.util.function.DoubleUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CeilingTest {
    private static final double GRAVITY = 11.0;
    private static final double STEP = 0.025;

    /**
     * Air that gets thinner evenly and ends at 320 m.
     */
    private static double air(final double height) {
        return Math.max(0.0, Math.min(1.0, (320.0 - height) / 250.0));
    }

    @Test
    void findsWhereTheAirIsTooThin() {
        final DoubleUnaryOperator from300 = higher -> air(300.0 + higher);
        assertEquals(10.0, Ceiling.room(from300, 0.04), 0.03);
        assertEquals(-5.0, Ceiling.room(from300, 0.1), 0.03);
        assertEquals(Double.POSITIVE_INFINITY, Ceiling.room(higher -> air(100.0 + higher), 0.5));
        assertEquals(-Ceiling.LOOKS, Ceiling.room(from300, 0.9));
        // (where the air is the same everywhere there is no end to it)
        assertEquals(Double.POSITIVE_INFINITY, Ceiling.room(higher -> 1.0, 1.0));
        assertEquals(-Ceiling.LOOKS, Ceiling.room(higher -> 1.0, 1.1));
    }

    /**
     * A craft that is told to go up for ever.
     *
     * @param lifts what its rotors lift in thick air with all their pitch, for its weight
     * @return how far it went over the height it has in the end, and how fast it moves there
     */
    private static double[] climb(final double from, final double lifts, final boolean limited) {
        double height = from;
        double speed = 0.0;
        double highest = from;
        double moves = 0.0;
        for (int step = 0; step < 120.0 / STEP; step++) {
            final double at = height;
            final double room = Ceiling.room(higher -> air(at + higher), Ceiling.SPARE / lifts);
            final double asked = limited ? Math.min(GRAVITY, Ceiling.most(room, speed, GRAVITY)) : GRAVITY;
            speed += Math.max(-0.75 * GRAVITY, Math.min((lifts * air(height) - 1.0) * GRAVITY, Math.min(asked, 2.0 * (ClimbLimit.FASTEST - speed)))) * STEP;
            height += speed * STEP;
            highest = Math.max(highest, height);
            moves = step * STEP > 100.0 ? Math.max(moves, Math.abs(speed)) : 0.0;
        }
        return new double[]{highest - height, moves, height};
    }

    @Test
    void goesUpToItAndStays() {
        for (final double lifts : new double[]{1.3, 2.0, 5.0, 30.0, 100.0}) {
            final double[] bounced = climb(60.0, lifts, false);
            final double[] stays = climb(60.0, lifts, true);
            // (this is what it is for)
            assertTrue(bounced[1] > 1.0, lifts + ": " + bounced[1]);
            assertTrue(stays[0] < 0.05, lifts + " went over it by " + stays[0]);
            assertTrue(stays[1] < 0.02, lifts + " moves with " + stays[1]);
            assertEquals(320.0 - 250.0 * Ceiling.SPARE / lifts, stays[2], 0.2);
        }
    }

    @Test
    void sinksSlowlyWhereItIsNotCarried() {
        assertEquals(-2.0, Ceiling.most(-30.0, 0.0, GRAVITY));
        assertEquals(0.0, Ceiling.most(-30.0, -1.0, GRAVITY));
        assertTrue(Ceiling.most(-30.0, -9.0, GRAVITY) > GRAVITY);
        assertEquals(0.0, Ceiling.most(0.0, 0.0, GRAVITY), 1.0e-9);
        assertEquals(Double.POSITIVE_INFINITY, Ceiling.most(Double.POSITIVE_INFINITY, 20.0, GRAVITY));
    }
}
