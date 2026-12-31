package io.github.iksanbro.aeroswashplate.requirements;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RequirementsTest {
    /**
     * What is needed, in versions that fit
     */
    private static Map<String, String> installed(final String... more) {
        final Map<String, String> result = new HashMap<>(Map.of("create", "6.0.10", "sable", "2.0.5", "simulated", "1.3.2", "aeronautics", "1.3.2"));
        for (int i = 0; i < more.length; i += 2) {
            if (more[i + 1] == null) {
                result.remove(more[i]);
            } else {
                result.put(more[i], more[i + 1]);
            }
        }
        return result;
    }

    private static Requirements with(final Map<String, String> installed) {
        return with(installed, Map.of());
    }

    private static Requirements with(final Map<String, String> installed, final Map<OtherMod, Requirements.Kind> changes) {
        return new Requirements(installed::get, later -> {
            assertTrue(later.containsAll(changes.keySet()), "looked for the parts of " + later);
            return changes;
        });
    }

    private static List<String> problems(final Requirements requirements) {
        return requirements.problems().stream().map(problem -> problem.mod() + " " + problem.kind()).toList();
    }

    @Test
    void whatTheTestedVersionsAreFits() {
        for (final OtherMod mod : OtherMod.values()) {
            assertTrue(mod.accepts(mod.tested()), mod.title());
            assertTrue(mod.accepts(mod.from()), mod.title());
            assertFalse(mod.isNew(mod.tested()), mod.title());
            assertFalse(mod.isNew(mod.from()), mod.title());
            assertEquals(mod, OtherMod.byId(mod.id()));
        }
        assertEquals(OtherMod.GADGETS, OtherMod.byId("createthrusters"));
        assertNull(OtherMod.byId("minecraft"));
    }

    @Test
    void versionsAreCompared() {
        assertFalse(OtherMod.FLIGHT_CONTROL.accepts("0.7.5"));
        assertFalse(OtherMod.FLIGHT_CONTROL.accepts("0.8.4"));
        assertTrue(OtherMod.FLIGHT_CONTROL.accepts("0.8.10"));
        assertTrue(OtherMod.FLIGHT_CONTROL.isNew("0.10.0"));
        assertFalse(OtherMod.GADGETS.accepts("1.2.4"));
        assertFalse(OtherMod.SABLE.accepts("1.2.2"));
        assertTrue(OtherMod.SABLE.accepts("2.1.0"));
        assertFalse(OtherMod.SABLE.accepts("3.0.0"));
        assertFalse(OtherMod.COMPUTERCRAFT.accepts("1.112.9"));
    }

    @Test
    void nothingIsWrongWithWhatIsNeeded() {
        final Requirements requirements = with(installed());
        assertTrue(requirements.areMet());
        assertEquals(List.of(), requirements.problems());
        assertTrue(requirements.fits(OtherMod.SABLE));
        // (what is not there cannot be connected, and nobody misses it)
        assertFalse(requirements.fits(OtherMod.FLIGHT_CONTROL));
        assertFalse(requirements.isConnected("create_flight_control"));
        // (some other mod can have controllers for percentages, too)
        assertTrue(with(installed("some_other_mod", "1.0")).isConnected("some_other_mod"));
        assertFalse(requirements.isConnected("some_other_mod"));
    }

    @Test
    void oldOptionalModsAreOnlyNotConnected() {
        final Requirements requirements = with(installed("create_flight_control", "0.7.5", "gadgetsngizmos", "1.2.4", "computercraft", "1.120.0"));
        assertTrue(requirements.areMet());
        assertFalse(requirements.fits(OtherMod.FLIGHT_CONTROL));
        assertFalse(requirements.fits(OtherMod.GADGETS));
        assertFalse(requirements.isConnected("createthrusters"));
        assertTrue(requirements.fits(OtherMod.COMPUTERCRAFT));
        assertEquals(List.of("FLIGHT_CONTROL VERSION", "GADGETS VERSION"), problems(requirements));
        assertEquals("0.7.5", requirements.problems().getFirst().installed());
    }

    @Test
    void withoutWhatItNeedsNothingIsConnected() {
        final Requirements requirements = with(installed("sable", null, "simulated", null, "aeronautics", null, "create_flight_control", "0.9.1"));
        assertFalse(requirements.areMet());
        assertFalse(requirements.fits(OtherMod.FLIGHT_CONTROL));
        // Simulated and Aeronautics are one file to download
        assertEquals(List.of("SABLE MISSING", "SIMULATED MISSING"), problems(requirements));
        assertFalse(with(installed("sable", "1.2.2")).areMet());
        assertFalse(with(installed("sable", "3.0.0")).areMet());
        assertFalse(with(installed("aeronautics", "1.3.1")).areMet());
        assertFalse(with(installed("create", "6.0.9")).areMet());
    }

    @Test
    void laterVersionsFitIfTheyDidNotChange() {
        final Requirements requirements = with(installed("sable", "2.3.0", "create_flight_control", "1.0.0"));
        assertTrue(requirements.areMet());
        assertTrue(requirements.fits(OtherMod.FLIGHT_CONTROL));
        assertEquals(List.of(), requirements.problems());
    }

    @Test
    void laterVersionsThatChangedDoNotFit() {
        final Requirements required = with(installed("sable", "2.3.0", "create_flight_control", "1.0.0"), Map.of(OtherMod.SABLE, Requirements.Kind.CHANGED));
        assertFalse(required.areMet());
        assertFalse(required.fits(OtherMod.FLIGHT_CONTROL));
        final Requirements optional = with(installed("create_flight_control", "1.0.0"), Map.of(OtherMod.FLIGHT_CONTROL, Requirements.Kind.CHANGED));
        assertTrue(optional.areMet());
        assertFalse(optional.fits(OtherMod.FLIGHT_CONTROL));
        assertEquals(List.of("FLIGHT_CONTROL CHANGED"), problems(optional));
        // only something of the connection is gone
        final Requirements partly = with(installed("create_flight_control", "1.0.0"), Map.of(OtherMod.FLIGHT_CONTROL, Requirements.Kind.PARTLY));
        assertTrue(partly.areMet());
        assertTrue(partly.fits(OtherMod.FLIGHT_CONTROL));
        assertEquals(List.of("FLIGHT_CONTROL PARTLY"), problems(partly));
    }

    @Test
    void onlyLaterVersionsAreLookedInto() {
        final Set<OtherMod> looked = new java.util.HashSet<>();
        new Requirements(installed("sable", "2.0.8", "create_flight_control", "0.9.1")::get, later -> {
            looked.addAll(later);
            return Map.of();
        });
        assertEquals(Set.of(OtherMod.SABLE), looked);
        // the known versions cost no time, and with something missing nobody needs to look
        new Requirements(installed()::get, later -> {
            throw new AssertionError("looked for the parts of " + later);
        });
        new Requirements(installed("sable", "2.0.8", "create", null)::get, later -> {
            throw new AssertionError("looked for the parts of " + later);
        });
    }

    @Test
    void textsCanBeShownInTheWindow() {
        for (final OtherMod mod : OtherMod.values()) {
            for (final Requirements.Kind kind : Requirements.Kind.values()) {
                for (final boolean russian : new boolean[]{true, false}) {
                    final String text = Wording.describe(new Requirements.Problem(mod, kind, kind == Requirements.Kind.MISSING ? null : "1.2.3"), russian);
                    assertTrue(Arrays.stream(new String[]{"'", "{", "%", "null"}).noneMatch(text::contains), text);
                    assertTrue(text.endsWith(mod.page()), text);
                    assertTrue(text.contains(mod.title()), text);
                    assertEquals(kind != Requirements.Kind.MISSING, text.contains("1.2.3"), text);
                }
            }
        }
    }
}
