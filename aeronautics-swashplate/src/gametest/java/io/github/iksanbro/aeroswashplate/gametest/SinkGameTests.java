package io.github.iksanbro.aeroswashplate.gametest;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import io.github.iksanbro.aeroswashplate.AeroConfig;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Crafts of every kind high up in the air, with their rotors turning and no signal on their rings: none hangs there. They drop,
 * and then come down as fast as their weight and their rotors make them, level all the way.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SinkGameTests {
    private static final String FIELD = "field";
    private static final double HIGH = 200.0;

    /**
     * The setting of the server as it was before {@link #theSettingMakesItFallOrFloat}
     */
    private static double setting = 1.0;

    private SinkGameTests() {
    }

    /**
     * @param slowest how fast it comes down at least [m/s]
     * @param fastest and at most
     */
    private static void comesDown(final GameTestHelper helper, final String name, final int id, final double slowest, final double fastest,
                                  final Consumer<FlightGameTests.Plan> kind) {
        final FlightGameTests.Plan plan = new FlightGameTests.Plan(name, id);
        kind.accept(plan);
        plan.add(FlightGameTests.leg("spin up", 104).thrust(0).rpm(256).touching(),
                FlightGameTests.leg("drops", 20).thrust(0).first(flight -> flight.shift(0.0, HIGH, 0.0)),
                FlightGameTests.leg("comes down", 80).thrust(0), FlightGameTests.leg("and on", 10).thrust(0));
        FlightGameTests.fly(helper, plan, flight -> {
            check(helper, name + ", mass " + String.format(Locale.ROOT, "%.1f", flight.heli.mass()), flight.flown.get(1).climb, flight.flown.get(2).climb, flight.flown.get(3).climb,
                    flight.flown.stream().skip(1).mapToDouble(leg -> leg.most).max().orElseThrow(), slowest, fastest, 2.0);
            FlightGameTests.whole(flight);
        });
    }

    private static void comesDown(final GameTestHelper helper, final String name, final int rpm, final double slowest, final double fastest, final double leans, final Supplier<Drone> build) {
        FlightGameTests.open(helper);
        final Drone drone = build.get();
        final KeptChunks chunks = new KeptChunks(helper.getLevel());
        final double[] speeds = new double[3];
        final double[] lean = new double[1];
        final boolean[] falls = new boolean[1];
        helper.onEachTick(() -> {
            if (falls[0]) {
                chunks.follow(drone.craft.logicalPose().position());
                lean[0] = Math.max(lean[0], drone.lean());
            }
        });
        helper.startSequence().thenExecuteAfter(3, drone::assemble).thenExecuteAfter(6, () -> {
            drone.find();
            drone.heads.forEach(head -> drone.motor(head, rpm));
        }).thenExecuteAfter(104, () -> {
            AngleHoldGameTests.shift(drone.level, drone.craft, drone.heads.stream().map(drone::mount).toList(), new Vector3d(0.0, HIGH, 0.0));
            falls[0] = true;
        }).thenExecuteAfter(20, () -> speeds[0] = climbs(drone)).thenExecuteAfter(80, () -> speeds[1] = climbs(drone)).thenExecuteAfter(10, () -> {
            speeds[2] = climbs(drone);
            falls[0] = false;
            chunks.release();
            check(helper, name + ", mass " + String.format(Locale.ROOT, "%.1f", drone.craft.getMassTracker().getMass()), speeds[0], speeds[1], speeds[2], lean[0], slowest, fastest, leans);
            drone.remove();
        }).thenSucceed();
    }

    private static double climbs(final Drone drone) {
        return RigidBodyHandle.of(drone.craft).getLinearVelocity(new Vector3d()).y;
    }

    private static void check(final GameTestHelper helper, final String name, final double first, final double before, final double last, final double lean,
                              final double slowest, final double fastest, final double leans) {
        final String what = String.format(Locale.ROOT, "%s: %.2f m/s after a second, %.2f after five, %.2f half a second later, leans at most %.2f°", name, first, before, last, lean);
        AeroSwashplate.LOGGER.info("[gametest] sinks | {}", what);
        helper.assertTrue(first < -4.0, "it should drop at once, " + what);
        helper.assertTrue(last < -slowest && last > -fastest, "it should come down with " + slowest + " to " + fastest + " m/s, " + what);
        helper.assertTrue(Math.abs(last - before) < 0.6, "it should have found its speed, " + what);
        helper.assertTrue(lean < leans, "it should stay level, " + what);
    }

    /**
     * An open deck with the rotors right above it, and about as much on it as a flight computer with all that belongs to it.
     */
    @GameTest(template = FIELD, batch = "sink_raft", timeoutTicks = 1200)
    public static void aRaftComesDown(final GameTestHelper helper) {
        comesDown(helper, "raft", 25, 8.5, 11.5, plan -> {
            plan.raft = true;
            plan.cargo = heli -> {
                for (final int[] at : new int[][]{{0, 1, 1}, {0, 2, 1}, {-1, 1, 1}, {-1, 2, 1}, {0, 1, -1}, {0, 2, -1}, {0, 1, -2}, {1, 1, 1}, {-1, 1, -1}, {-2, 1, 0}, {-2, 1, -1}}) {
                    heli.put(at[0], at[1], at[2], Blocks.SPRUCE_PLANKS.defaultBlockState());
                }
            };
        });
    }

    @GameTest(template = FIELD, batch = "sink_raft_hand", timeoutTicks = 1200)
    public static void aRaftFlownByHandComesDown(final GameTestHelper helper) {
        comesDown(helper, "raft by hand", 26, 8.0, 11.0, plan -> {
            plan.raft = true;
            plan.hold = 0;
        });
    }

    @GameTest(template = FIELD, batch = "sink_cabin", timeoutTicks = 1200)
    public static void aCabinFlownByHandComesDown(final GameTestHelper helper) {
        comesDown(helper, "cabin by hand", 27, 13.0, 16.5, plan -> plan.hold = 0);
    }

    @GameTest(template = FIELD, batch = "sink_long", timeoutTicks = 1200)
    public static void longBladesComeDown(final GameTestHelper helper) {
        comesDown(helper, "long blades", 28, 11.0, 14.0, plan -> plan.blades = 8);
    }

    @GameTest(template = FIELD, batch = "sink_short", timeoutTicks = 1200)
    public static void shortBladesComeDown(final GameTestHelper helper) {
        comesDown(helper, "short blades", 29, 17.0, 21.5, plan -> plan.blades = 2);
    }

    @GameTest(template = FIELD, batch = "sink_heavy", timeoutTicks = 1200)
    public static void aHeavyCraftComesDown(final GameTestHelper helper) {
        comesDown(helper, "heavy", 30, 24.0, 31.0, plan -> {
            plan.blades = 8;
            plan.deck = true;
        });
    }

    @GameTest(template = FIELD, batch = "sink_drone", timeoutTicks = 1200)
    public static void aDroneComesDown(final GameTestHelper helper) {
        comesDown(helper, "drone", 256, 7.5, 10.0, 2.0, () -> Drone.quadcopter(helper, FlightGameTests.PAD, false));
    }

    @GameTest(template = FIELD, batch = "sink_drone_slow", timeoutTicks = 1200)
    public static void aDroneWithSlowRotorsComesDown(final GameTestHelper helper) {
        comesDown(helper, "drone at 128 rpm", 128, 8.0, 11.0, 2.0, () -> Drone.quadcopter(helper, FlightGameTests.PAD, true));
    }

    /**
     * Its rotor does not sit right above its weight, and nobody holds its nose: it swings round and leans a little on the way.
     */
    @GameTest(template = FIELD, batch = "sink_tail", timeoutTicks = 1200)
    public static void aCraftWithATailRotorComesDown(final GameTestHelper helper) {
        comesDown(helper, "tail rotor", 256, 13.0, 16.5, 6.0, () -> Drone.helicopter(helper, FlightGameTests.PAD, true));
    }

    /**
     * The air gets thinner with the height, and holds a craft the less.
     *
     * @return how fast something that sinks steadily at a height would sink in the air of the lowlands [m/s]
     */
    private static double low(final GameTestHelper helper, final double speed, final double height) {
        return speed * Math.sqrt(DimensionPhysicsData.getAirPressure(helper.getLevel(), new Vector3d(0.0, height, 0.0)));
    }

    /**
     * Thrown up and down, turned over and without its motor for a while: the air never throws it back harder than it came, and it
     * finds its speed again, in one piece.
     */
    @GameTest(template = FIELD, batch = "sink_tossed", timeoutTicks = 3000)
    public static void aTossedRaftComesDown(final GameTestHelper helper) {
        final FlightGameTests.Plan plan = new FlightGameTests.Plan("tossed raft", 31);
        plan.raft = true;
        plan.add(FlightGameTests.leg("spin up", 104).thrust(0).rpm(256).touching(),
                FlightGameTests.leg("comes down", 80).thrust(0).first(flight -> flight.shift(0.0, HIGH, 0.0)),
                FlightGameTests.leg("thrown up", 100).thrust(0).first(flight -> flight.toss(50.0)),
                FlightGameTests.leg("thrown down", 100).thrust(0).first(flight -> flight.toss(-50.0)),
                FlightGameTests.leg("turned", 100).thrust(0).first(flight -> {
                    flight.shift(0.0, 100.0, 0.0);
                    flight.blow(1.0, 0.5, -1.0);
                }),
                FlightGameTests.leg("motor off", 60).thrust(0).rpm(0).first(flight -> flight.shift(0.0, 100.0, 0.0)),
                FlightGameTests.leg("motor on", 100).thrust(0).rpm(256),
                FlightGameTests.leg("caught", 120).first(flight -> flight.shift(0.0, 50.0, 0.0)), FlightGameTests.leg("hover again", 80));
        FlightGameTests.fly(helper, plan, flight -> {
            FlightGameTests.whole(flight);
            final double ground = flight.heli.ground.getY();
            final double speed = low(helper, flight.flown.get(1).climb, ground + flight.flown.get(1).height);
            for (final FlightGameTests.Flown leg : flight.flown.subList(1, flight.flown.size())) {
                AeroSwashplate.LOGGER.info("[gametest] tossed | {} m/s low down | {}", String.format(Locale.ROOT, "%.2f", low(helper, leg.climb, ground + leg.height)), leg);
            }
            for (final int leg : new int[]{2, 3, 4, 6}) {
                final FlightGameTests.Flown flown = flight.flown.get(leg);
                helper.assertTrue(Math.abs(low(helper, flown.climb, ground + flown.height) - speed) < 0.5, "it should come down as before, " + flown + ". All: " + flight);
            }
        });
    }

    @GameTest(template = FIELD, batch = "sink_tossed_drone", timeoutTicks = 2000)
    public static void aTossedDroneComesDown(final GameTestHelper helper) {
        FlightGameTests.open(helper);
        final Drone drone = Drone.quadcopter(helper, FlightGameTests.PAD, false);
        final KeptChunks chunks = new KeptChunks(helper.getLevel());
        final double[] all = new double[4];
        final boolean[] falls = new boolean[1];
        helper.onEachTick(() -> {
            if (falls[0]) {
                chunks.follow(drone.craft.logicalPose().position());
                all[3] = Math.max(all[3], drone.lean());
            }
        });
        helper.startSequence().thenExecuteAfter(3, drone::assemble).thenExecuteAfter(6, () -> {
            drone.find();
            drone.heads.forEach(head -> drone.motor(head, 256));
        }).thenExecuteAfter(104, () -> {
            AngleHoldGameTests.shift(drone.level, drone.craft, drone.heads.stream().map(drone::mount).toList(), new Vector3d(0.0, HIGH, 0.0));
            falls[0] = true;
        }).thenExecuteAfter(80, () -> {
            all[0] = low(helper, climbs(drone), drone.craft.logicalPose().position().y());
            drone.toss(50.0);
        }).thenExecuteAfter(100, () -> {
            all[1] = low(helper, climbs(drone), drone.craft.logicalPose().position().y());
            drone.toss(-50.0);
        }).thenExecuteAfter(100, () -> {
            all[2] = low(helper, climbs(drone), drone.craft.logicalPose().position().y());
            falls[0] = false;
            chunks.release();
            final String what = String.format(Locale.ROOT, "tossed drone: %.2f m/s, %.2f after it was thrown up, %.2f after it was thrown down, leant at most %.2f°", all[0], all[1], all[2], all[3]);
            AeroSwashplate.LOGGER.info("[gametest] tossed | {}", what);
            helper.assertTrue(Math.abs(all[1] - all[0]) < 0.5 && Math.abs(all[2] - all[0]) < 0.5 && all[3] < 5.0, "it should come down as before, " + what);
            drone.remove();
        }).thenSucceed();
    }

    @BeforeBatch(batch = "sink_setting")
    public static void keepSetting(final ServerLevel level) {
        setting = AeroConfig.WINDMILL.get();
    }

    @AfterBatch(batch = "sink_setting")
    public static void setBack(final ServerLevel level) {
        AeroConfig.WINDMILL.set(setting);
    }

    /**
     * How hard the air pushes is a setting of the server: with none of it a craft falls like a stone, with four times as much it comes
     * down half as fast.
     */
    @GameTest(template = FIELD, batch = "sink_setting", timeoutTicks = 1500)
    public static void theSettingMakesItFallOrFloat(final GameTestHelper helper) {
        final FlightGameTests.Plan plan = new FlightGameTests.Plan("setting", 32);
        plan.raft = true;
        plan.add(FlightGameTests.leg("spin up", 104).thrust(0).rpm(256).touching(),
                FlightGameTests.leg("as it comes", 100).thrust(0).first(flight -> {
                    AeroConfig.WINDMILL.set(1.0);
                    flight.shift(0.0, HIGH, 0.0);
                }),
                FlightGameTests.leg("four times as much", 100).thrust(0).first(flight -> AeroConfig.WINDMILL.set(4.0)),
                FlightGameTests.leg("none", 80).thrust(0).first(flight -> {
                    AeroConfig.WINDMILL.set(0.0);
                    flight.shift(0.0, 80.0, 0.0);
                }));
        FlightGameTests.fly(helper, plan, flight -> {
            final double normal = flight.flown.get(1).climb;
            final double four = flight.flown.get(2).climb;
            final double none = flight.flown.get(3).climb;
            final String what = String.format(Locale.ROOT, "setting: %.2f m/s, %.2f with 4, %.2f four seconds after it was set to 0", normal, four, none);
            AeroSwashplate.LOGGER.info("[gametest] sinks | {}", what);
            helper.assertTrue(Math.abs(four / normal - 0.5) < 0.05, "four times as much should halve its speed, " + what);
            helper.assertTrue(none < four - 25.0, "it should fall like a stone without it, " + what);
        });
    }
}
