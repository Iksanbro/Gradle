package io.github.iksanbro.aeroswashplate.content.analog;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnalogTravelTest {
    private static double wanted(final int towards, final int away, final double range) {
        return AnalogTravel.wanted(towards / 15.0, away / 15.0, range);
    }

    @Test
    void theDifferenceSetsTheAngle() {
        assertEquals(90.0, wanted(15, 0, 90.0), 1.0e-12);
        assertEquals(-90.0, wanted(0, 15, 90.0), 1.0e-12);
        assertEquals(6.0, wanted(8, 7, 90.0), 1.0e-12);
        assertEquals(-24.0, wanted(3, 7, 90.0), 1.0e-12);
        for (int signal = 0; signal <= 15; signal++) {
            assertEquals(0.0, wanted(signal, signal, 180.0), 0.0);
            // every step of the signal is worth the same
            assertEquals(12.0 * signal, wanted(signal, 0, 180.0), 1.0e-9);
        }
        // and every percent, from a controller that has finer steps
        for (int percent = 0; percent <= 100; percent++) {
            assertEquals(1.8 * percent, AnalogTravel.wanted(percent / 100.0, 0.0, 180.0), 1.0e-9);
            assertEquals(1.8 * (percent - 40), AnalogTravel.wanted(percent / 100.0, 0.4, 180.0), 1.0e-9);
        }
        // more than a full signal (some mods have it) does not turn it further
        assertEquals(90.0, wanted(40, 0, 90.0), 0.0);
    }

    /**
     * Takes a plate to an angle and checks every tick on the way.
     *
     * @return how many ticks it took
     */
    private static int travel(final double[] plate, final double wanted, final double fastest) {
        final double from = plate[0];
        final double gain = fastest / AnalogTravel.START_TICKS;
        for (int tick = 1; tick < 10_000; tick++) {
            final double rate = AnalogTravel.step(plate[0], plate[1], wanted, fastest);
            assertTrue(Math.abs(rate) <= fastest + 1.0e-9, "too fast: " + rate);
            assertTrue(Math.abs(rate - plate[1]) <= (1.0 + AnalogTravel.BRAKE) * gain + 1.0e-9, "a jerk from " + plate[1] + " to " + rate);
            plate[0] += rate;
            plate[1] = rate;
            if (AnalogTravel.isThere(plate[0], wanted)) {
                plate[0] = wanted;
                if (Math.abs(rate) <= gain + 1.0e-9) {
                    // it stays there
                    final double next = AnalogTravel.step(wanted, rate, wanted, fastest);
                    assertEquals(0.0, next, 1.0e-6);
                    plate[1] = 0.0;
                    return tick;
                }
            }
        }
        throw new AssertionError("never got from " + from + " to " + wanted);
    }

    @Test
    void itGetsThereWithoutSwingingPast() {
        for (final double fastest : new double[]{0.5, 9.0, 18.0}) {
            for (final double wanted : new double[]{6.0, 90.0, 180.0, 0.3, 1.0e-4}) {
                final double[] plate = new double[2];
                double most = 0.0;
                for (int tick = 0; tick < 2000; tick++) {
                    plate[1] = AnalogTravel.step(plate[0], plate[1], wanted, fastest);
                    plate[0] += plate[1];
                    most = Math.max(most, plate[0]);
                }
                assertEquals(wanted, plate[0], 1.0e-6);
                assertTrue(most <= wanted + 1.0e-9, "past " + wanted + ": " + most);
            }
        }
    }

    @Test
    void itTakesAboutAsLongAsItsSpeedSays() {
        // 90 degrees at 180 degrees per second: half a second, and a quarter for starting and stopping
        final int ticks = travel(new double[2], 90.0, 9.0);
        assertTrue(ticks >= 14 && ticks <= 16, "ticks: " + ticks);
        final int small = travel(new double[2], 6.0, 9.0);
        assertTrue(small <= 5, "ticks: " + small);
    }

    @Test
    void anySeriesOfSignalsEndsWhereTheLastOneSays() {
        final Random random = new Random(7);
        for (int run = 0; run < 200; run++) {
            final double fastest = 0.5 * (1 + random.nextInt(36));
            final double range = 1 + random.nextInt(180);
            final double[] plate = new double[2];
            double wanted = 0.0;
            for (int change = 0; change < 20; change++) {
                wanted = wanted(random.nextInt(16), random.nextInt(16), range);
                for (int tick = random.nextInt(20); tick > 0; tick--) {
                    final double rate = AnalogTravel.step(plate[0], plate[1], wanted, fastest);
                    assertTrue(Math.abs(rate) <= fastest + 1.0e-9 && Math.abs(rate - plate[1]) <= (1.0 + AnalogTravel.BRAKE) * fastest / AnalogTravel.START_TICKS + 1.0e-9,
                            "from " + plate[1] + " to " + rate);
                    plate[0] += rate;
                    plate[1] = rate;
                    assertTrue(Math.abs(plate[0]) <= range + fastest, "outside of its range: " + plate[0]);
                }
            }
            travel(plate, wanted, fastest);
            assertEquals(wanted, plate[0], 1.0e-6);
        }
    }
}
