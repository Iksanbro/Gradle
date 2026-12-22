package io.github.iksanbro.aeroswashplate.content.swashplate;

import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SwashplateStateTest {
    // east, west, south, north
    private static final Vector3dc[] DIRS = {
            new Vector3d(1, 0, 0), new Vector3d(-1, 0, 0), new Vector3d(0, 0, 1), new Vector3d(0, 0, -1)
    };
    private static final Vector3dc EAST = DIRS[0];
    private static final Vector3dc WEST = DIRS[1];
    private static final Vector3dc SOUTH = DIRS[2];
    private static final Vector3dc NORTH = DIRS[3];

    @Test
    void noSignalIsNeutral() {
        for (final SwashplateState.Mixing mixing : SwashplateState.Mixing.values()) {
            final SwashplateState state = SwashplateState.fromSignals(new int[]{0, 0, 0, 0}, DIRS, 12, mixing);
            assertTrue(state.isNeutral(), mixing.name());
        }
    }

    @Test
    void equalServosGiveCollective() {
        final SwashplateState state = SwashplateState.fromSignals(new int[]{15, 15, 15, 15}, DIRS, 12, SwashplateState.Mixing.SERVOS);
        assertEquals(12.0, state.collectiveDeg(), 1e-9);
        assertEquals(0.0, state.cyclicDeg().length(), 1e-9);
        assertEquals(12.0, state.pitchAt(EAST), 1e-9);
        assertEquals(12.0, state.pitchAt(NORTH), 1e-9);
    }

    @Test
    void servoPlaneMatchesEachServoHeight() {
        // E=15, W=5, S=9, N=3: the fitted plane goes exactly through opposite pairs' average
        final int[] signals = {15, 5, 9, 3};
        final SwashplateState state = SwashplateState.fromSignals(signals, DIRS, 15, SwashplateState.Mixing.SERVOS);
        assertEquals((15 + 5 + 9 + 3) / 4.0, state.collectiveDeg(), 1e-9);
        // with 4 orthogonal servos and opposite pairs of the same mean the plate leans towards the stronger face of
        // each pair: the stronger signal gives as much less pitch on its side as the weaker one gives more
        final int[] symmetric = {12, 4, 10, 6};
        final SwashplateState s2 = SwashplateState.fromSignals(symmetric, DIRS, 15, SwashplateState.Mixing.SERVOS);
        assertEquals(4.0, s2.pitchAt(EAST), 1e-9);
        assertEquals(12.0, s2.pitchAt(WEST), 1e-9);
        assertEquals(6.0, s2.pitchAt(SOUTH), 1e-9);
        assertEquals(10.0, s2.pitchAt(NORTH), 1e-9);
    }

    @Test
    void cyclicOnlyTiltsTowardsPoweredFace() {
        final SwashplateState state = SwashplateState.fromSignals(new int[]{0, 0, 0, 15}, DIRS, 8, SwashplateState.Mixing.CYCLIC_ONLY);
        assertEquals(0.0, state.collectiveDeg(), 1e-9);
        // the plate tilts towards the powered face: less pitch there, the thrust tilts that way
        assertEquals(-8.0, state.pitchAt(NORTH), 1e-9);
        assertEquals(8.0, state.pitchAt(SOUTH), 1e-9);
        assertEquals(0.0, state.pitchAt(EAST), 1e-9);
    }

    @Test
    void cyclicOnlyOppositeFacesCancelAndDiagonalIsClamped() {
        final SwashplateState cancel = SwashplateState.fromSignals(new int[]{15, 15, 0, 0}, DIRS, 8, SwashplateState.Mixing.CYCLIC_ONLY);
        assertEquals(0.0, cancel.cyclicDeg().length(), 1e-9);

        final SwashplateState diagonal = SwashplateState.fromSignals(new int[]{15, 0, 15, 0}, DIRS, 8, SwashplateState.Mixing.CYCLIC_ONLY);
        assertEquals(8.0, diagonal.cyclicDeg().length(), 1e-9);
    }

    @Test
    void collectiveOnlyUsesStrongestSignal() {
        final SwashplateState state = SwashplateState.fromSignals(new int[]{3, 0, 10, 0}, DIRS, 15, SwashplateState.Mixing.COLLECTIVE_ONLY);
        assertEquals(10.0, state.collectiveDeg(), 1e-9);
        assertEquals(0.0, state.cyclicDeg().length(), 1e-9);
    }

    @Test
    void signalsAreClamped() {
        final SwashplateState state = SwashplateState.fromSignals(new int[]{99, 99, 99, 99}, DIRS, 10, SwashplateState.Mixing.SERVOS);
        assertEquals(10.0, state.collectiveDeg(), 1e-9);
    }
}
