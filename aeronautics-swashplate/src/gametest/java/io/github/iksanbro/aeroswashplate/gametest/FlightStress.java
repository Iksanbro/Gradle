package io.github.iksanbro.aeroswashplate.gametest;

import ace.flight.navigation.NavigationProfileDraft.EndBehavior;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import java.util.List;
import java.util.Random;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import static io.github.iksanbro.aeroswashplate.gametest.AutopilotFlights.to;
import static io.github.iksanbro.aeroswashplate.gametest.FlightOrders.signal;
import static io.github.iksanbro.aeroswashplate.gametest.TerminalFunctions.facing;

/**
 * Hard times for crafts that a computer of the mod Create: Flight Control flies, see {@link FlightFunctionGameTests}. Only touched if that mod is
 * there.
 */
final class FlightStress {
    private FlightStress() {
    }

    /**
     * On the way the motor stops for a second, and for two, and turns at another speed all the time.
     */
    static void motorOnARoute(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("motor", 86, 256);
        program.then("up", 360, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, to(0, 60, 0))).stays(0.0, 60.0, 0.0, 0.2).leans(1.0)
                .then("off for a second", 500, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, to(50, 60, 0)))
                .always(rig -> program.heli().motor(between(program, 100, 120) ? 0 : 256))
                .never("too low", () -> 60.0 - program.high(), 15.0).never("too high", () -> program.high() - 60.0, 1.0).never("leans", program::lean, 45.0)
                .stays(50.0, 60.0, 0.0, 0.2).leans(1.0).points(0.0)
                .then("off for two seconds", 600, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, to(50, 60, 50)))
                .always(rig -> program.heli().motor(between(program, 100, 140) ? 0 : 256))
                .never("too low", () -> 60.0 - program.high(), 40.0).never("too high", () -> program.high() - 60.0, 1.0).never("leans", program::lean, 60.0)
                .stays(50.0, 60.0, 50.0, 0.2).leans(1.0).points(0.0)
                .then("fast and slow", 700, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, to(0, 60, 50), to(0, 60, 0)))
                .always(rig -> program.heli().motor(new int[]{256, 96, 192, 64, 224, 48, 256}[program.trip.flight.inLeg / 40 % 7]))
                .never("too low", () -> 60.0 - program.high(), 1.5).never("too high", () -> program.high() - 60.0, 1.5).never("leans", program::lean, 35.0)
                .stays(0.0, 60.0, 0.0, 0.2).leans(1.5).points(0.0);
        program.fly(helper);
    }

    private static boolean between(final FlightProgram program, final int from, final int to) {
        return program.trip.flight.inLeg >= from && program.trip.flight.inLeg < to;
    }

    /**
     * The motor hardly turns. The blades need a lot of pitch then, and the disks lean as far as the craft: its weight is not under its mast, and it hangs
     * from that, as any helicopter does. That is four degrees.
     */
    static void slowRotors(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("slow", 87, 16);
        program.then("up", 400, rig -> {
                    rig.hold(15.0);
                    rig.level(true, true);
                }).height(15.0, 0.2).leans(4.5).points(0.0)
                .then("forwards", 300, rig -> rig.go(10, 0, 0)).is("forwards", () -> program.goes().z, 10.0 / 3.0, 0.4).height(15.0, 0.3).points(0.0)
                .then("stop", 300, rig -> rig.go(0, 0, 0)).flies(0.0, 0.0, 0.0).height(15.0, 0.2).leans(4.5)
                .then("a hit", 300, rig -> program.blow(0.3, 0.0, -0.3)).flies(0.0, 0.0, 0.0).height(15.0, 0.2).leans(4.5).points(0.0)
                .then("a route", 900, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, to(20, 20, 0), to(20, 15, 20)))
                .never("sinks", () -> 15.0 - program.high(), 0.5).stays(20.0, 15.0, 20.0, 0.3).leans(4.5).points(0.0);
        program.fly(helper);
    }

    /**
     * The closer a craft comes to the speed of its blades, the less they lift. It keeps its height all the same, and flies no faster than they bear.
     */
    static void fastOnSlowRotors(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("fast on slow rotors", 99, 64);
        final DoubleSupplier speed = () -> Math.hypot(program.goes().x, program.goes().z);
        final DoubleSupplier beside = () -> Math.abs(program.high() - 20.0);
        program.then("up", 300, rig -> {
                    rig.limit(20.0);
                    rig.hold(20.0);
                    rig.level(true, true);
                }).height(20.0, 0.2)
                .then("as fast as it can", 300, rig -> rig.go(15, 0, 0)).is("forwards", speed, 13.0, 2.0).never("off its height", beside, 1.0).points(0.0)
                .then("stop", 240, rig -> rig.go(0, 0, 0)).flies(0.0, 0.0, 0.0).never("off its height", beside, 1.0)
                .then("back", 700, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, to(0, 20, 0))).never("flies", speed, 15.0).never("off its height", beside, 1.0).stays(0.0, 20.0, 0.0, 0.3).leans(2.5).points(0.0);
        program.fly(helper);
    }

    /**
     * Something hits the craft every two seconds of its way.
     */
    static void hitsOnARoute(final GameTestHelper helper) {
        final Random random = new Random(20261227L);
        final FlightProgram program = new FlightProgram("hits", 88, 256);
        program.then("up", 240, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, to(0, 25, 0))).stays(0.0, 25.0, 0.0, 0.2)
                .then("under way", 700, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, to(40, 25, 0), to(40, 30, 40)))
                .always(rig -> {
                    if (program.trip.flight.inLeg % 40 == 20 && program.trip.flight.inLeg < 500) {
                        program.blow(wide(random, 1.5), wide(random, 0.5), wide(random, 1.5));
                    }
                }).never("leans", program::lean, 60.0).stays(40.0, 30.0, 40.0, 0.2).leans(1.0).points(0.0)
                .then("standing", 500, rig -> {
                }).always(rig -> {
                    if (program.trip.flight.inLeg % 60 == 0 && program.trip.flight.inLeg < 300) {
                        program.blow(wide(random, 3.0), wide(random, 1.0), wide(random, 3.0));
                    }
                }).stays(40.0, 30.0, 40.0, 0.2).leans(1.0).points(0.0);
        program.fly(helper);
    }

    private static double wide(final Random random, final double most) {
        return most * (2.0 * random.nextDouble() - 1.0);
    }

    /**
     * A craft gets another heading, first as fast as the regulator has it turn when it is placed, then ten times as fast: it turns no faster than its
     * rotors can stop it, and no further.
     */
    static void headings(final GameTestHelper helper) {
        turnRound(new FlightProgram("headings", 101, 256), 8.0, 0.5).fly(helper);
    }

    /**
     * The same with a beam through the deck, eight blocks longer at each end, and iron at both of them: the rotors hardly get that to turn, or to stop.
     */
    static void headingsOfALongCraft(final GameTestHelper helper) {
        turnRound(new FlightProgram("headings of a long craft", 102, 256).with(heli -> {
            // (the front indicator is in between)
            for (int z = 3; z <= 10; z++) {
                final BlockState beam = (z > 8 ? Blocks.IRON_BLOCK : Blocks.SPRUCE_PLANKS).defaultBlockState();
                heli.put(0, 0, z, beam);
                heli.put(0, 0, -2 - z, beam);
            }
            HardStressGameTests.glue(heli.level, heli.at(0, 0, -12), heli.at(0, 0, 10));
        }), 25.0, 0.5).fly(helper);
    }

    static void headingsOfADrone(final GameTestHelper helper) {
        turnRound(new DroneProgram("headings of a tilting drone", 128, test -> Drone.quadcopter(test, FlightGameTests.PAD, true)), 12.0, 0.5).fly(helper);
    }

    /**
     * Without tilt rings only the drag of its rotors turns a quadcopter, and that is hardly anything: it takes its time, but does not turn past its heading.
     */
    static void headingOfAPlainDrone(final GameTestHelper helper) {
        final FlightOrders program = new DroneProgram("heading of a plain drone", 128, test -> Drone.quadcopter(test, FlightGameTests.PAD, false));
        program.then("up", 320, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, facing(0, 20, 0, 0.0))).stays(0.0, 20.0, 0.0, 0.3).points(0.0);
        turn(program, "to the north-east", 900, 0.0, 45.0, 40.0, 0.2, 0.5);
        program.fly(helper);
    }

    static void headingsWithATailRotor(final GameTestHelper helper) {
        // (what pushes its tail round pushes the whole craft to a side, and it has to lean before it can go against that)
        turnRound(new DroneProgram("headings with a tail rotor", 128, test -> Drone.helicopter(test, FlightGameTests.PAD, true)), 12.0, 2.5).fly(helper);
    }

    /**
     * @param soon it can turn almost round in that time [s]
     * @param off  how far off its place it may come when it turns as fast as it can [m]
     */
    private static FlightOrders turnRound(final FlightOrders program, final double soon, final double off) {
        final int ticks = (int) (20.0 * soon) + 100;
        program.then("up", 320, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, facing(0, 20, 0, 0.0))).stays(0.0, 20.0, 0.0, 0.3).points(0.0);
        turn(program, "to the east", 260, 0.0, 90.0, 11.0, 0.2, 0.5);
        turn(program, "fast to the west", ticks, 90.0, -80.0, soon, 2.0, off);
        turn(program, "and back", ticks, -80.0, 0.0, 0.75 * soon, 2.0, off);
        turn(program, "a little", ticks, 0.0, -15.0, 0.5 * soon, 2.0, off);
        return program;
    }

    /**
     * @param rate how fast the regulator lets it turn [rad/s]
     */
    private static void turn(final FlightOrders program, final String name, final int ticks, final double from, final double to, final double soon, final double rate,
                             final double off) {
        program.then(name, ticks, rig -> {
            rig.limitTurning(rate);
            program.route(EndBehavior.HOLD_LAST_TARGET, facing(0, 20, 0, to));
        }).turnsTo(from, to, soon, 1.05 * rate).never("off its place on the way", () -> program.off(0.0, 20.0, 0.0), off).stays(0.0, 20.0, 0.0, 0.3);
    }

    /**
     * Somebody takes the craft to pieces while it flies.
     */
    static void brokenParts(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("broken parts", 89, 256).pushed();
        final BlockPos[] head = new BlockPos[1];
        program.then("up", 240, rig -> {
                    rig.hold(40.0);
                    rig.level(true, true);
                }).height(40.0, 0.2).leans(1.0)
                .then("nobody has the head", 12, rig -> {
                    head[0] = program.heli().tiltRing.headRing().getBlockPos();
                    rig.computer.removeThrusterAt(head[0]);
                    program.heli().tiltRing.headRing().linkToComputer(null);
                }).is("falls", () -> -program.goes().y, 6.0, 2.0)
                .then("linked again", 240, rig -> rig.link(head[0])).height(40.0, 0.2).leans(1.0).flies(0.0, 0.0, 0.0)
                .then("a blade loses a sail", 240, rig -> breakSail(program.heli(), 0)).height(40.0, 0.5).leans(5.0).flies(0.0, 0.0, 0.0)
                .then("and another one", 240, rig -> breakSail(program.heli(), 1)).height(40.0, 0.5).leans(5.0).flies(0.0, 0.0, 0.0)
                .then("flies like that", 300, rig -> program.route(EndBehavior.HOLD_LAST_TARGET, to(20, 40, 0))).stays(20.0, 40.0, 0.0, 0.5).leans(5.0)
                .then("no attitude stabilizer", 200, rig -> {
                    rig.terminal.setDefaultEnabled(rig.terminal.getConfigRevision(), false);
                    program.heli().level.destroyBlock(rig.attitude.getBlockPos(), false);
                }).height(40.0, 0.5).leans(5.0).flies(0.0, 0.0, 0.0)
                .then("no speed regulator", 100, rig -> {
                    rig.level(false, false);
                    program.heli().level.destroyBlock(rig.speed.getBlockPos(), false);
                }).height(40.0, 1.0);
        program.fly(helper);
    }

    private static List<BlockPos> blocks(final Helicopter heli, final ServerSubLevel body) {
        final BoundingBox3ic box = body.getPlot().getBoundingBox();
        return BlockPos.betweenClosedStream(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()).filter(pos -> !heli.level.getBlockState(pos).isAir())
                .map(BlockPos::immutable).toList();
    }

    /**
     * Takes the last sail off a blade.
     */
    private static void breakSail(final Helicopter heli, final int number) {
        final RotorMountBlockEntity mount = heli.mounts.get(number % heli.mounts.size());
        final BladeHinge hinge = mount.getHub().getHinges().get(number);
        final ServerSubLevel blade = (ServerSubLevel) SubLevelContainer.getContainer(heli.level).getSubLevel(hinge.blade());
        final Vector3d hub = new Vector3d(JOMLConversion.atCenterOf(mount.getHub().getBlockPos()));
        ((ServerSubLevel) SubLevelContainer.getContainer(heli.level).getSubLevel(mount.getSubLevelID())).logicalPose().transformPosition(hub);
        BlockPos last = null;
        double furthest = 0.0;
        for (final BlockPos pos : blocks(heli, blade)) {
            final double far = blade.logicalPose().transformPosition(JOMLConversion.atCenterOf(pos)).distance(hub);
            if (far > furthest) {
                furthest = far;
                last = pos;
            }
        }
        heli.helper.assertTrue(last != null, "the blade should have blocks");
        heli.level.destroyBlock(last, false);
    }

    /**
     * @return how high the middle of its underside is
     */
    private static double underside(final Helicopter heli) {
        final BoundingBox3ic box = heli.craft.getPlot().getBoundingBox();
        return heli.craft.logicalPose().transformPosition(new Vector3d(0.5 * (box.minX() + box.maxX() + 1), box.minY(), 0.5 * (box.minZ() + box.maxZ() + 1))).y;
    }

    /**
     * It is to go lower than it can: it touches down gently, stands there, does not creep and does not lean, and takes off again. And something
     * carries half of the craft that no computer knows of: levitite.
     */
    static void landings(final GameTestHelper helper, final String name, final int id, final boolean levitite) {
        final FlightProgram program = new FlightProgram(name, id, 256).pushed();
        if (levitite) {
            final BlockState floats = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("aeronautics", "levitite")).defaultBlockState();
            program.with(heli -> {
                heli.put(1, 1, 0, floats);
                heli.put(-1, 1, 0, floats);
            });
        }
        final DoubleSupplier moves = () -> program.goes().length();
        final RotorBlockEntity.ControlSample sample = new RotorBlockEntity.ControlSample();
        final DoubleSupplier lifts = () -> program.heli().mounts.stream().mapToDouble(mount -> mount.sampleControl(sample) ? sample.thrust : 0.0).sum() / (11.0 * program.heli().mass());
        final DoubleSupplier hits = () -> underside(program.heli()) < program.ground().getY() - 0.9 ? Math.max(0.0, -program.goes().y) : 0.0;
        program.then("up", 300, rig -> program.route(EndBehavior.HOVER, to(0, 10, 0))).stays(0.0, 10.0, 0.0, 0.05).leans(1.0).points(0.0)
                .then("stays up", 200, rig -> {
                }).never("moves", moves, 0.05).stays(0.0, 10.0, 0.0, 0.05).is("lifts", lifts, levitite ? 0.5 : 1.0, 0.1)
                .then("down", 300, rig -> program.route(EndBehavior.HOVER, to(6, -1, -8))).never("hits the ground", hits, 0.8).flies(0.0, 0.0, 0.0).leans(0.3)
                .then("stands", 300, rig -> {
                }).never("moves", moves, 0.02).never("leans", program::lean, 0.3).never("lifts", lifts, 0.5)
                .then("up again", 300, rig -> program.route(EndBehavior.HOVER, to(6, 8, -8))).stays(6.0, 8.0, -8.0, 0.05).leans(1.0).points(0.0)
                .then("down on its stabilizer", 300, rig -> {
                    rig.terminal.setDefaultEnabled(rig.terminal.getConfigRevision(), false);
                    rig.level(true, true);
                    rig.hold(-3.0);
                }).never("hits the ground", hits, 0.8).flies(0.0, 0.0, 0.0).leans(0.3)
                .then("stands there", 200, rig -> {
                }).never("moves", moves, 0.02).never("leans", program::lean, 0.3).never("lifts", lifts, 0.5)
                .then("up on its stabilizer", 300, rig -> rig.hold(8.0)).height(8.0, 0.1).leans(1.0).flies(0.0, 0.0, 0.0)
                .then("down on its regulator", 300, rig -> {
                    rig.hold(Double.NaN);
                    rig.go(0, -8, 0);
                }).never("hits the ground", hits, 0.8).flies(0.0, 0.0, 0.0).leans(0.3)
                .then("stands again", 200, rig -> {
                }).never("moves", moves, 0.02).never("leans", program::lean, 0.3).never("lifts", lifts, 0.5)
                .then("up on its regulator", 100, rig -> rig.go(0, 15, 0)).is("up", () -> program.goes().y, 5.0, 0.3).leans(1.0);
        program.fly(helper);
    }

    /**
     * As high as its rotors carry it, where there is hardly any air, and down again.
     */
    static void ceiling(final GameTestHelper helper) {
        final FlightProgram program = new FlightProgram("ceiling", 90, 256);
        program.then("up", 200, rig -> {
                    rig.hold(60.0);
                    rig.level(true, true);
                }).height(60.0, 0.2).leans(1.0)
                .then("as high as it gets", 900, rig -> {
                    program.trip.flight.shift(0.0, 220.0, 0.0);
                    rig.hold(600.0);
                }).never("too high", () -> program.ground().getY() + program.high(), 335.0).never("leans", program::lean, 30.0)
                .then("stays there", 300, rig -> {
                }).flies(0.0, 0.0, 0.0).leans(6.0).never("moves", () -> program.goes().length(), 0.3)
                .then("to the side", 300, rig -> rig.go(8, 0, 0)).never("leans", program::lean, 20.0).is("forwards", () -> program.goes().z, 8.0 / 3.0, 0.5)
                .then("down", 700, rig -> {
                    rig.go(0, 0, 0);
                    rig.hold(200.0);
                }).height(200.0, 0.3).leans(1.0).flies(0.0, 0.0, 0.0).never("too low", () -> 200.0 - program.high(), 1.0);
        program.fly(helper);
    }

    /**
     * Anything at any time, and then it is to stand still.
     */
    static void randomOrders(final GameTestHelper helper, final String name, final int id, final long seed) {
        final FlightProgram program = new FlightProgram(name, id, 256);
        randomly(program, seed, program::heli);
        program.fly(helper);
    }

    static void randomOrdersForADrone(final GameTestHelper helper, final long seed, final boolean tilting) {
        final DroneProgram program = new DroneProgram(tilting ? "random tilting drone" : "random drone", 128, test -> Drone.quadcopter(test, FlightGameTests.PAD, tilting));
        randomly(program, seed, () -> null);
        program.fly(helper);
    }

    /**
     * What a craft is told now.
     */
    private static final class Mood {
        final Random random;
        int clock;
        boolean altitude = true;
        boolean speed = true;
        boolean level = true;
        int off;

        Mood(final long seed) {
            this.random = new Random(seed);
        }

        int signal() {
            return this.random.nextInt(16);
        }
    }

    private static void randomly(final FlightOrders program, final long seed, final Supplier<Helicopter> heli) {
        final Mood mood = new Mood(seed);
        program.then("up", 240, rig -> {
                    rig.hold(30.0);
                    rig.level(true, true);
                }).height(30.0, 0.2).leans(1.0)
                .then("anything", 1600, rig -> {
                }).always(rig -> next(program, rig, mood, heli.get()))
                .never("leans", program::lean, 70.0).never("too low", () -> 3.0 - program.high(), 0.0).never("too high", program::high, 130.0)
                .then("still", 700, rig -> {
                    rig.on(true);
                    rig.terminal.setDefaultEnabled(rig.terminal.getConfigRevision(), false);
                    rig.limit(5.0);
                    rig.go(0, 0, 0);
                    signal(rig.turning, "body_wy_pos", 0);
                    signal(rig.turning, "body_wy_neg", 0);
                    rig.coast(false);
                    rig.hold(30.0);
                    rig.level(true, true);
                    if (heli.get() != null) {
                        heli.get().motor(256);
                    }
                }).height(30.0, 0.2).leans(1.0).flies(0.0, 0.0, 0.0);
    }

    private static void next(final FlightOrders program, final FlightControlRig rig, final Mood mood, final Helicopter heli) {
        if (mood.off > 0 && --mood.off == 0) {
            rig.on(true);
        }
        // nobody would let it hit the ground
        if (program.high() < 12.0 && !mood.altitude) {
            rig.hold(30.0);
            mood.altitude = true;
        }
        if (mood.clock-- > 0) {
            return;
        }
        final Random random = mood.random;
        mood.clock = 8 + random.nextInt(50);
        switch (random.nextInt(14)) {
            case 0, 1 -> rig.go(random.nextInt(31) - 15, random.nextInt(11) - 5, random.nextInt(31) - 15);
            case 2 -> rig.go(0, 0, 0);
            case 3 -> {
                signal(rig.turning, "body_wy_pos", mood.signal());
                signal(rig.turning, "body_wy_neg", mood.signal());
            }
            case 4, 5 -> {
                rig.hold(20.0 + 40.0 * random.nextDouble());
                mood.altitude = true;
            }
            case 6 -> {
                if (mood.speed) {
                    rig.hold(Double.NaN);
                    mood.altitude = false;
                }
            }
            case 7 -> {
                mood.level = random.nextBoolean() || !mood.speed;
                rig.level(mood.level, random.nextBoolean());
            }
            case 8 -> program.blow(wide(random, 1.5), wide(random, 0.7), wide(random, 1.5));
            case 9, 10 -> {
                rig.limit(2.0 + 10.0 * random.nextDouble());
                program.route(random.nextBoolean() ? EndBehavior.HOLD_LAST_TARGET : EndBehavior.HOVER, to(wide(random, 40.0), 20.0 + 40.0 * random.nextDouble(), wide(random, 40.0)),
                        to(wide(random, 40.0), 20.0 + 40.0 * random.nextDouble(), wide(random, 40.0)));
            }
            case 11 -> rig.terminal.setDefaultEnabled(rig.terminal.getConfigRevision(), false);
            case 12 -> {
                if (program.high() > 25.0) {
                    rig.on(false);
                    mood.off = 1 + random.nextInt(10);
                }
            }
            default -> {
                if (random.nextBoolean() && mood.altitude && mood.level) {
                    mood.speed = !mood.speed;
                    rig.coast(!mood.speed);
                } else if (heli != null) {
                    heli.motor(96 + 32 * random.nextInt(6));
                }
            }
        }
    }
}
