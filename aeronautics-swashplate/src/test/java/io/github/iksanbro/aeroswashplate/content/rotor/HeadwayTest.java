package io.github.iksanbro.aeroswashplate.content.rotor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeadwayTest {
    private static final double WEIGHT = 451.0;

    /**
     * @return how much of its strength a rotor with sails at 1, 2, ... blocks has at a speed
     */
    private static double left(final int sails, final double spin, final double speed) {
        double left = 0.0;
        double all = 0.0;
        for (int radius = 1; radius <= sails; radius++) {
            left += radius * BladeElementModel.bladeShare(spin * radius, speed);
            all += radius;
        }
        return left / all;
    }

    @Test
    void rotorsKeepEnoughOfTheirLift() {
        for (final int sails : new int[]{1, 3, 6}) {
            for (final double rpm : new double[]{16.0, 64.0, 256.0}) {
                final double spin = rpm * Math.PI / 30.0;
                final double turning = 0.5 * (1 + sails) * spin;
                for (final double lifts : new double[]{1.8, 3.0, 20.0}) {
                    final double most = Headway.most(turning, lifts * WEIGHT, WEIGHT);
                    final double kept = left(sails, spin, most);
                    assertTrue(kept * lifts > 1.4 && kept >= 0.499, sails + " sails, " + rpm + " RPM, lifts " + lifts + ": " + most + " m/s leaves " + kept);
                }
            }
        }
    }

    @Test
    void fastRotorsDoNotHoldItBack() {
        // three sails on a blade, 128 RPM: the terminal asks for up to 16 m/s
        assertTrue(Headway.most(26.8, 20.0 * WEIGHT, WEIGHT) > 26.0);
    }

    @Test
    void rotorsThatHardlyCarryItStillMoveIt() {
        final double most = Headway.most(13.4, 1.05 * WEIGHT, WEIGHT);
        assertTrue(most > 5.0 && most < 9.0, "" + most);
    }

    @Test
    void slowsDownBeforeAndAfter() {
        double speed = 0.0;
        for (int i = 0; i < 400; i++) {
            speed += 0.025 * Math.min(4.0, Headway.speedsUp(6.0, speed));
            assertTrue(speed < 6.0 + 1.0e-9);
        }
        assertEquals(6.0, speed, 0.01);
        assertTrue(Headway.speedsUp(6.0, 8.0) < 0.0);
    }
}
