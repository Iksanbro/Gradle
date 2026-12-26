package io.github.iksanbro.aeroswashplate.content.rotor;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThrustMixTest {
    private static final double[] QUAD_X = {4.0, 4.0, -4.0, -4.0};
    private static final double[] QUAD_Z = {3.0, -3.0, 3.0, -3.0};

    private static double[] all(final int count, final double value) {
        final double[] result = new double[count];
        Arrays.fill(result, value);
        return result;
    }

    private static double sum(final double[] values) {
        return Arrays.stream(values).sum();
    }

    /**
     * What the lift turns the craft with about its x-axis, and about its z-axis.
     */
    private static double momentX(final double[] lift, final double[] z) {
        double moment = 0.0;
        for (int i = 0; i < lift.length; i++) {
            moment -= z[i] * lift[i];
        }
        return moment;
    }

    private static double momentZ(final double[] lift, final double[] x) {
        double moment = 0.0;
        for (int i = 0; i < lift.length; i++) {
            moment += x[i] * lift[i];
        }
        return moment;
    }

    @Test
    void aDroneLeansByGivingMoreOnOneSide() {
        final ThrustMix mix = new ThrustMix(QUAD_X, QUAD_Z, all(4, 0.0), all(4, 200.0));
        assertArrayEquals(all(4, 100.0), mix.share(400.0, 0.0, 0.0), 1.0e-9);
        final double[] lift = mix.share(400.0, 0.0, 160.0);
        assertArrayEquals(new double[]{110.0, 110.0, 90.0, 90.0}, lift, 1.0e-9);
        assertArrayEquals(new double[]{95.0, 105.0, 95.0, 105.0}, mix.share(400.0, 60.0, 0.0), 1.0e-9);
    }

    /**
     * Rotors of any size at any place, the center of mass not under the middle of them.
     */
    @Test
    void theLiftAndTheMomentsAreWhatIsAskedFor() {
        final Random random = new Random(11);
        for (int round = 0; round < 500; round++) {
            final int count = 4 + random.nextInt(4);
            final double[] x = new double[count];
            final double[] z = new double[count];
            final double[] most = new double[count];
            for (int i = 0; i < count; i++) {
                final double angle = 2.0 * Math.PI * (i + 0.3 * random.nextDouble()) / count;
                x[i] = (4.0 + 3.0 * random.nextDouble()) * Math.cos(angle) + 0.5;
                z[i] = (4.0 + 3.0 * random.nextDouble()) * Math.sin(angle) - 0.3;
                most[i] = 150.0 + 150.0 * random.nextDouble();
            }
            final ThrustMix mix = new ThrustMix(x, z, all(count, 0.0), most);
            final double thrust = 0.35 * sum(most);
            final double wantedX = 60.0 * random.nextDouble() - 30.0;
            final double wantedZ = 60.0 * random.nextDouble() - 30.0;
            final double[] lift = mix.share(thrust, wantedX, wantedZ);
            assertEquals(thrust, sum(lift), 1.0e-6 * thrust);
            assertEquals(wantedX, momentX(lift, z), 1.0e-6 * thrust);
            assertEquals(wantedZ, momentZ(lift, x), 1.0e-6 * thrust);
        }
    }

    /**
     * A drone that cannot turn falls out of the sky: that goes before its lift.
     */
    @Test
    void theMomentGoesBeforeTheLift() {
        final ThrustMix mix = new ThrustMix(QUAD_X, QUAD_Z, all(4, 0.0), all(4, 200.0));
        for (final double thrust : new double[]{10.0, 50.0, 790.0, 2000.0}) {
            final double[] lift = mix.share(thrust, 0.0, 300.0);
            assertEquals(300.0, momentZ(lift, QUAD_X), 1.0e-6, thrust + ": " + Arrays.toString(lift));
            for (final double one : lift) {
                assertTrue(one >= -1.0e-9 && one <= 200.0 + 1.0e-9, thrust + ": " + Arrays.toString(lift));
            }
        }
        for (final double one : mix.share(400.0, 1.0e6, -1.0e6)) {
            assertTrue(one >= 0.0 && one <= 200.0, "no more than they can");
        }
    }

    @Test
    void knowsHowHardItCanTurn() {
        final ThrustMix two = new ThrustMix(new double[]{1.0, -1.0}, new double[2], all(2, 0.0), all(2, 100.0));
        final int k = Math.abs(two.axisZ(0)) > 0.5 ? 0 : 1;
        assertEquals(0.0, two.most(k, 0.0), 1.0e-9, "not without lift");
        assertEquals(50.0, two.most(k, 50.0), 1.0e-9);
        assertEquals(100.0, two.most(k, 100.0), 1.0e-9, "all of it on one side");
        assertEquals(50.0, two.most(k, 150.0), 1.0e-9);
        assertEquals(0.0, two.most(k, 200.0), 1.0e-9, "nor when both give all they have");
        assertEquals(0.0, two.most(1 - k, 100.0), 1.0e-9, "and not about the line through both");
        final ThrustMix pushes = new ThrustMix(new double[]{1.0, -1.0}, new double[2], all(2, -100.0), all(2, 100.0));
        assertEquals(200.0, pushes.most(k, 0.0), 1.0e-9, "one up, one down");
    }

    /**
     * A helicopter with two rotors on one mast leans its disks, it has no side to give more on.
     */
    @Test
    void rotorsOnOneMastDoNotTurnTheCraft() {
        final ThrustMix pair = new ThrustMix(new double[]{0.1, 0.1}, new double[]{-0.2, -0.2}, all(2, 0.0), new double[]{300.0, 300.0});
        assertEquals(0.0, pair.most(0, 300.0), 0.0);
        assertEquals(0.0, pair.most(1, 300.0), 0.0);
        assertArrayEquals(new double[]{150.0, 150.0}, pair.share(300.0, 500.0, -500.0), 1.0e-9);
        assertArrayEquals(new double[2], new ThrustMix(new double[2], new double[2], all(2, 0.0), all(2, 0.0)).share(300.0, 0.0, 0.0), 0.0);
    }
}
