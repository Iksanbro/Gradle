package io.github.iksanbro.aeroswashplate.foundation;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ControllerLevelsTest {
    @Test
    void aSourceKeepsItsValueUntilItGivesAnother() {
        final ControllerLevels levels = new ControllerLevels(2);
        assertTrue(levels.isEmpty());
        assertTrue(levels.give("mod:a", 0, 0.37));
        assertFalse(levels.give("mod:a", 0, 0.37), "the same again is no change");
        assertEquals(0.37, levels.get(0));
        assertEquals(0.0, levels.get(1));

        // the stick goes the other way: the first input is let go
        assertTrue(levels.give("mod:a", 1, 0.2));
        assertEquals(0.0, levels.get(0));
        assertEquals(0.2, levels.get(1));

        assertTrue(levels.give("mod:a", 1, 0.0));
        assertFalse(levels.give("mod:a", 1, 0.0));
        assertTrue(levels.isEmpty());
        assertEquals(0.0, levels.get(1));
    }

    @Test
    void theStrongestSourceCounts() {
        final ControllerLevels levels = new ControllerLevels(6);
        levels.give("mod:a", 3, 0.5);
        levels.give("mod:b", 3, 0.8);
        levels.give("other:a", 3, 0.1);
        assertEquals(0.8, levels.get(3));
        levels.give("mod:b", 3, 0.0);
        assertEquals(0.5, levels.get(3));
        // everything one of the mods gave
        assertTrue(levels.release(source -> source.startsWith("mod:")));
        assertEquals(0.1, levels.get(3));
        assertFalse(levels.release(source -> source.startsWith("mod:")));
    }

    @Test
    void nonsenseDoesNoHarm() {
        final ControllerLevels levels = new ControllerLevels(2);
        levels.give("mod:a", 0, 7.0);
        assertEquals(1.0, levels.get(0), "more than everything");
        assertTrue(levels.give("mod:a", 0, Double.NaN));
        assertTrue(levels.isEmpty());
        assertFalse(levels.give("mod:a", 0, -0.5));
        // an input this block does not have (one that was saved by another version)
        assertFalse(levels.give("mod:a", 2, 0.5));
        assertFalse(levels.give("mod:a", -1, 0.5));
        assertTrue(levels.isEmpty());
        levels.give("mod:a", 1, 0.5);
        assertTrue(levels.give("mod:a", 5, 0.5), "it no longer gives to the first one");
        assertTrue(levels.isEmpty());
    }

    @Test
    void itComesBackAsItWasSaved() {
        final ControllerLevels levels = new ControllerLevels(4);
        levels.give("mod:a", 0, 0.123);
        levels.give("mod:b", 3, 0.9);
        final ControllerLevels copy = new ControllerLevels(4);
        copy.give("mod:old", 2, 1.0);
        copy.set(levels.sources());
        for (int input = 0; input < 4; input++) {
            assertEquals(levels.get(input), copy.get(input));
        }
        copy.set(Map.of());
        assertTrue(copy.isEmpty());
    }

    @Test
    void theClientsHearOfWhatTheyCanSee() {
        final ControllerLevels levels = new ControllerLevels(2);
        assertFalse(levels.shouldSend(0, false));
        levels.give("mod:a", 0, 0.5);
        assertTrue(levels.shouldSend(1, false));
        assertFalse(levels.shouldSend(2, false));
        // a computer that trembles: not in every tick, but in the end
        levels.give("mod:a", 0, 0.501);
        assertFalse(levels.shouldSend(3, false));
        assertTrue(levels.shouldSend(10, false));
        assertFalse(levels.shouldSend(20, false));
        levels.give("mod:a", 0, 0.52);
        assertTrue(levels.shouldSend(21, false));
        // on and off at once, however little it is
        levels.give("mod:a", 1, 0.002);
        assertTrue(levels.shouldSend(22, false));
        levels.give("mod:a", 1, 0.0);
        assertTrue(levels.shouldSend(23, false));
        // with other redstone they are told of everything, so that the two belong together
        levels.give("mod:b", 0, 0.52);
        assertTrue(levels.shouldSend(24, false));
        levels.give("mod:b", 0, 0.521);
        assertFalse(levels.shouldSend(25, false));
        assertEquals(0.52, levels.sent().get("mod:b").level());
        assertTrue(levels.shouldSend(26, true));
        assertEquals(0.521, levels.sent().get("mod:b").level());
        assertFalse(levels.shouldSend(30, false));
    }

    /**
     * A controller gives 0.43, and for it the redstone signal 6 (0.4): the block gets 0.43
     */
    @Test
    void theExactValueStandsForItsRedstone() {
        final ControllerLevels levels = new ControllerLevels(2);
        levels.give("mod:face", new ControllerLevels.Given(0, 0.43, 6));
        assertEquals(0.0, levels.level(0, 0), "its redstone is gone (or not there yet): the plate it came through may be broken");
        assertEquals(0.43, levels.level(0, 6));
        levels.give("mod:face", new ControllerLevels.Given(0, 0.38, 6));
        assertEquals(0.38, levels.level(0, 6), "less than the redstone it was rounded to");
        // a lever on the same face
        assertEquals(7.0 / 15.0, levels.level(0, 7));
        // a weaker controller behind a stronger one: only the redstone of the stronger one can be seen
        levels.give("mod:other", new ControllerLevels.Given(0, 0.2, 3));
        assertEquals(0.38, levels.level(0, 6));
        assertEquals(0.2, levels.level(0, 3));
        // what comes without redstone does not need any
        assertEquals(0.0, levels.level(0, 0));
        levels.give("mod:third", 0, 0.9);
        assertEquals(0.9, levels.level(0, 0));
        assertEquals(1.0, levels.level(0, 15));
        // the other input only has redstone
        assertEquals(0.4, levels.level(1, 6), 1.0e-12);
        assertEquals(0.0, levels.level(1, 0));
    }

    @Test
    void whatIsOnlyRememberedIsForgotten() {
        final ControllerLevels saved = new ControllerLevels(2);
        saved.give("mod:gone", 0, 0.7);
        saved.give("mod:back", 1, 0.3);
        saved.give("mod:else", 1, 0.2);
        final ControllerLevels levels = new ControllerLevels(2);
        levels.remember(saved.sources());
        assertFalse(levels.forget());
        // one says the same again, one something else, one nothing
        assertFalse(levels.give("mod:back", 1, 0.3), "it is no change");
        assertTrue(levels.give("mod:else", 1, 0.1));
        for (int tick = 2; tick < ControllerLevels.MEMORY; tick++) {
            assertFalse(levels.forget());
            assertEquals(0.7, levels.get(0));
        }
        assertTrue(levels.forget());
        assertEquals(0.0, levels.get(0));
        assertEquals(0.3, levels.get(1));
        assertEquals(java.util.Set.of("mod:back", "mod:else"), levels.sources().keySet());
        for (int tick = 0; tick < 2 * ControllerLevels.MEMORY; tick++) {
            assertFalse(levels.forget());
        }
        assertEquals(0.3, levels.get(1), "who told keeps its value");
    }
}
