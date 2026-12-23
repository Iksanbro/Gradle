package io.github.iksanbro.aeroswashplate.content.swashplate;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingTravelTest {
    private static final double SECOND = 20.0;

    /**
     * The full stroke takes a second whatever pitch it is, in equal steps.
     */
    @Test
    void theThrustRingMovesEvenly() {
        for (final double range : new double[]{2.0, 10.0, 45.0, -10.0}) {
            double ring = 0.0;
            for (int tick = 1; tick <= 20; tick++) {
                final double next = RingTravel.evenly(ring, range, range, SECOND, 16.0);
                assertEquals(range / 20.0, next - ring, 1.0e-9, "range " + range + " tick " + tick);
                ring = next;
            }
            assertEquals(range, ring, 1.0e-9);
            // and it stays there
            assertEquals(range, RingTravel.evenly(ring, range, range, SECOND, 16.0), 1.0e-9);
        }
    }

    @Test
    void aSmallChangeIsThereSoon() {
        // one signal more of fifteen
        double ring = 5.0;
        int ticks = 0;
        while (Math.abs(ring - 5.0 - 10.0 / 15.0) > 1.0e-9) {
            ring = RingTravel.evenly(ring, 5.0 + 10.0 / 15.0, 10.0, SECOND, 16.0);
            ticks++;
        }
        assertEquals(2, ticks);
    }

    @Test
    void theShaftMovesIt() {
        assertEquals(3.0, RingTravel.evenly(3.0, 10.0, 10.0, SECOND, 0.0), 0.0);
        assertEquals(3.0, RingTravel.softly(3.0, 10.0, 0.0), 0.0);
        assertEquals(3.25, RingTravel.evenly(3.0, 10.0, 10.0, SECOND, 0.25), 1.0e-9);
        assertEquals(3.25, RingTravel.softly(3.0, 10.0, 0.25), 1.0e-9);
        // without a time of its own only the shaft sets how fast
        assertEquals(7.0, RingTravel.evenly(3.0, 10.0, 10.0, 0.0, 4.0), 1.0e-9);
        assertEquals(10.0, RingTravel.evenly(3.0, 10.0, 10.0, 0.0, 16.0), 1.0e-9);
    }

    /**
     * A range turned down to nothing does not leave the ring where it stands.
     */
    @Test
    void theRingComesBackFromARangeThatIsGone() {
        double ring = 30.0;
        for (int tick = 0; tick < 200; tick++) {
            ring = RingTravel.evenly(ring, 0.0, 0.0, SECOND, 16.0);
        }
        assertEquals(0.0, ring, 1.0e-9);
    }

    /**
     * Steering is soft, but a signal has the effect it would have without: as much is added at its end as was missing at its
     * beginning, however short it is.
     */
    @Test
    void aShortSignalKeepsItsEffect() {
        for (final int length : new int[]{1, 2, 4, 10, 40}) {
            double number = 0.0;
            final Vector3d tilt = new Vector3d();
            double numberSum = 0.0;
            final Vector3d tiltSum = new Vector3d();
            double largest = 0.0;
            for (int tick = 0; tick < length + 60; tick++) {
                final boolean on = tick < length;
                final double next = RingTravel.softly(number, on ? 5.0 : 0.0, 16.0);
                largest = Math.max(largest, Math.abs(next - number));
                number = next;
                RingTravel.softly(tilt, on ? new Vector3d(3.0, 0.0, 4.0) : new Vector3d());
                numberSum += number;
                tiltSum.add(tilt);
            }
            assertEquals(5.0 * length, numberSum, 0.05, "signal of " + length);
            assertEquals(3.0 * length, tiltSum.x, 0.05, "signal of " + length);
            assertEquals(4.0 * length, tiltSum.z, 0.05, "signal of " + length);
            assertEquals(0.0, number, 0.0);
            assertEquals(0.0, tilt.length(), 0.0);
            assertTrue(largest < 0.31 * 5.0, "never at once, " + largest);
        }
    }

    @Test
    void steeringIsQuick() {
        double number = 0.0;
        for (int tick = 0; tick < 7; tick++) {
            number = RingTravel.softly(number, 10.0, 16.0);
        }
        assertTrue(number > 9.0, "nine tenths of the way in seven ticks, " + number);
    }
}
