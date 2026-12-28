package io.github.iksanbro.aeroswashplate.gametest;

import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Every function of the mod Create: Flight Control that moves a craft, with a helicopter of this mod. Each test needs that mod in the mods
 * folder of the test server; without it it does nothing. What they do is in {@link FlightFunctions}, {@link TerminalFunctions} and
 * {@link OtherFunctions}: the methods of this class are looked at also if the mod is not there, and so nothing of it may be in them.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FlightFunctionGameTests {
    private static final String FIELD = "field";

    private FlightFunctionGameTests() {
    }

    private static boolean there(final GameTestHelper helper) {
        return CompatGameTests.needs(helper, "create_flight_control");
    }

    @GameTest(template = FIELD, batch = "flightfunction_rings_1", timeoutTicks = 6000)
    public static void ringSettingsDoNotMatter(final GameTestHelper helper) {
        if (there(helper)) {
            FlightFunctions.ringSettingsDoNotMatter(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_rings_2", timeoutTicks = 6000)
    public static void ringSettingsDoNotMatterEither(final GameTestHelper helper) {
        if (there(helper)) {
            FlightFunctions.ringSettingsDoNotMatterEither(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_computer", timeoutTicks = 8000)
    public static void computerSwitches(final GameTestHelper helper) {
        if (there(helper)) {
            FlightFunctions.computerSwitches(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_settings", timeoutTicks = 8000)
    public static void computerSettings(final GameTestHelper helper) {
        if (there(helper)) {
            FlightFunctions.computerSettings(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_altitude", timeoutTicks = 8000)
    public static void altitudeStabilizer(final GameTestHelper helper) {
        if (there(helper)) {
            FlightFunctions.altitudeStabilizer(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_attitude", timeoutTicks = 8000)
    public static void attitudeStabilizer(final GameTestHelper helper) {
        if (there(helper)) {
            FlightFunctions.attitudeStabilizer(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_speed", timeoutTicks = 8000)
    public static void speedRegulator(final GameTestHelper helper) {
        if (there(helper)) {
            FlightFunctions.speedRegulator(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_turning", timeoutTicks = 8000)
    public static void turningRegulator(final GameTestHelper helper) {
        if (there(helper)) {
            FlightFunctions.turningRegulator(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_terminal_signals", timeoutTicks = 8000)
    public static void flightTerminalSignals(final GameTestHelper helper) {
        if (there(helper)) {
            TerminalFunctions.flightTerminalSignals(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_terminal_switches", timeoutTicks = 8000)
    public static void flightTerminalSwitches(final GameTestHelper helper) {
        if (there(helper)) {
            TerminalFunctions.flightTerminalSwitches(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_route_switches", timeoutTicks = 8000)
    public static void navigationSwitches(final GameTestHelper helper) {
        if (there(helper)) {
            TerminalFunctions.navigationSwitches(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_route_throttles", timeoutTicks = 8000)
    public static void navigationThrottles(final GameTestHelper helper) {
        if (there(helper)) {
            TerminalFunctions.navigationThrottles(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_route_ends", timeoutTicks = 8000)
    public static void navigationEnds(final GameTestHelper helper) {
        if (there(helper)) {
            TerminalFunctions.navigationEnds(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_route_frames", timeoutTicks = 8000)
    public static void navigationFrames(final GameTestHelper helper) {
        if (there(helper)) {
            TerminalFunctions.navigationFrames(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_route_orbits", timeoutTicks = 8000)
    public static void navigationOrbits(final GameTestHelper helper) {
        if (there(helper)) {
            TerminalFunctions.navigationOrbits(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_route_airplane", timeoutTicks = 8000)
    public static void navigationForAirplanes(final GameTestHelper helper) {
        if (there(helper)) {
            TerminalFunctions.navigationForAirplanes(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_distance", timeoutTicks = 8000)
    public static void distanceRegulator(final GameTestHelper helper) {
        if (there(helper)) {
            OtherFunctions.distanceRegulator(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_distance_ahead", timeoutTicks = 8000)
    public static void distanceAhead(final GameTestHelper helper) {
        if (there(helper)) {
            OtherFunctions.distanceAhead(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_creative", timeoutTicks = 8000)
    public static void creativeComputer(final GameTestHelper helper) {
        if (there(helper)) {
            OtherFunctions.creativeComputer(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_wings", timeoutTicks = 8000)
    public static void integratedSails(final GameTestHelper helper) {
        if (there(helper)) {
            OtherFunctions.wings(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_flaps", timeoutTicks = 8000)
    public static void flapBearings(final GameTestHelper helper) {
        if (there(helper)) {
            OtherFunctions.flaps(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_thruster", timeoutTicks = 8000)
    public static void vectorThruster(final GameTestHelper helper) {
        if (there(helper)) {
            OtherFunctions.vectorThruster(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_proxy", timeoutTicks = 8000)
    public static void redstoneProxy(final GameTestHelper helper) {
        if (there(helper)) {
            OtherFunctions.redstoneProxy(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_tests", timeoutTicks = 8000)
    public static void computerTests(final GameTestHelper helper) {
        if (there(helper)) {
            OtherFunctions.computerTests(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_drone", timeoutTicks = 8000)
    public static void droneFunctions(final GameTestHelper helper) {
        if (there(helper)) {
            OtherFunctions.droneFunctions(helper, false);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_tilting_drone", timeoutTicks = 8000)
    public static void tiltingDroneFunctions(final GameTestHelper helper) {
        if (there(helper)) {
            OtherFunctions.droneFunctions(helper, true);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_motor", timeoutTicks = 8000)
    public static void motorOnARoute(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.motorOnARoute(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_slow", timeoutTicks = 8000)
    public static void slowRotorsOnARoute(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.slowRotors(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_fast", timeoutTicks = 8000)
    public static void fastOnSlowRotors(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.fastOnSlowRotors(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_hits", timeoutTicks = 8000)
    public static void hitsOnARoute(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.hitsOnARoute(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_broken", timeoutTicks = 8000)
    public static void brokenPartsInFlight(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.brokenParts(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_ceiling", timeoutTicks = 8000)
    public static void ceilingOfTheAutopilot(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.ceiling(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_landings", timeoutTicks = 8000)
    public static void landingsOfTheAutopilot(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.landings(helper, "landings", 97, false);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_levitite", timeoutTicks = 8000)
    public static void levititeOnTheAutopilot(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.landings(helper, "levitite", 98, true);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_random_1", timeoutTicks = 8000)
    public static void randomOrders(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.randomOrders(helper, "random", 91, 1L);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_random_2", timeoutTicks = 8000)
    public static void randomOrdersAgain(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.randomOrders(helper, "random again", 92, 2L);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_random_drone", timeoutTicks = 8000)
    public static void randomDrone(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.randomOrdersForADrone(helper, 3L, false);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_random_tilting_drone", timeoutTicks = 8000)
    public static void randomTiltingDrone(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.randomOrdersForADrone(helper, 4L, true);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_headings", timeoutTicks = 8000)
    public static void headingsOfACraft(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.headings(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_headings_long", timeoutTicks = 8000)
    public static void headingsOfALongCraft(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.headingsOfALongCraft(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_headings_drone", timeoutTicks = 8000)
    public static void headingsOfADrone(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.headingsOfADrone(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_heading_plain_drone", timeoutTicks = 8000)
    public static void headingOfAPlainDrone(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.headingOfAPlainDrone(helper);
        }
    }

    @GameTest(template = FIELD, batch = "flightfunction_stress_headings_tail", timeoutTicks = 8000)
    public static void headingsWithATailRotor(final GameTestHelper helper) {
        if (there(helper)) {
            FlightStress.headingsWithATailRotor(helper);
        }
    }
}
