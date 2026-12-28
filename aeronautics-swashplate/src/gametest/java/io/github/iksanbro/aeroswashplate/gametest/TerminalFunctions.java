package io.github.iksanbro.aeroswashplate.gametest;

import ace.flight.control.MouseFlightReticle;
import ace.flight.navigation.NavigationProfileDefinition;
import ace.flight.navigation.NavigationProfileDraft;
import ace.flight.navigation.NavigationProfileDraft.AxisDraft;
import ace.flight.navigation.NavigationProfileDraft.EndBehavior;
import ace.flight.navigation.NavigationProfileDraft.PathDraft;
import ace.flight.physics.FccAirframeMode;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import org.joml.Vector3d;

import java.util.List;
import java.util.Optional;
import java.util.function.DoubleSupplier;

import static io.github.iksanbro.aeroswashplate.gametest.AutopilotFlights.ahead;
import static io.github.iksanbro.aeroswashplate.gametest.AutopilotFlights.by;
import static io.github.iksanbro.aeroswashplate.gametest.AutopilotFlights.to;
import static io.github.iksanbro.aeroswashplate.gametest.FlightOrders.press;
import static io.github.iksanbro.aeroswashplate.gametest.FlightOrders.signal;

/**
 * What {@link FlightFunctionGameTests} does with the flight terminal and the navigation terminal of the mod Create: Flight Control. Only
 * touched if that mod is there.
 */
final class TerminalFunctions {
    private TerminalFunctions() {
    }

    // ------------------------------------------------------------------------------------------------------------
    // the flight terminal

    /**
     * Nobody sits at it: redstone signals turn the craft about its three axes.
     */
    static void flightTerminalSignals(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("terminal signals", 72, 256);
        final DoubleSupplier x = () -> program.rate().x;
        final DoubleSupplier z = () -> program.rate().z;
        program.then("up", 200, rig -> {
                    rig.hold(30.0);
                    signal(rig.speed, "master_switch", 15);
                    signal(rig.turning, "master_switch", 15);
                    signal(rig.pilot, "master_switch", 15);
                }).height(30.0, 0.3).leans(1.0).turns(0.0)
                .then("to the left", 100, rig -> signal(rig.pilot, "yaw_left", 15)).height(30.0, 0.3).turns(0.2).leans(3.0)
                .then("a little", 60, rig -> signal(rig.pilot, "yaw_left", 5)).turns(0.2 / 3.0).leans(3.0)
                .then("to the right", 100, rig -> {
                    signal(rig.pilot, "yaw_left", 0);
                    signal(rig.pilot, "yaw_right", 15);
                }).turns(-0.2).leans(3.0)
                .then("both", 60, rig -> signal(rig.pilot, "yaw_left", 15)).turns(0.0).leans(3.0)
                .then("stop", 40, rig -> {
                    signal(rig.pilot, "yaw_left", 0);
                    signal(rig.pilot, "yaw_right", 0);
                }).turns(0.0).leans(3.0).height(30.0, 0.3)
                .then("nose down", 20, rig -> signal(rig.pilot, "pitch_down", 15)).is("about x", x, -0.2, 0.04).turns(0.0)
                .then("nose up", 40, rig -> {
                    signal(rig.pilot, "pitch_down", 0);
                    signal(rig.pilot, "pitch_up", 15);
                }).is("about x", x, 0.2, 0.04).turns(0.0)
                .then("nose down again", 20, rig -> {
                    signal(rig.pilot, "pitch_up", 0);
                    signal(rig.pilot, "pitch_down", 15);
                }).is("about x", x, -0.2, 0.04)
                .then("still", 40, rig -> signal(rig.pilot, "pitch_down", 0)).is("about x", x, 0.0, 0.02).leans(5.0)
                .then("over to the right", 20, rig -> signal(rig.pilot, "roll_right", 15)).is("about z", z, -0.2, 0.04).turns(0.0)
                .then("over to the left", 40, rig -> {
                    signal(rig.pilot, "roll_right", 0);
                    signal(rig.pilot, "roll_left", 15);
                }).is("about z", z, 0.2, 0.04).turns(0.0)
                .then("over to the right again", 20, rig -> {
                    signal(rig.pilot, "roll_left", 0);
                    signal(rig.pilot, "roll_right", 15);
                }).is("about z", z, -0.2, 0.04)
                .then("still again", 40, rig -> signal(rig.pilot, "roll_right", 0)).is("about z", z, 0.0, 0.02).leans(7.0)
                .then("hit", 80, rig -> program.blow(0.6, 1.0, -0.6)).is("about x", x, 0.0, 0.02).is("about z", z, 0.0, 0.02).turns(0.0)
                // (the attitude stabilizer takes over, and the speed regulator)
                .then("switched off", 200, rig -> {
                    signal(rig.pilot, "master_switch", 0);
                    signal(rig.speed, "master_switch", 0);
                    rig.level(true, true);
                }).height(30.0, 0.3).leans(1.0).turns(0.0).flies(0.0, 0.0, 0.0);
        program.fly(helper);
    }

    /**
     * A pilot sits at it: looks around, has a free view, rolls the craft by hand, leaves the controls, and takes them again. The regulator that
     * keeps a craft from turning would slow the turns down, with any craft.
     */
    static void flightTerminalSwitches(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("terminal switches", 73, 256);
        final DoubleSupplier z = () -> program.rate().z;
        program.then("up", 240, rig -> {
                    rig.hold(20.0);
                    rig.sit();
                    signal(rig.turning, "master_switch", 15);
                }).always(rig -> rig.look(0.0, 0.0)).height(20.0, 0.3).points(0.0).leans(1.0)
                .then("looks to the east", 80, rig -> {
                }).always(rig -> rig.look(90.0, 0.0)).height(20.0, 0.3).turns(-0.18).leans(1.0)
                .then("and points there", 160, rig -> {
                }).always(rig -> rig.look(90.0, 0.0)).height(20.0, 0.3).points(90.0).leans(1.0)
                // (the game tells the terminal then that the craft is to go on as it does)
                .then("a free view", 100, rig -> signal(rig.pilot, "toggle_view_lock", 15))
                .always(rig -> rig.pilot.setTargetDirection(0.0, 0.0, 1.0, false, MouseFlightReticle.DEFAULT_LEVELING_ANGLE, true)).height(20.0, 0.3).points(90.0).leans(1.0)
                .then("looks to the south", 240, rig -> signal(rig.pilot, "toggle_view_lock", 0)).always(rig -> rig.look(180.0, 0.0)).height(20.0, 0.3).points(180.0).leans(1.0)
                .then("the view goes back", 60, rig -> press(rig.pilot, "reset_view")).always(rig -> rig.look(180.0, 0.0)).height(20.0, 0.3).points(180.0).leans(1.0)
                // (a craft that is carried by its rotors cannot lean and stay where it is)
                .then("rolls, but has to stay", 40, rig -> signal(rig.pilot, "roll_right", 15)).always(rig -> rig.look(180.0, 0.0)).height(20.0, 0.3).leans(1.0)
                .flies(0.0, 0.0, 0.0)
                .then("rolls to the right", 20, rig -> signal(rig.speed, "master_switch", 15)).always(rig -> rig.look(180.0, 0.0)).is("about z", z, -0.2, 0.04)
                .then("stops", 100, rig -> {
                    signal(rig.pilot, "roll_right", 0);
                    signal(rig.speed, "master_switch", 0);
                }).always(rig -> rig.look(180.0, 0.0)).height(20.0, 0.3).points(180.0).leans(1.0).flies(0.0, 0.0, 0.0)
                .then("no hands", 100, rig -> press(rig.pilot, "toggle_mouse_control")).always(rig -> rig.look(0.0, 0.0)).height(20.0, 0.3).points(180.0).leans(1.0)
                .then("hands again", 240, rig -> press(rig.pilot, "toggle_mouse_control")).always(rig -> rig.look(90.0, 0.0)).height(20.0, 0.3).points(90.0).leans(1.0)
                .then("nobody looks", 100, rig -> {
                }).height(20.0, 0.3).points(90.0).leans(1.0)
                .then("switched off", 100, rig -> rig.pilot.setDefaultEnabled(false)).height(20.0, 0.3).points(90.0).leans(1.5).flies(0.0, 0.0, 0.0);
        program.fly(helper);
    }

    // ------------------------------------------------------------------------------------------------------------
    // the navigation terminal

    /**
     * Its three signals, another route in flight, and the route taken out of it.
     */
    static void navigationSwitches(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("route switches", 74, 256);
        final DoubleSupplier point = () -> program.rig().terminal.displayWaypointIndex();
        program.then("under way", 180, rig -> program.route(EndBehavior.HOVER, ahead(0, 12, 0), ahead(40, 12, 0), ahead(40, 12, -30), ahead(0, 12, -30)))
                .is("goes to point", point, 1, 0.0).height(12.0, 0.3)
                .then("the next one", 60, rig -> press(rig.terminal, "next_path")).is("goes to point", point, 2, 0.0).height(12.0, 0.3)
                .then("and the last one", 60, rig -> press(rig.terminal, "next_path")).is("goes to point", point, 3, 0.0).height(12.0, 0.3)
                .then("back twice", 60, rig -> {
                    press(rig.terminal, "previous_path");
                    press(rig.terminal, "previous_path");
                }).is("goes to point", point, 1, 0.0).height(12.0, 0.3)
                .then("switched off", 140, rig -> signal(rig.terminal, "master_switch", 15)).height(12.0, 0.3).flies(0.0, 0.0, 0.0).leans(1.0).turns(0.0)
                .then("switched on", 760, rig -> signal(rig.terminal, "master_switch", 0)).stays(0.0, 12.0, -30.0, 0.1).flies(0.0, 0.0, 0.0).leans(1.0)
                .then("there, and back once", 300, rig -> press(rig.terminal, "previous_path")).height(12.0, 0.3)
                .then("another route", 200, rig -> program.route(EndBehavior.HOVER, to(20, 16, -20), to(20, 16, 0)))
                .then("and another one", 300, rig -> program.route(EndBehavior.HOVER, to(5, 14, -15))).stays(5.0, 14.0, -15.0, 0.1).flies(0.0, 0.0, 0.0).points(0.0).leans(1.0)
                .then("under way again", 100, rig -> program.route(EndBehavior.HOVER, to(40, 14, -15)))
                .then("no route any more", 100, FlightControlRig::eject).height(14.0, 0.3).flies(0.0, 0.0, 0.0).leans(1.0).turns(0.0);
        program.fly(helper);
    }

    /**
     * How fast it is to fly and to turn on each path, and past the last point without a stop.
     */
    static void navigationThrottles(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("throttles", 75, 256);
        program.then("up", 200, rig -> program.route(EndBehavior.HOVER, to(0, 12, 0))).stays(0.0, 12.0, 0.0, 0.1)
                .then("a third", 160, rig -> program.route(EndBehavior.HOVER, throttled(to(0, 12, -60), 5, 15))).flies(5.0 / 3.0, 0.0, 0.0).height(12.0, 0.3)
                .then("one of fifteen", 100, rig -> program.route(EndBehavior.HOVER, throttled(to(0, 12, -60), 1, 15))).flies(1.0 / 3.0, 0.0, 0.0).height(12.0, 0.3)
                .then("all of it", 100, rig -> program.route(EndBehavior.HOVER, throttled(to(0, 12, -60), 15, 15))).flies(5.0, 0.0, 0.0).height(12.0, 0.3)
                .then("there", 260, rig -> {
                }).stays(0.0, 12.0, -60.0, 0.1).points(0.0)
                .then("round slowly", 100, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, throttled(facing(0, 12, -60, 170.0), 15, 5))).turns(-0.2 / 3.0)
                .then("round", 100, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, throttled(facing(0, 12, -60, 170.0), 15, 15))).turns(-0.2)
                .then("past the point", 400, rig -> program.route(new NavigationProfileDraft("test", List.of(to(0, 12, -30)), EndBehavior.RELEASE_CONTROL,
                        NavigationProfileDraft.HoverAttitudeDraft.zero(), List.of(), false)))
                // (five meters a second along each axis of the craft, and it flies between them)
                .never("speed", () -> program.goes().length(), 5.0 * Math.sqrt(2.0)).height(12.0, 0.3).flies(0.0, 0.0, 0.0).leans(1.0);
        program.fly(helper);
    }

    /**
     * What it does at the end of a route.
     */
    static void navigationEnds(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("ends", 76, 256);
        program.then("hovers to the east", 460, rig -> program.route(new NavigationProfileDraft.HoverAttitudeDraft(0.0, 0.0, 90.0), to(0, 12, 0), to(0, 12, -10)))
                .stays(0.0, 12.0, -10.0, 0.1).points(90.0).leans(1.0).flies(0.0, 0.0, 0.0)
                // (no rotor holds a craft in its place while it leans)
                .then("hovers leaning", 300, rig -> program.route(new NavigationProfileDraft.HoverAttitudeDraft(-10.0, 10.0, 90.0), to(0, 14, -10)))
                .stays(0.0, 14.0, -10.0, 0.3).leans(1.5).flies(0.0, 0.0, 0.0)
                .then("holds the last one", 400, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, to(0, 14, -10), facing(10, 14, -10, 45.0)))
                .stays(10.0, 14.0, -10.0, 0.1).points(45.0).leans(1.0).flies(0.0, 0.0, 0.0)
                .then("lets go", 300, rig -> program.route(EndBehavior.RELEASE_CONTROL, to(10, 14, 0))).stays(10.0, 14.0, 0.0, 0.8).leans(1.0).flies(0.0, 0.0, 0.0).turns(0.0)
                // (only for airplanes: the terminal says so and does nothing)
                .then("no landing", 100, rig -> program.route(EndBehavior.APPROACH_LANDING, following(0, 8, 0), following(0, 2, -10))).height(14.0, 0.3).flies(0.0, 0.0, 0.0)
                .leans(1.0).turns(0.0)
                .then("and a route again", 300, rig -> program.route(EndBehavior.HOVER, to(0, 10, 0))).stays(0.0, 10.0, 0.0, 0.1).points(0.0).leans(1.0);
        program.fly(helper);
    }

    /**
     * Points that are told from where the craft is, and along its own axes.
     */
    static void navigationFrames(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("frames", 77, 256);
        final Vector3d from = new Vector3d();
        program.then("up", 320, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, facing(0, 12, 0, 90.0))).stays(0.0, 12.0, 0.0, 0.1).points(90.0)
                .then("ten to the south of here", 200, rig -> {
                    from.set(program.at());
                    rig.fly(EndBehavior.HOLD_LAST_TARGET, here(0.0, 2.0, 10.0, 90.0, false));
                }).is("off its place", () -> program.at().distance(new Vector3d(from).add(0.0, 2.0, 10.0)), 0.0, 0.1).flies(0.0, 0.0, 0.0).leans(1.0)
                .then("twelve ahead of here", 200, rig -> {
                    from.set(program.at());
                    rig.fly(EndBehavior.HOLD_LAST_TARGET, here(0.0, -1.0, -12.0, 90.0, true));
                }).is("off its place", () -> program.at().distance(new Vector3d(from).add(12.0, -1.0, 0.0)), 0.0, 0.1).flies(0.0, 0.0, 0.0).leans(1.0)
                .never("low", () -> from.y - program.at().y, 1.2)
                // (a point that is always as far ahead: it goes on and on)
                .then("always to the north", 160, rig -> rig.fly(EndBehavior.HOVER, always(0.0, 0.0, -8.0, 0.0)))
                // (as if it was about to stop there, eight blocks ahead: with 1 m/s2)
                .is("north", () -> north(program), 4.0, 0.2).never("fast", () -> north(program), 4.6).height(13.0, 0.3)
                .then("no more", 100, FlightControlRig::eject).flies(0.0, 0.0, 0.0).leans(1.0);
        program.fly(helper);
    }

    /**
     * Round a point the other way, along a circle that leans, along one that stands upright, and fast along a small one.
     */
    static void navigationOrbits(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("orbits", 78, 256);
        final Vector3d[] normals = {new Vector3d(0.0, 1.0, 0.0), new Vector3d(0.5, 1.0, 0.0).normalize(), new Vector3d(1.0, 0.0, 0.0)};
        final double[] radius = {12.0, 10.0, 8.0};
        final String[] names = {"the other way", "leaning", "upright"};
        program.then("up", 260, rig -> program.route(EndBehavior.HOVER, to(0, 20, 0))).stays(0.0, 20.0, 0.0, 0.1);
        for (int i = 0; i < names.length; i++) {
            final Vector3d normal = normals[i];
            final double wide = radius[i];
            program.then(names[i] + ", there", 400, rig -> program.route(EndBehavior.HOVER, by(new NavigationProfileDefinition.OrbitFlightPreset(wide,
                            NavigationProfileDefinition.OrbitDirection.COUNTERCLOCKWISE, normal.x, normal.y, normal.z), 0, 20, 0)))
                    .then(names[i], 400, rig -> {
                    }).never("off the circle", () -> beside(program, normal, wide), i == 2 ? 0.6 : 0.3).never("leans", program::lean, 25.0);
        }
        program.then("fast", 400, rig -> {
                    rig.limit(9.0);
                    program.route(EndBehavior.HOVER, by(new NavigationProfileDefinition.OrbitFlightPreset(20.0, NavigationProfileDefinition.OrbitDirection.CLOCKWISE, 0.0, 1.0, 0.0), 0, 20, 0));
                }).then("fast round", 300, rig -> {
                }).never("off the circle", () -> beside(program, normals[0], 20.0), 0.5).never("leans", program::lean, 27.0)
                .then("and still", 260, rig -> {
                    rig.limit(5.0);
                    program.route(EndBehavior.HOVER, to(0, 20, 0));
                }).flies(0.0, 0.0, 0.0).leans(1.0);
        program.fly(helper);
    }

    /**
     * Somebody has set the computer to an airplane: the craft must not come to harm.
     */
    static void navigationForAirplanes(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("airplane", 79, 256);
        program.then("up", 260, rig -> program.route(EndBehavior.HOVER, to(0, 20, 0))).stays(0.0, 20.0, 0.0, 0.1)
                .then("an airplane", 200, rig -> rig.computer.setAirframeMode(FccAirframeMode.FIXED_WING)).never("leans", program::lean, 45.0)
                .then("on a route", 300, rig -> program.route(EndBehavior.HOVER, following(0, 20, -40), following(30, 25, -40))).never("leans", program::lean, 45.0)
                .never("low", () -> -program.high(), -5.0)
                .then("not any more", 500, rig -> {
                    rig.computer.setAirframeMode(FccAirframeMode.GENERAL);
                    program.route(EndBehavior.HOVER, to(0, 20, -20));
                }).stays(0.0, 20.0, -20.0, 0.1).leans(1.0).points(0.0);
        program.fly(helper);
    }

    /**
     * @return how fast it flies to the north [m/s]
     */
    private static double north(final FlightProgram program) {
        final double heading = Math.toRadians(program.heading());
        return program.goes().z * Math.cos(heading) - program.goes().x * Math.sin(heading);
    }

    private static double beside(final FlightProgram program, final Vector3d normal, final double radius) {
        final BlockPos ground = program.ground();
        final Vector3d from = program.at().sub(AutopilotFlights.above(ground, 0.0, 20.0, 0.0));
        final double out = from.dot(normal);
        return Math.hypot(new Vector3d(from).fma(-out, normal).length() - radius, out);
    }

    /**
     * Straight there, with the nose to there [deg].
     */
    static PathDraft facing(final double x, final double height, final double z, final double heading) {
        return PathDraft.fixed(x, height, z, 0.0, 0.0, heading);
    }

    private static PathDraft throttled(final PathDraft to, final int speed, final int turning) {
        return new PathDraft(to.x(), to.y(), to.z(), to.pitch(), to.roll(), to.yaw(), speed, turning, to.xReference(), to.yReference(), to.zReference(), to.flightPreset());
    }

    private static PathDraft following(final double x, final double height, final double z) {
        final PathDraft to = to(x, height, z);
        return new PathDraft(x, height, z, to.pitch(), to.roll(), to.yaw(), to.linearVelocityThrottle(), to.angularVelocityThrottle(), to.xReference(), to.yReference(), to.zReference(),
                to.flightPreset(), to.offsetFrame(), NavigationProfileDefinition.AttitudeControl.FOLLOW_FLIGHT_TERMINAL, false);
    }

    /**
     * That far from where it is when the path begins.
     *
     * @param own along its own axes
     */
    private static PathDraft here(final double x, final double y, final double z, final double heading, final boolean own) {
        return new PathDraft(x, y, z, AxisDraft.fixedAngle(0.0), AxisDraft.fixedAngle(0.0), AxisDraft.fixedAngle(heading), 15, 15,
                Optional.of(NavigationProfileDefinition.SelfStaticVariableReference.X), Optional.of(NavigationProfileDefinition.SelfStaticVariableReference.Y),
                Optional.of(NavigationProfileDefinition.SelfStaticVariableReference.Z), NavigationProfileDefinition.DirectFlightPreset.INSTANCE, Optional.empty(),
                NavigationProfileDefinition.AttitudeControl.CUSTOM, own);
    }

    /**
     * That far from where it is at any time.
     */
    private static PathDraft always(final double x, final double y, final double z, final double heading) {
        return new PathDraft(x, y, z, AxisDraft.fixedAngle(0.0), AxisDraft.fixedAngle(0.0), AxisDraft.fixedAngle(heading), 15, 15,
                Optional.of(NavigationProfileDefinition.SelfVariableReference.X), Optional.of(NavigationProfileDefinition.SelfVariableReference.Y),
                Optional.of(NavigationProfileDefinition.SelfVariableReference.Z), NavigationProfileDefinition.DirectFlightPreset.INSTANCE, Optional.empty(),
                NavigationProfileDefinition.AttitudeControl.CUSTOM, false);
    }
}
