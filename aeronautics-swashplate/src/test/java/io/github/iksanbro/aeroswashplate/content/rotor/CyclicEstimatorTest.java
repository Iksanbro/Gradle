package io.github.iksanbro.aeroswashplate.content.rotor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CyclicEstimatorTest {

    private static void addPlane(final CyclicEstimator estimator, final double angle, final double collective,
                                 final double cu, final double cv, final double weight) {
        final double u = Math.cos(angle);
        final double v = Math.sin(angle);
        estimator.add(u, v, collective + cu * u + cv * v, weight);
    }

    @Test
    void emptyIsZero() {
        final CyclicEstimator estimator = new CyclicEstimator();
        estimator.solve(0.01);
        assertEquals(0.0, estimator.collective());
        assertEquals(0.0, estimator.amplitude());
    }

    @Test
    void recoversThePitchPlaneOfAFullRotor() {
        final CyclicEstimator estimator = new CyclicEstimator();
        for (int i = 0; i < 8; i++) {
            addPlane(estimator, i * Math.PI / 4, 0.2, 0.05, -0.03, 1.0 + (i % 2));
        }
        estimator.solve(0.0);
        assertEquals(0.2, estimator.collective(), 1e-9);
        assertEquals(0.05, estimator.cyclicU(), 1e-9);
        assertEquals(-0.03, estimator.cyclicV(), 1e-9);
        assertEquals(Math.hypot(0.05, 0.03), estimator.amplitude(), 1e-9);
        assertEquals(0.05, estimator.cyclicAt(1, 0), 1e-9);
    }

    /**
     * What the blades share is known at once when their cyclic pitch is known already, also from one or two blades.
     */
    @Test
    void theSharedPitchIsWhatIsLeftWithoutTheCyclicPitch() {
        assertEquals(0.0, new CyclicEstimator().collectiveWithout(0.1, 0.2));
        for (int blades = 1; blades <= 5; blades++) {
            final CyclicEstimator estimator = new CyclicEstimator();
            for (int i = 0; i < blades; i++) {
                addPlane(estimator, 0.3 + i * 2.0 * Math.PI / blades, 0.12, 0.05, -0.03, 1.5);
            }
            assertEquals(0.12, estimator.collectiveWithout(0.05, -0.03), 1e-12, blades + " blades");
            if (blades >= 3) {
                estimator.solve(0.0);
                assertEquals(estimator.collective(), estimator.collectiveWithout(estimator.cyclicU(), estimator.cyclicV()), 1e-12);
            }
        }
    }

    @Test
    void smallRegularisationBarelyBiases() {
        final CyclicEstimator estimator = new CyclicEstimator();
        for (int i = 0; i < 4; i++) {
            addPlane(estimator, i * Math.PI / 2, 0.1, 0.08, 0.0, 1.0);
        }
        estimator.solve(0.01);
        assertEquals(0.08, estimator.cyclicU(), 0.08 * 0.03);
        assertEquals(0.1, estimator.collective(), 1e-9);
    }

    @Test
    void twoBladesOnlySeeTheirOwnLine() {
        // blades east and west: the north-south cyclic cannot be seen yet and must stay zero instead of blowing up
        final CyclicEstimator estimator = new CyclicEstimator();
        addPlane(estimator, 0.0, 0.2, 0.05, 0.07, 1.0);
        addPlane(estimator, Math.PI, 0.2, 0.05, 0.07, 1.0);
        estimator.solve(0.01);
        assertEquals(0.05, estimator.cyclicU(), 0.05 * 0.03);
        assertEquals(0.0, estimator.cyclicV(), 1e-9);
    }

    @Test
    void aTurningTwoBladeRotorIsFittedOverTime() {
        final CyclicEstimator estimator = new CyclicEstimator();
        for (int step = 0; step < 200; step++) {
            final double angle = step * 0.05;
            estimator.decay(0.95);
            addPlane(estimator, angle, 0.2, -0.04, 0.06, 1.0);
            addPlane(estimator, angle + Math.PI, 0.2, -0.04, 0.06, 1.0);
        }
        estimator.solve(0.01);
        assertEquals(-0.04, estimator.cyclicU(), 0.003);
        assertEquals(0.06, estimator.cyclicV(), 0.003);
    }

    @Test
    void oldSamplesAreForgotten() {
        final CyclicEstimator estimator = new CyclicEstimator();
        for (int i = 0; i < 4; i++) {
            addPlane(estimator, i * Math.PI / 2, 0.1, 0.1, 0.0, 1.0);
        }
        for (int step = 0; step < 50; step++) {
            estimator.decay(0.8);
            for (int i = 0; i < 4; i++) {
                addPlane(estimator, i * Math.PI / 2, 0.1, 0.0, -0.1, 1.0);
            }
        }
        estimator.solve(0.0);
        assertEquals(0.0, estimator.cyclicU(), 1e-4);
        assertEquals(-0.1, estimator.cyclicV(), 1e-4);
    }

    @Test
    void ignoresElementsWithoutWeight() {
        final CyclicEstimator estimator = new CyclicEstimator();
        for (int i = 0; i < 4; i++) {
            addPlane(estimator, i * Math.PI / 2, 0.1, 0.0, 0.0, 1.0);
        }
        // a paddle (pitch 90 degrees) with weight 0
        estimator.add(1.0, 0.0, Math.PI / 2, 0.0);
        estimator.solve(0.0);
        assertEquals(0.0, estimator.amplitude(), 1e-12);
    }
}
