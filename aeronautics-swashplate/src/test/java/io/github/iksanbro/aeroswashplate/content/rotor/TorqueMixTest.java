package io.github.iksanbro.aeroswashplate.content.rotor;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TorqueMixTest {
    private static final double[] PLENTY = {1.0e6, 1.0e6, 1.0e6, 1.0e6, 1.0e6, 1.0e6};

    private static double sum(final double[] values, final double[] weights) {
        double sum = 0.0;
        for (int i = 0; i < values.length; i++) {
            sum += values[i] * weights[i];
        }
        return sum;
    }

    private static double[] ones(final int count) {
        final double[] ones = new double[count];
        java.util.Arrays.fill(ones, 1.0);
        return ones;
    }

    @Test
    void aQuadcopterTurnsWithTwoRotorsAgainstTheOtherTwo() {
        final double[] grips = {0.2, -0.2, 0.2, -0.2};
        final double[] x = {6.0, 0.0, -6.0, 0.0};
        final double[] z = {0.0, 6.0, 0.0, -6.0};
        final double[] given = TorqueMix.thrusts(40.0, grips, grips, x, z, PLENTY, PLENTY);
        assertArrayEquals(new double[]{50.0, -50.0, 50.0, -50.0}, given, 1.0e-9);
    }

    @Test
    void liftAndLevelStayWhateverTheCraft() {
        final Random random = new Random(7);
        int turned = 0;
        for (int round = 0; round < 500; round++) {
            final int count = 4 + random.nextInt(3);
            final double[] grips = new double[count];
            final double[] x = new double[count];
            final double[] z = new double[count];
            for (int i = 0; i < count; i++) {
                grips[i] = (random.nextBoolean() ? 1.0 : -1.0) * (0.05 + random.nextDouble());
                x[i] = 20.0 * random.nextDouble() - 10.0;
                z[i] = 20.0 * random.nextDouble() - 10.0;
            }
            final double torque = 200.0 * random.nextDouble() - 100.0;
            final double[] given = TorqueMix.thrusts(torque, grips, grips, x, z, PLENTY, PLENTY);
            final double size = Math.sqrt(sum(given, given)) + 1.0;
            assertEquals(0.0, sum(given, ones(count)), 1.0e-6 * size);
            assertEquals(0.0, sum(given, x), 1.0e-5 * size);
            assertEquals(0.0, sum(given, z), 1.0e-5 * size);
            if (Math.abs(sum(given, given)) > 0.0) {
                assertEquals(torque, sum(given, grips), 1.0e-6 * size);
                turned++;
            }
        }
        assertTrue(turned > 400, "most of them can turn, " + turned);
    }

    @Test
    void noRotorGivesMoreThanItCan() {
        final double[] grips = {0.2, -0.2, 0.2, -0.2};
        final double[] x = {6.0, 0.0, -6.0, 0.0};
        final double[] z = {0.0, 6.0, 0.0, -6.0};
        // (the third one is at its limit after 10 more, the second one after 20 less)
        final double[] up = {500.0, 500.0, 10.0, 500.0};
        final double[] down = {500.0, 20.0, 500.0, 500.0};
        assertArrayEquals(new double[]{10.0, -10.0, 10.0, -10.0}, TorqueMix.thrusts(40.0, grips, grips, x, z, up, down), 1.0e-9);
        assertArrayEquals(new double[]{-50.0, 50.0, -50.0, 50.0}, TorqueMix.thrusts(-40.0, grips, grips, x, z, up, down), 1.0e-9);
        assertArrayEquals(new double[4], TorqueMix.thrusts(40.0, grips, grips, x, z, new double[4], down), 1.0e-9);
    }

    @Test
    void someCraftsCannotTurnThatWay() {
        // two rotors: more of one is a moment across the axis
        assertArrayEquals(new double[2], TorqueMix.thrusts(40.0, new double[]{0.2, -0.2}, new double[]{0.2, -0.2},
                new double[]{6.0, -6.0}, new double[2], PLENTY, PLENTY), 0.0);
        // three: each of them carries its part
        assertArrayEquals(new double[3], TorqueMix.thrusts(40.0, new double[]{0.2, -0.2, 0.2}, new double[]{0.2, -0.2, 0.2},
                new double[]{6.0, -6.0, 0.0}, new double[]{0.0, 1.0, 5.0}, PLENTY, PLENTY), 0.0);
        // four that all turn the same way
        assertArrayEquals(new double[4], TorqueMix.thrusts(40.0, new double[]{0.2, 0.2, 0.2, 0.2}, new double[]{0.2, 0.2, 0.2, 0.2},
                new double[]{6.0, 0.0, -6.0, 0.0}, new double[]{0.0, 6.0, 0.0, -6.0}, PLENTY, PLENTY), 1.0e-9);
        // one
        assertArrayEquals(new double[1], TorqueMix.thrusts(40.0, new double[]{0.2}, new double[]{0.2}, new double[1], new double[1], PLENTY, PLENTY), 0.0);
    }

    @Test
    void withHardlyAnyPitchItTurnsLess() {
        final double[] x = {6.0, 0.0, -6.0, 0.0};
        final double[] z = {0.0, 6.0, 0.0, -6.0};
        final double[] least = {0.2, -0.2, 0.2, -0.2};
        double before = 0.0;
        for (double pitch = 0.0; pitch <= 1.0; pitch += 0.1) {
            final double[] given = TorqueMix.thrusts(40.0, new double[]{0.2 * pitch, -0.2 * pitch, 0.2 * pitch, -0.2 * pitch}, least, x, z, PLENTY, PLENTY);
            assertEquals(50.0 * pitch, given[0], 1.0e-9);
            assertTrue(given[0] >= before);
            before = given[0];
        }
    }
}
