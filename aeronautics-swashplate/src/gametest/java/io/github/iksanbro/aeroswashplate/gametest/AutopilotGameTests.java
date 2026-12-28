package io.github.iksanbro.aeroswashplate.gametest;

import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Rotorcraft on the autopilot of the mod Create: Flight Control: its navigation terminal flies routes, its flight terminal follows a pilot's
 * view. Each test needs that mod in the mods folder of the test server; without it it does nothing. What they do is in {@link AutopilotFlights}:
 * the methods of this class are looked at also if the mod is not there, and so nothing of it may be in them.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AutopilotGameTests {
    private static final String FIELD = "field";

    private AutopilotGameTests() {
    }

    private static boolean there(final GameTestHelper helper) {
        return CompatGameTests.needs(helper, "create_flight_control");
    }

    @GameTest(template = FIELD, batch = "autopilot_route", timeoutTicks = 4000)
    public static void autopilotFliesARoute(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotFliesARoute(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_corners", timeoutTicks = 4000)
    public static void autopilotFliesCorners(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotFliesCorners(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_hops", timeoutTicks = 6000)
    public static void autopilotMakesShortHops(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotMakesShortHops(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_release", timeoutTicks = 4000)
    public static void autopilotReleasesTheCraft(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotReleasesTheCraft(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_low", timeoutTicks = 4000)
    public static void autopilotTakesOffAndLands(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotTakesOffAndLands(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_circle", timeoutTicks = 4000)
    public static void autopilotFliesCircles(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotFliesCircles(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_after", timeoutTicks = 4000)
    public static void autopilotFliesAfterSomethingThatMoves(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotFliesAfterSomethingThatMoves(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_curve", timeoutTicks = 4000)
    public static void autopilotFliesACurve(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotFliesACurve(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_level_curves", timeoutTicks = 4000)
    public static void autopilotFliesCurvesInOneHeight(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotFliesCurvesInOneHeight(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_curves", timeoutTicks = 4000)
    public static void autopilotFliesCurvesFast(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotFliesCurvesFast(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_arcs", timeoutTicks = 4000)
    public static void autopilotFliesCurvesWithTheFlightTerminal(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotFliesCurvesWithTheFlightTerminal(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_bow", timeoutTicks = 4000)
    public static void autopilotTakesOffInACurve(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotTakesOffInACurve(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_behind", timeoutTicks = 4000)
    public static void autopilotFliesAfterSomethingWithTheFlightTerminal(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotFliesAfterSomethingWithTheFlightTerminal(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_unset", timeoutTicks = 4000)
    public static void autopilotWithTheRingsAsTheyCome(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotWithTheRingsAsTheyCome(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_holding", timeoutTicks = 4000)
    public static void autopilotWithARingThatHoldsAngles(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotWithARingThatHoldsAngles(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_load", timeoutTicks = 4000)
    public static void autopilotWithALoadOnOneSide(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotWithALoadOnOneSide(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_slow", timeoutTicks = 4000)
    public static void autopilotWithSlowRotors(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotWithSlowRotors(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_fast", timeoutTicks = 4000)
    public static void autopilotFliesFast(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotFliesFast(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_heavy", timeoutTicks = 4000)
    public static void autopilotWithAHeavyLoad(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotWithAHeavyLoad(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_along", timeoutTicks = 4000)
    public static void autopilotPointsAlongTheWay(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotPointsAlongTheWay(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_turning", timeoutTicks = 4000)
    public static void autopilotTurnsOnItsWay(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotTurnsOnItsWay(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_away", timeoutTicks = 4000)
    public static void autopilotFliesOnAfterUnloading(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotFliesOnAfterUnloading(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_pilot", timeoutTicks = 4000)
    public static void flightTerminalFollowsThePilot(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.flightTerminalFollowsThePilot(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_leaning", timeoutTicks = 4000)
    public static void flightTerminalLeansTheCraft(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.flightTerminalLeansTheCraft(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_leaning_ring", timeoutTicks = 4000)
    public static void flightTerminalWithARingThatHoldsAngles(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.flightTerminalWithARingThatHoldsAngles(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_following", timeoutTicks = 4000)
    public static void autopilotWithTheFlightTerminal(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotWithTheFlightTerminal(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_drone", timeoutTicks = 4000)
    public static void autopilotFliesADrone(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotFliesADrone(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_tilting_drone", timeoutTicks = 4000)
    public static void autopilotFliesATiltingDrone(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotFliesATiltingDrone(helper);
        }
    }

    @GameTest(template = FIELD, batch = "autopilot_tail", timeoutTicks = 4000)
    public static void autopilotWithATailRotor(final GameTestHelper helper) {
        if (there(helper)) {
            AutopilotFlights.autopilotWithATailRotor(helper);
        }
    }
}
