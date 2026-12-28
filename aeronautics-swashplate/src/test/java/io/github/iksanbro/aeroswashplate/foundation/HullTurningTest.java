package io.github.iksanbro.aeroswashplate.foundation;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HullTurningTest {
    private static final double STEP = 0.025;
    private static final Vector3d UP = new Vector3d(0.0, 1.0, 0.0);

    /**
     * A hull longer than wide, and one that is not built square to its axes
     */
    private static final Matrix3d LONG = new Matrix3d().scaling(864.0, 482.0, 754.0);
    private static final Matrix3d SKEW = skew(43.8, 50.8, 8.8);

    private static Matrix3d skew(final double x, final double y, final double z) {
        final Matrix3d turn = new Matrix3d().rotationXYZ(0.4, -0.7, 0.3);
        return new Matrix3d(turn).mul(new Matrix3d().scaling(x, y, z)).mul(new Matrix3d(turn).transpose());
    }

    /**
     * @return how far the angular momentum has turned in space, as a share of it, at most
     */
    private static double drift(final Matrix3d inertia, final Vector3d start, final double seconds, final boolean putRight) {
        final Vector3d moments = HullTurning.principalMoments(inertia, new Vector3d());
        final Quaterniond frame = new Quaterniond();
        final Vector3d rate = new Vector3d(start);
        final Vector3d before = inertia.transform(new Vector3d(rate));
        double most = 0.0;
        for (double time = 0.0; time < seconds; time += STEP) {
            final Vector3d handed = new Vector3d(rate);
            if (putRight) {
                HullTurning.handOver(rate, HullTurning.right(rate, inertia, STEP, new Vector3d()), moments, STEP, handed);
            }
            HullTurning.faulty(handed, moments, STEP, rate);
            final Vector3d space = frame.transform(new Vector3d(rate));
            // the engine turns the body by the new rate, which it holds in space
            final double angle = space.length() * STEP;
            final Vector3d axis = new Vector3d(space).normalize();
            frame.premul(new Quaterniond().rotationAxis(angle, axis.x, axis.y, axis.z));
            frame.transformInverse(space, rate);
            most = Math.max(most, frame.transform(inertia.transform(new Vector3d(rate))).distance(before) / before.length());
        }
        return most;
    }

    @Test
    void aTurningCraftKeepsItsMomentum() {
        for (final Matrix3d inertia : new Matrix3d[]{LONG, SKEW}) {
            for (final Vector3d start : new Vector3d[]{new Vector3d(1.0, 0.0, -1.0), new Vector3d(0.3, 0.4, 0.2), new Vector3d(0.0, 2.0, 0.3)}) {
                final double kept = drift(inertia, start, 5.0, true);
                assertTrue(kept < 0.08, "momentum off by " + kept + " from " + start);
            }
        }
    }

    @Test
    void withoutItTheEngineTurnsTheMomentum() {
        // if this ever fails the test above proves nothing
        assertTrue(drift(LONG, new Vector3d(1.0, 0.0, -1.0), 5.0, false) > 0.5);
        assertTrue(drift(SKEW, new Vector3d(1.0, 0.0, -1.0), 5.0, false) > 0.5);
    }

    @Test
    void aCraftThatLeansTwoWaysAtOnceIsNotTurnedAboutItsMast() {
        // as heavy one way as the other: nothing may turn it about the third axis
        final Matrix3d square = new Matrix3d().scaling(171.0, 26.0, 171.0);
        final Vector3d moments = HullTurning.principalMoments(square, new Vector3d());
        final Vector3d rate = new Vector3d(0.3, 0.0, -0.3);
        final Vector3d faulty = HullTurning.faulty(rate, moments, STEP, new Vector3d());
        assertTrue(Math.abs(faulty.y) > 1.0e-3, "the engine does it: " + faulty);
        final Vector3d handed = HullTurning.handOver(rate, HullTurning.right(rate, square, STEP, new Vector3d()), moments, STEP, new Vector3d());
        assertEquals(0.0, HullTurning.faulty(handed, moments, STEP, new Vector3d()).y, 1.0e-9);
    }

    /**
     * A joint turns two bodies against each other, as the engine does it: with the inertia of the pose before the step.
     *
     * @param mend whether what it made is put right after every step
     * @return how large the angular momentum of the two together became, as a share of what each of them had at most
     */
    private static double jointLeaves(final boolean mend) {
        final Matrix3d[] inertia = {LONG, SKEW};
        final Quaterniond[] frame = {new Quaterniond(), new Quaterniond().rotationXYZ(0.3, 0.5, -0.2)};
        final Vector3d[] rate = {new Vector3d(), new Vector3d()};
        double most = 0.0;
        double left = 0.0;
        for (int i = 0; i < 80; i++) {
            // back and forth about an axis that goes along with the first body
            final Vector3d push = frame[0].transform(new Vector3d(0.2, 1.0, 0.4)).mul(6.0 * Math.cos(i * Math.PI / 20.0));
            final Vector3d together = new Vector3d();
            for (int body = 0; body < 2; body++) {
                final Vector3d local = frame[body].transformInverse(new Vector3d(push).mul(body == 0 ? 1.0 : -1.0));
                final Vector3d free = HullTurning.right(rate[body], inertia[body], STEP, new Vector3d());
                final Vector3d made = inertia[body].invert(new Matrix3d()).transform(local).add(free);
                final Vector3d space = frame[body].transform(new Vector3d(made));
                final double angle = space.length() * STEP;
                final Vector3d axis = new Vector3d(space).normalize();
                final Quaterniond after = new Quaterniond().rotationAxis(angle, axis.x, axis.y, axis.z).mul(frame[body]);
                rate[body] = mend ? HullTurning.kept(rate[body], free, made, frame[body], after, inertia[body])
                        : after.transformInverse(space, new Vector3d());
                frame[body] = after;
                final Vector3d momentum = frame[body].transform(inertia[body].transform(new Vector3d(rate[body])));
                most = Math.max(most, momentum.length());
                together.add(momentum);
            }
            left = Math.max(left, together.length());
        }
        return left / most;
    }

    @Test
    void aJointGivesOneBodyWhatItTakesFromTheOther() {
        assertEquals(0.0, jointLeaves(true), 1.0e-9);
        // if this ever fails the line above proves nothing
        assertTrue(jointLeaves(false) > 0.01, "without it: " + jointLeaves(false));
    }

    @Test
    void theMomentsComeSorted() {
        final Vector3d plain = HullTurning.principalMoments(LONG, new Vector3d());
        assertEquals(482.0, plain.x, 1.0e-6);
        assertEquals(754.0, plain.y, 1.0e-6);
        assertEquals(864.0, plain.z, 1.0e-6);
        final Vector3d skew = HullTurning.principalMoments(SKEW, new Vector3d());
        assertEquals(8.8, skew.x, 1.0e-6);
        assertEquals(43.8, skew.y, 1.0e-6);
        assertEquals(50.8, skew.z, 1.0e-6);
        final Vector3d ball = HullTurning.principalMoments(new Matrix3d().scaling(5.0), new Vector3d());
        assertEquals(5.0, ball.x, 1.0e-9);
        assertEquals(5.0, ball.z, 1.0e-9);
    }

    /**
     * Crafts that turn every way, each step of them seen by the watch
     */
    private static void fly(final HullTurning.EngineWatch watch, final int steps, final boolean mended, final double knocks, final long seed) {
        final Random random = new Random(seed);
        final Vector3d moments = HullTurning.principalMoments(LONG, new Vector3d());
        for (int i = 0; i < steps; i++) {
            final Vector3d rate = new Vector3d(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).mul(0.4);
            final Vector3d ifFaulty = HullTurning.faulty(rate, moments, STEP, new Vector3d());
            final Vector3d ifRight = HullTurning.right(rate, LONG, STEP, new Vector3d());
            final Vector3d after = new Vector3d(mended ? ifRight : ifFaulty);
            after.add(random.nextGaussian() * knocks, random.nextGaussian() * knocks, random.nextGaussian() * knocks);
            // the rotor hubs hold it back a little, about the axes across the mast
            after.add(-0.0005 * Math.signum(rate.x), 0.0, -0.0005 * Math.signum(rate.z));
            watch.judge(after, ifFaulty, ifRight, UP, STEP);
        }
    }

    @Test
    void aMendedEngineIsNoticed() {
        final HullTurning.EngineWatch watch = new HullTurning.EngineWatch();
        assertTrue(watch.isFaulty());
        fly(watch, 2000, false, 0.0, 1);
        assertTrue(watch.isFaulty());
        fly(watch, HullTurning.EngineWatch.SURE / 2, true, 0.0, 2);
        assertTrue(watch.isFaulty(), "not at the first sign");
        fly(watch, 4 * HullTurning.EngineWatch.SURE, true, 0.0, 3);
        assertFalse(watch.isFaulty());
        // and it stays noticed on the ground
        fly(watch, 100_000, true, 1.0e-3, 5);
        assertFalse(watch.isFaulty());
    }

    /**
     * A craft turns to another heading while one of its ends is heavier than the other. That pulls it over, its rotors too, and those may well pull
     * as hard as a right engine would have its own blocks do. Once that was taken for one, and from then on all crafts were turned the wrong way.
     */
    @Test
    void aCraftThatJustTurnsProvesNothing() {
        final Matrix3d uneven = new Matrix3d(LONG);
        uneven.m12(60.0).m21(60.0).m01(-25.0).m10(-25.0);
        final Vector3d upright = uneven.transform(new Vector3d(UP)).div(uneven.m11());
        final Vector3d moments = HullTurning.principalMoments(uneven, new Vector3d());
        final Random random = new Random(6);
        final HullTurning.EngineWatch watch = new HullTurning.EngineWatch();
        double most = 0.0;
        for (int i = 0; i < 100_000; i++) {
            final Vector3d rate = new Vector3d(0.005 * random.nextGaussian(), 2.0 * Math.sin(1.0e-3 * i), 0.005 * random.nextGaussian());
            final Vector3d ifFaulty = HullTurning.faulty(rate, moments, STEP, new Vector3d());
            final Vector3d ifRight = HullTurning.right(rate, uneven, STEP, new Vector3d());
            final Vector3d after = new Vector3d(ifRight);
            after.y += ifFaulty.dot(upright) - ifRight.dot(upright);
            watch.judge(after, ifFaulty, ifRight, upright, STEP);
            most = Math.max(most, ifRight.distance(ifFaulty));
        }
        assertTrue(watch.isFaulty());
        assertTrue(most > 1.0e-3, "it should look like that: " + most);
    }

    @Test
    void knocksProveNothing() {
        for (final double knocks : new double[]{1.0e-4, 1.0e-3, 1.0e-2, 0.3}) {
            final HullTurning.EngineWatch watch = new HullTurning.EngineWatch();
            fly(watch, 200_000, false, knocks, 4);
            assertTrue(watch.isFaulty(), "knocks of " + knocks);
        }
    }
}
