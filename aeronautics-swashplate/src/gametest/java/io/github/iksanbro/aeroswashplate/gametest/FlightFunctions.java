package io.github.iksanbro.aeroswashplate.gametest;

import ace.flight.control.AttitudeHoldMode;
import ace.flight.control.BodyForwardFacing;
import ace.flight.navigation.NavigationProfileDraft;
import ace.flight.physics.AllocationPriority;
import ace.flight.physics.FccAirframeMode;
import ace.flight.redstone.RedstoneControllable;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity.MixingMode;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity.RangeMode;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;

import static io.github.iksanbro.aeroswashplate.gametest.AutopilotFlights.ahead;
import static io.github.iksanbro.aeroswashplate.gametest.AutopilotFlights.to;
import static io.github.iksanbro.aeroswashplate.gametest.FlightGameTests.leg;
import static io.github.iksanbro.aeroswashplate.gametest.FlightOrders.press;
import static io.github.iksanbro.aeroswashplate.gametest.FlightOrders.signal;

/**
 * What {@link FlightFunctionGameTests} does: a coaxial helicopter is put through the functions of the mod Create: Flight Control one after
 * another. Only touched if that mod is there.
 */
final class FlightFunctions {
    private FlightFunctions() {
    }

    // ------------------------------------------------------------------------------------------------------------
    // the angles that are set on the rings

    /**
     * What somebody has set on the rings of one of the crafts.
     */
    private record Rings(String name, int thrust, RangeMode way, int tilt, MixingMode mixing, int differential) {
        void set(final Helicopter heli) {
            heli.thrustRing.setPitchRange(this.thrust);
            heli.thrustRing.setRangeMode(this.way);
            heli.tiltRing.setPitchRange(this.tilt);
            heli.tiltRing.setMixing(this.mixing);
            heli.repeater.setRange(this.differential);
        }
    }

    static void ringSettingsDoNotMatter(final GameTestHelper helper) {
        ringsDoNotMatter(helper, List.of(
                new Rings("as they come", 10, RangeMode.UP, 10, MixingMode.SERVOS, 5),
                new Rings("all zero", 0, RangeMode.UP, 0, MixingMode.SERVOS, 0),
                new Rings("all the way", 45, RangeMode.UP, 45, MixingMode.CYCLIC_ONLY, 45),
                new Rings("the other way", -45, RangeMode.UP, -45, MixingMode.SERVOS, -45)));
    }

    static void ringSettingsDoNotMatterEither(final GameTestHelper helper) {
        ringsDoNotMatter(helper, List.of(
                new Rings("as they come", 10, RangeMode.UP, 10, MixingMode.SERVOS, 5),
                new Rings("one degree", 1, RangeMode.BOTH, 1, MixingMode.COLLECTIVE_ONLY, 1),
                new Rings("holding one degree", 5, RangeMode.UP, 1, MixingMode.HOLD_ANGLE, 2),
                new Rings("holding 45 degrees", 30, RangeMode.UP, 45, MixingMode.HOLD_ANGLE, -20)));
    }

    /**
     * Crafts that are the same but for what is set on their rings fly side by side, first on a route and then with the stabilizers alone. They
     * should do the same all the time. (Straight up the terminal turns the nose where the craft happens to drift, a centimeter to one side or to the
     * other. So they do not begin with that, and hover before.)
     */
    private static void ringsDoNotMatter(final GameTestHelper helper, final List<Rings> rings) {
        final int[][] pads = {{4, 4}, {20, 4}, {4, 20}, {20, 20}};
        final List<AutopilotFlights.Trip> trips = new ArrayList<>();
        final List<List<Spot>> tracks = new ArrayList<>();
        for (int i = 0; i < rings.size(); i++) {
            final Rings set = rings.get(i);
            final AutopilotFlights.Trip trip = new AutopilotFlights.Trip(set.name, 65 + i);
            trip.plan.unset = true;
            trip.plan.pad = new BlockPos(pads[i][0], 0, pads[i][1]);
            trip.start(256).first(() -> set.set(trip.flight.heli));
            trip.plan.add(leg("hover", 160).thrust(0).first(flight -> {
                trip.rig.hold(6.0);
                trip.rig.level(true, true);
            }));
            trip.route(set.name, 500, 25.0, NavigationProfileDraft.EndBehavior.HOVER, ahead(8, 15, 0), ahead(30, 20, 0), ahead(30, 12, -20)).first(() -> {
                trip.rig.hold(Double.NaN);
                trip.rig.level(false, false);
            }).but(way -> way.besideMost = 4.0);
            trip.plan.add(leg("stabilized", 160).thrust(0).first(flight -> {
                trip.rig.terminal.setDefaultEnabled(trip.rig.terminal.getConfigRevision(), false);
                trip.rig.coast(true);
                trip.rig.hold(14.0);
                trip.rig.level(true, true);
            }), leg("hit", 160).thrust(0).first(flight -> flight.blow(0.5, 0.6, -0.4)));
            trips.add(trip);
        }
        for (final AutopilotFlights.Trip trip : trips) {
            final List<Spot> track = new ArrayList<>();
            tracks.add(track);
            trip.plan.legs.stream().skip(2).forEach(leg -> {
                final Consumer<FlightGameTests.Leg> every = l -> {
                    final Helicopter heli = trip.flight.heli;
                    track.add(new Spot(heli.position().sub(heli.ground.getX(), heli.ground.getY(), heli.ground.getZ()), heli.lean(),
                            AutopilotFlights.heading(AutopilotFlights.nose(heli))));
                };
                leg.every(leg.every == null ? every : leg.every.andThen(every));
            });
        }
        FlightGameTests.flyTogether(helper, trips.stream().map(trip -> trip.plan).toList(), flights -> {
            final double[][] most = new double[trips.size()][];
            for (int i = 0; i < trips.size(); i++) {
                most[i] = off(tracks.getFirst(), tracks.get(i));
                AeroSwashplate.LOGGER.info("[gametest] function rings {}: {} m, {}° of lean, {}° of heading from the first one in {} ticks; {}", rings.get(i).name,
                        String.format(Locale.ROOT, "%.4f", most[i][0]), String.format(Locale.ROOT, "%.3f", most[i][1]), String.format(Locale.ROOT, "%.3f", most[i][2]),
                        tracks.get(i).size(), trips.get(i).ways.getFirst());
            }
            for (int i = 0; i < trips.size(); i++) {
                FlightGameTests.whole(flights.get(i));
                trips.get(i).ways.getFirst().check(helper);
                // (a craft that passes a corner one tick earlier leans over one tick earlier: 0.3 m at 6 m/s)
                helper.assertTrue(most[i][0] < 0.15 && most[i][1] < 0.8 && most[i][2] < 0.6, "the rings " + rings.get(i).name + " should not change how it flies: "
                        + most[i][0] + " m, " + most[i][1] + "° of lean, " + most[i][2] + "° of heading");
            }
        });
    }

    /**
     * Where a craft is over its pad, how it leans and where its nose points [deg].
     */
    private record Spot(Vector3d at, Vector3d lean, double heading) {
    }

    /**
     * @return how far a craft is from the way of the first one at most, and how much else it leans and points [m, deg]. (One that arrives a tick
     * earlier is a tick ahead from there on.)
     */
    private static double[] off(final List<Spot> first, final List<Spot> other) {
        final double[] most = new double[3];
        for (int tick = 0; tick < other.size(); tick++) {
            final Spot is = other.get(tick);
            final double[] least = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
            for (int then = Math.max(0, tick - 3); then <= Math.min(first.size() - 1, tick + 3); then++) {
                final Spot was = first.get(then);
                least[0] = Math.min(least[0], is.at.distance(was.at));
                least[1] = Math.min(least[1], is.lean.distance(was.lean));
                least[2] = Math.min(least[2], AutopilotFlights.between(is.heading, was.heading));
            }
            for (int i = 0; i < most.length; i++) {
                most[i] = Double.isInfinite(least[i]) ? most[i] : Math.max(most[i], least[i]);
            }
        }
        return most;
    }

    // ------------------------------------------------------------------------------------------------------------
    // the computer

    /**
     * Its switch, its signal, the preview and the tests: without its commands the rings are the player's, and there is no signal on them.
     */
    static void computerSwitches(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("computer", 66, 256);
        // (after a second, with flat blades that turn)
        final double falls = -6.0;
        program.then("hover", 260, rig -> {
                    rig.hold(35.0);
                    rig.level(true, true);
                }).height(35.0, 0.3).flies(0.0, 0.0, 0.0).leans(0.5).points(0.0)
                .then("signal on its switch", 20, rig -> signal(rig.computer, "master_switch", 15)).is("up", () -> program.goes().y, falls, 1.0)
                .then("signal gone", 200, rig -> signal(rig.computer, "master_switch", 0)).height(35.0, 0.3).flies(0.0, 0.0, 0.0).leans(0.5)
                .then("switched off", 20, rig -> rig.on(false)).is("up", () -> program.goes().y, falls, 1.0)
                .then("switched on", 200, rig -> rig.on(true)).height(35.0, 0.3).flies(0.0, 0.0, 0.0).leans(0.5)
                .then("preview", 20, rig -> rig.computer.workDryRun = true).is("up", () -> program.goes().y, falls, 1.0)
                .then("preview over", 200, rig -> rig.computer.workDryRun = false).height(35.0, 0.3).flies(0.0, 0.0, 0.0).leans(0.5)
                .then("tests", 20, rig -> rig.computer.setMode(1)).is("up", () -> program.goes().y, falls, 1.0)
                .then("tests over", 200, rig -> rig.computer.setMode(0)).height(35.0, 0.3).flies(0.0, 0.0, 0.0).leans(0.5);
        program.fly(helper);
    }

    /**
     * What is set in the menu of the computer: how it shares the forces out, how long it thinks about that, and what kind of craft it has.
     */
    static void computerSettings(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("settings", 67, 256);
        program.then("up", 200, rig -> {
            rig.hold(15.0);
            rig.level(true, true);
        }).height(15.0, 0.3).leans(0.5);
        final List<String> names = List.of("torques first", "one round", "a thousand rounds", "an airplane", "an airplane, one round", "without the weight");
        final List<Consumer<FlightControlRig>> settings = List.of(
                rig -> rig.computer.setAllocationPriority(AllocationPriority.TORQUE_PRIORITY),
                rig -> {
                    rig.computer.setAllocationPriority(AllocationPriority.BALANCED);
                    rig.computer.setSolverIterations(1);
                },
                rig -> rig.computer.setSolverIterations(1000),
                rig -> {
                    rig.computer.setSolverIterations(30);
                    rig.computer.setAirframeMode(FccAirframeMode.FIXED_WING);
                },
                rig -> rig.computer.setSolverIterations(1),
                rig -> {
                    rig.computer.setSolverIterations(30);
                    rig.computer.setAirframeMode(FccAirframeMode.GENERAL);
                    rig.computer.considerGravity = false;
                });
        for (int i = 0; i < names.size(); i++) {
            final Consumer<FlightControlRig> set = settings.get(i);
            final boolean light = i == names.size() - 1;
            program.then(names.get(i) + ", still", 160, set).height(light ? 13.9 : 15.0, 0.3).leans(0.5).flies(0.0, 0.0, 0.0)
                    .then(names.get(i) + ", forwards", 100, rig -> signal(rig.speed, "body_vz_neg", 15)).height(light ? 13.9 : 15.0, 0.3).flies(5.0, 0.0, 0.0).points(0.0)
                    .then(names.get(i) + ", stop", 100, rig -> signal(rig.speed, "body_vz_neg", 0)).height(light ? 13.9 : 15.0, 0.3).flies(0.0, 0.0, 0.0).leans(1.0);
        }
        program.fly(helper);
    }

    // ------------------------------------------------------------------------------------------------------------
    // the stabilizers

    static void altitudeStabilizer(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("altitude", 68, 256);
        final double[] here = new double[1];
        program.then("up", 200, rig -> {
                    rig.hold(12.0);
                    rig.level(true, true);
                }).height(12.0, 0.1).leans(0.5).never("over it", () -> program.high() - 12.0, 0.5)
                .then("one step up", 120, rig -> press(rig.altitude, "increase_preset_altitude")).height(17.0, 0.1)
                .then("two steps down", 120, rig -> {
                    press(rig.altitude, "decrease_preset_altitude");
                    press(rig.altitude, "decrease_preset_altitude");
                }).height(7.0, 0.1)
                .then("far up", 300, rig -> rig.hold(60.0)).height(60.0, 0.1).leans(0.5).never("over it", () -> program.high() - 60.0, 1.0)
                .then("far down", 400, rig -> rig.hold(8.0)).height(8.0, 0.1).leans(0.5).never("under it", () -> 8.0 - program.high(), 1.0)
                .then("what it has now", 120, rig -> {
                    here[0] = program.high();
                    press(rig.altitude, "switch_to_hold_current");
                }).is("height", program::high, 8.0, 0.1)
                .then("the preset again", 160, rig -> {
                    rig.altitude.setConfig(true, 10.0, 5.0, 0, true, rig.altitude.presetAltitude + 10.0, 0.0, 5.0);
                    press(rig.altitude, "switch_to_hold_preset");
                }).height(18.0, 0.1)
                .then("no lower than that", 200, rig -> {
                    press(rig.altitude, "switch_to_minimum_altitude");
                    signal(rig.speed, "body_vy_neg", 15);
                }).height(18.0, 1.1)
                .then("higher is allowed", 100, rig -> {
                    signal(rig.speed, "body_vy_neg", 0);
                    signal(rig.speed, "body_vy_pos", 15);
                }).flies(0.0, 5.0, 0.0)
                .then("switched off", 100, rig -> {
                    signal(rig.speed, "body_vy_pos", 0);
                    signal(rig.altitude, "master_switch", 15);
                }).flies(0.0, 0.0, 0.0).leans(0.5);
        program.fly(helper);
    }

    static void attitudeStabilizer(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("attitude", 69, 256);
        final double[] before = new double[1];
        final DoubleSupplier beside = () -> AutopilotFlights.between(program.heading(), before[0]);
        program.then("up", 200, rig -> {
                    rig.hold(30.0);
                    rig.level(true, true);
                    // (nothing else is to keep it from turning)
                    signal(rig.speed, "master_switch", 15);
                    signal(rig.turning, "master_switch", 15);
                }).height(30.0, 0.3).leans(0.5).points(0.0)
                .then("hit", 160, rig -> program.blow(1.0, 1.0, -0.8)).height(30.0, 0.3).leans(0.5).points(0.0).never("leans", () -> program.lean(), 45.0)
                // (which side is in front does not turn it: it keeps the heading it had)
                .then("the other side in front", 100, rig -> rig.attitude.setConfig(5.0, 1.0, AttitudeHoldMode.LEVEL, BodyForwardFacing.EAST, true)).leans(0.5).points(0.0)
                .then("level only", 60, rig -> press(rig.attitude, "level_no_yaw_mode")).leans(1.0)
                .then("hit, level only", 120, rig -> program.blow(-0.8, 0.5, 0.8)).height(30.0, 0.3).leans(1.0)
                .then("level again", 100, rig -> {
                    before[0] = program.heading();
                    press(rig.attitude, "level_mode");
                }).leans(1.0).is("beside its heading", beside, 0.0, 6.0).turns(0.0)
                .then("hit again", 160, rig -> {
                    before[0] = program.heading();
                    program.blow(0.7, -1.0, 0.7);
                }).leans(1.0).is("beside its heading", beside, 0.0, 1.0).turns(0.0)
                .then("as it is now", 100, rig -> press(rig.attitude, "hold_current_mode")).leans(1.0).is("beside its heading", beside, 0.0, 1.0)
                .then("hit, as it was", 160, rig -> program.blow(-0.8, 0.7, 0.8)).leans(1.0).is("beside its heading", beside, 0.0, 1.0)
                .then("switched off", 40, rig -> signal(rig.attitude, "master_switch", 15)).height(30.0, 0.3);
        program.fly(helper);
    }

    // ------------------------------------------------------------------------------------------------------------
    // the regulators

    static void speedRegulator(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("speed", 70, 256);
        program.then("up", 200, rig -> {
            rig.hold(20.0);
            rig.level(true, true);
        }).height(20.0, 0.3).leans(0.5);
        final String[] actions = {"body_vz_neg", "body_vz_pos", "body_vx_pos", "body_vx_neg"};
        final String[] names = {"forwards", "backwards", "right", "left"};
        final double[][] goes = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int i = 0; i < actions.length; i++) {
            final String action = actions[i];
            program.then(names[i], 100, rig -> signal(rig.speed, action, 15)).height(20.0, 0.3).flies(5.0 * goes[i][0], 0.0, 5.0 * goes[i][1]).points(0.0)
                    .then(names[i] + ", a little", 100, rig -> signal(rig.speed, action, 4)).height(20.0, 0.3).flies(5.0 * goes[i][0] * 4 / 15, 0.0, 5.0 * goes[i][1] * 4 / 15).points(0.0)
                    .then(names[i] + ", stop", 100, rig -> signal(rig.speed, action, 0)).height(20.0, 0.3).flies(0.0, 0.0, 0.0).points(0.0).leans(1.0);
        }
        program.then("up and down by it", 110, rig -> {
                    rig.hold(Double.NaN);
                    signal(rig.speed, "body_vy_pos", 15);
                }).flies(0.0, 5.0, 0.0).leans(1.0)
                .then("down", 110, rig -> {
                    signal(rig.speed, "body_vy_pos", 0);
                    signal(rig.speed, "body_vy_neg", 9);
                }).flies(0.0, -3.0, 0.0).leans(1.0)
                .then("all three", 100, rig -> {
                    signal(rig.speed, "body_vy_neg", 0);
                    signal(rig.speed, "body_vy_pos", 6);
                    signal(rig.speed, "body_vz_neg", 9);
                    signal(rig.speed, "body_vx_pos", 12);
                }).flies(3.0, 2.0, 4.0).points(0.0)
                .then("stop", 100, rig -> {
                    signal(rig.speed, "body_vy_pos", 0);
                    signal(rig.speed, "body_vz_neg", 0);
                    signal(rig.speed, "body_vx_pos", 0);
                }).flies(0.0, 0.0, 0.0).leans(1.0)
                .then("fast", 160, rig -> {
                    rig.hold(20.0);
                    rig.limit(12.0);
                    signal(rig.speed, "body_vz_neg", 15);
                }).height(20.0, 0.3).flies(12.0, 0.0, 0.0).points(0.0)
                .then("let go along the way", 40, rig -> {
                    signal(rig.speed, "body_vz_neg", 0);
                    signal(rig.speed, "disable_vz", 15);
                }).height(20.0, 0.3).is("right", () -> program.goes().x, 0.0, 0.3).is("still forwards", () -> program.goes().z, 10.5, 1.0).leans(4.5)
                .then("and it levels", 60, rig -> {
                }).height(20.0, 0.3).is("right", () -> program.goes().x, 0.0, 0.3).is("still forwards", () -> program.goes().z, 7.5, 2.0).leans(1.0)
                .then("and not any more", 160, rig -> signal(rig.speed, "disable_vz", 0)).height(20.0, 0.3).flies(0.0, 0.0, 0.0).leans(1.0)
                .then("right, and let go across", 120, rig -> signal(rig.speed, "body_vx_pos", 15)).flies(0.0, 0.0, 12.0)
                .then("let go across", 40, rig -> {
                    signal(rig.speed, "body_vx_pos", 0);
                    signal(rig.speed, "disable_vx", 15);
                }).height(20.0, 0.3).is("forwards", () -> program.goes().z, 0.0, 0.3).is("still to the right", () -> program.goes().x, 10.5, 1.0).leans(4.5)
                .then("nothing up or down", 160, rig -> {
                    signal(rig.speed, "disable_vx", 0);
                    signal(rig.speed, "disable_vy", 15);
                }).height(20.0, 0.3).flies(0.0, 0.0, 0.0).leans(1.0);
        program.fly(helper);
    }

    static void turningRegulator(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("turning", 71, 256);
        final double[] before = new double[2];
        program.then("up", 200, rig -> {
                    rig.hold(30.0);
                    signal(rig.speed, "master_switch", 15);
                }).height(30.0, 0.3).leans(1.0).turns(0.0)
                .then("to the left", 100, rig -> signal(rig.turning, "body_wy_pos", 15)).height(30.0, 0.006).turns(0.2).leans(3.0)
                .then("a little", 60, rig -> signal(rig.turning, "body_wy_pos", 5)).turns(0.2 / 3.0).leans(3.0)
                .then("to the right", 100, rig -> {
                    signal(rig.turning, "body_wy_pos", 0);
                    signal(rig.turning, "body_wy_neg", 15);
                }).turns(-0.2).leans(3.0)
                .then("stop", 60, rig -> signal(rig.turning, "body_wy_neg", 0)).turns(0.0).leans(3.0).height(30.0, 0.3)
                .then("nose down", 20, rig -> signal(rig.turning, "body_wx_neg", 15)).is("about x", () -> program.rate().x, -0.2, 0.04)
                .then("nose up", 40, rig -> {
                    signal(rig.turning, "body_wx_neg", 0);
                    signal(rig.turning, "body_wx_pos", 15);
                }).is("about x", () -> program.rate().x, 0.2, 0.04)
                .then("nose down again", 20, rig -> {
                    signal(rig.turning, "body_wx_pos", 0);
                    signal(rig.turning, "body_wx_neg", 15);
                }).is("about x", () -> program.rate().x, -0.2, 0.04)
                .then("still", 40, rig -> signal(rig.turning, "body_wx_neg", 0)).is("about x", () -> program.rate().x, 0.0, 0.02).leans(4.0)
                .then("over to the left", 20, rig -> signal(rig.turning, "body_wz_pos", 15)).is("about z", () -> program.rate().z, 0.2, 0.04)
                .then("over to the right", 40, rig -> {
                    signal(rig.turning, "body_wz_pos", 0);
                    signal(rig.turning, "body_wz_neg", 15);
                }).is("about z", () -> program.rate().z, -0.2, 0.04)
                .then("over to the left again", 20, rig -> {
                    signal(rig.turning, "body_wz_neg", 0);
                    signal(rig.turning, "body_wz_pos", 15);
                }).is("about z", () -> program.rate().z, 0.2, 0.04)
                .then("still again", 40, rig -> signal(rig.turning, "body_wz_pos", 0)).is("about z", () -> program.rate().z, 0.0, 0.02).leans(6.0)
                .then("hit", 80, rig -> program.blow(0.0, 1.0, 0.0)).turns(0.0)
                .then("hit, and let go about the mast", 20, rig -> {
                    signal(rig.turning, "disable_wy", 15);
                    program.blow(0.0, 0.5, 0.0);
                }).is("turns", () -> program.rate().y, 0.35, 0.1)
                .then("and not any more", 80, rig -> signal(rig.turning, "disable_wy", 0)).turns(0.0).height(30.0, 0.5);
        program.fly(helper);
    }
}
