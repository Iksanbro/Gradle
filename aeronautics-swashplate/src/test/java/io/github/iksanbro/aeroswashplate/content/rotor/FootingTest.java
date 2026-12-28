package io.github.iksanbro.aeroswashplate.content.rotor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FootingTest {
    private static final double WEIGHT = 451.0;
    private static final double STEP = 0.025;

    private final Footing footing = new Footing();

    /**
     * What pushes it up in the air besides all that is known, for what the rotors have to carry
     */
    private double held;

    /**
     * @param told     what the rotors are to lift, for what they have to carry
     * @param lift     what they lift
     * @param carries  what they have to carry
     * @param touches  whether there is ground below it, which carries the rest
     * @return what is left of what they are told to lift, in the end
     */
    private double go(final double seconds, final double told, final double lift, final double carries, final boolean touches, final double speed) {
        double holds = Double.NaN;
        for (int step = 0; step < seconds / STEP; step++) {
            final double held = touches ? Math.max(0.0, 1.0 - lift) : this.held;
            this.footing.look(told * carries, lift * carries, carries, held * carries, touches, speed, 0.0, STEP);
            holds = this.footing.hold(told * carries, carries, STEP) / carries;
        }
        return holds;
    }

    @Test
    void fliesWhileTheRotorsCarryIt() {
        assertEquals(1.0, this.go(5.0, 1.0, 1.0, WEIGHT, false, 0.0), 1.0e-9);
        assertTrue(this.footing.flies());
        // it sinks with hardly any lift
        assertEquals(0.3, this.go(1.0, 0.3, 0.3, WEIGHT, false, 4.0), 1.0e-9);
        assertTrue(this.footing.flies());
    }

    @Test
    void theRotorsLetGoOfItOnceItStands() {
        this.go(1.0, 1.0, 1.0, WEIGHT, false, 0.0);
        // (the computer asks for so much for ever)
        this.go(0.2, 0.95, 0.95, WEIGHT, true, 0.1);
        assertTrue(this.footing.flies(), "not yet");
        assertEquals(0.0, this.go(3.0, 0.95, 0.95, WEIGHT, true, 0.1), 0.01);
        assertFalse(this.footing.flies());
        // it settles meanwhile
        assertEquals(0.0, this.go(1.0, 0.95, 0.0, WEIGHT, true, 0.4), 0.01);
        assertFalse(this.footing.flies());
    }

    @Test
    void takesOffAgain() {
        this.go(1.0, 1.0, 1.0, WEIGHT, false, 0.0);
        this.go(3.0, 0.9, 0.9, WEIGHT, true, 0.0);
        assertFalse(this.footing.flies());
        final double soon = this.go(0.3, 1.2, 0.5, WEIGHT, true, 0.0);
        assertTrue(soon > 0.6 && soon < 1.0, "they take it up gently: " + soon);
        assertFalse(this.footing.flies());
        assertEquals(1.2, this.go(2.0, 1.2, 1.2, WEIGHT, true, 0.0), 0.01);
        assertTrue(this.footing.flies());
    }

    /**
     * A craft that something else carries for the most part stands on nothing in the air, however little its rotors lift.
     */
    @Test
    void levititeIsNoGround() {
        this.go(1.0, 1.0, 1.0, 0.4 * WEIGHT, false, 0.0);
        assertEquals(1.0, this.go(5.0, 1.0, 1.0, 0.4 * WEIGHT, false, 0.0), 1.0e-9);
        assertTrue(this.footing.flies());
        assertEquals(0.0, this.go(3.0, 0.9, 0.9, 0.4 * WEIGHT, true, 0.0), 0.01);
        assertFalse(this.footing.flies());
    }

    /**
     * On the deck of another craft nothing tells that there is something below it. But it does not fall.
     */
    @Test
    void standsOnWhateverHoldsIt() {
        this.go(1.0, 1.0, 1.0, WEIGHT, false, 0.0);
        this.held = 0.5;
        assertEquals(0.0, this.go(3.0, 0.5, 0.5, WEIGHT, false, 0.0), 0.01);
        assertFalse(this.footing.flies());
        // and that goes away
        this.held = 0.0;
        this.go(0.1, 0.5, 0.0, WEIGHT, false, 1.0);
        assertTrue(this.footing.flies());
    }

    /**
     * At the top of a climb, or at the end of the air, a craft hangs still for a moment with less lift than it needs: it is about to fall.
     */
    @Test
    void nothingHoldsItInTheAir() {
        this.go(1.0, 1.0, 1.0, WEIGHT, false, 0.0);
        assertEquals(0.9, this.go(5.0, 0.9, 0.9, WEIGHT, false, 0.0), 1.0e-9);
        assertTrue(this.footing.flies());
        // (what is known about the forces is not that exact)
        this.held = 0.02;
        assertEquals(0.9, this.go(5.0, 0.9, 0.9, WEIGHT, false, 0.0), 1.0e-9);
        assertTrue(this.footing.flies());
    }
}
