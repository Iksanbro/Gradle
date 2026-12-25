package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.redstone.link.LinkBehaviour;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintConfiguration;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountHubBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Hard stress tests: the controls of the coaxial craft (thrust ring, tilt ring, motor speed) changed again and again,
 * up to the top speed of Create, on a stand that leaves the craft free to turn only about the vertical, held at its
 * center of mass (free to tilt and turn) and in free flight. Nothing may turn the craft about its axis: the two rotors
 * turn against each other and must cancel whatever the controls do. Only a craft tossed about faster than a radian per
 * second turns a little, as a real coaxial helicopter does (see {@link #everythingAtOnceAtTopSpeed}). The craft with one
 * rotor (held against turning by a joint, as by a tail rotor) gets the same treatment for its stability.
 * <p>
 * The controls come over the air, as from a pilot's remote: frequencies on the rings, so that nothing on the craft
 * changes its mass.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HardStressGameTests {
    private static final String TALL = "tall";
    private static final String BATCH = "hard";
    private static final int SPIN_UP = 80;

    /**
     * Crafts held at a point (their center of mass at the start) without a joint: in every physics step they are kept
     * from moving and put back on it, and are free to turn every way. A joint would push on the craft at its anchor,
     * never exactly at its center of mass; without one, what turns the craft is the rotors alone (a joint gave the same
     * results).
     */
    static final java.util.Map<ServerSubLevel, Vector3d> PIVOT = new java.util.concurrent.ConcurrentHashMap<>();

    static {
        dev.ryanhcode.sable.platform.SableEventPlatform.INSTANCE.onPhysicsTick((system, timeStep) -> {
            PIVOT.keySet().removeIf(ServerSubLevel::isRemoved);
            PIVOT.forEach((craft, point) -> {
                final dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle handle = dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle.of(craft);
                if (handle != null) {
                    handle.addLinearAndAngularVelocity(handle.getLinearVelocity(new Vector3d()).negate(), new Vector3d());
                }
            });
        });
        dev.ryanhcode.sable.platform.SableEventPlatform.INSTANCE.onPostPhysicsTick((system, timeStep) -> {
            PIVOT.forEach((craft, point) -> {
                final dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle handle = dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle.of(craft);
                if (handle != null && !craft.isRemoved()) {
                    handle.addLinearAndAngularVelocity(handle.getLinearVelocity(new Vector3d()).negate(), new Vector3d());
                    handle.teleport(point, new Quaterniond(craft.logicalPose().orientation()));
                }
            });
        });
    }

    private HardStressGameTests() {
    }

    enum Hold {
        /** on a swivel bearing free to turn: only about the vertical */
        TURN,
        /** held at its center of mass: free to tilt and turn, not to move */
        GIMBAL,
        /** free flight */
        FLY
    }

    /**
     * For {@code ticks}: the thrust ring signal (0..15), the side of the tilt ring with a full signal (null: none), the
     * motor speed.
     */
    record Step(int ticks, int thrust, @Nullable Direction cyclic, int rpm, int differential) {
        Step(final int ticks, final int thrust, @Nullable final Direction cyclic, final int rpm) {
            this(ticks, thrust, cyclic, rpm, 0);
        }
    }

    static final class Result {
        int plusTurn;
        final List<String> steps = new ArrayList<>();
        /** per step: the turn during it [deg] and the rate of turning at its end [deg/s] */
        final List<double[]> turns = new ArrayList<>();
        String label = "";
        /** turn about the craft's own axis [deg] and its fastest rate [deg/s] */
        double yaw;
        double maxYaw;
        double maxYawRate;
        double maxTilt;
        double maxTiltRate;
        double rise;
        /** sum of the torques of the rotors about their axes, the largest per tick [Nm] */
        double maxTorqueSum;
        double pitchError;
        double gap;
        double offAxis;
        /** how far the rotor body is from where the air takes it, at most [blocks] */
        double frameError;
        boolean finite = true;

        String describe() {
            final StringBuilder sb = new StringBuilder(String.format(Locale.ROOT,
                    "%s: turned %.2f° (%.2f° at most, %.2f°/s at most), tilt %.1f° (rate %.2f rad/s at most), rose %.1f, "
                            + "rotor torques off by %.1f Nm at most; blades: pitch error %.2f°, gap %.3f, off the bearing %.2f°; rotor off its frame %.3f",
                    this.label, this.yaw, this.maxYaw, this.maxYawRate, this.maxTilt, this.maxTiltRate, this.rise, this.maxTorqueSum,
                    this.pitchError, this.gap, this.offAxis, this.frameError));
            for (final String step : this.steps) {
                sb.append(" | ").append(step);
            }
            if (!this.finite) {
                sb.append(" | NOT FINITE");
            }
            return sb.toString();
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // the thrust ring changed again and again

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 900)
    public static void thrustChangesAtTopSpeed(final GameTestHelper helper) {
        noTurn(helper, 1, Hold.TURN, false, List.of(
                new Step(40, 15, null, 256), new Step(10, 0, null, 256), new Step(10, 15, null, 256),
                new Step(10, 0, null, 256), new Step(10, 8, null, 256), new Step(10, 15, null, 256),
                new Step(10, 3, null, 256), new Step(10, 12, null, 256), new Step(20, 0, null, 256),
                new Step(40, 15, null, 256)));
    }

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 900)
    public static void thrustChangesAtLowSpeed(final GameTestHelper helper) {
        noTurn(helper, 2, Hold.TURN, false, List.of(
                new Step(40, 15, null, 48), new Step(10, 0, null, 48), new Step(10, 15, null, 48),
                new Step(10, 0, null, 48), new Step(10, 8, null, 48), new Step(10, 15, null, 48),
                new Step(20, 0, null, 48), new Step(40, 15, null, 48)));
    }

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 900)
    public static void reverseThrustChangesAtTopSpeed(final GameTestHelper helper) {
        // the thrust ring in its "down and up" mode: 0 is full reverse thrust, 15 full thrust
        noTurn(helper, 3, Hold.TURN, true, List.of(
                new Step(40, 15, null, 256), new Step(10, 0, null, 256), new Step(10, 15, null, 256),
                new Step(10, 0, null, 256), new Step(10, 15, null, 256), new Step(20, 7, null, 256),
                new Step(20, 15, null, 256), new Step(20, 0, null, 256), new Step(40, 15, null, 256)));
    }

    // ------------------------------------------------------------------------------------------------------------
    // the tilt ring changed again and again

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 900)
    public static void tiltChangesAtTopSpeed(final GameTestHelper helper) {
        final List<Step> steps = new ArrayList<>();
        steps.add(new Step(30, 15, null, 256));
        final Direction[] sides = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        for (int i = 0; i < 24; i++) {
            steps.add(new Step(6, 15, sides[i % 4], 256));
        }
        steps.add(new Step(40, 15, null, 256));
        noTurn(helper, 4, Hold.TURN, false, steps);
    }

    // ------------------------------------------------------------------------------------------------------------
    // the pilot turns the craft with the differential, and lets go

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 900)
    public static void differentialTurnsAndStops(final GameTestHelper helper) {
        run(helper, 20, false, Hold.TURN, false, List.of(
                new Step(30, 15, null, 128), new Step(40, 15, null, 128, 15), new Step(100, 15, null, 128),
                new Step(40, 15, null, 128, -15), new Step(100, 15, null, 128)), result -> {
            final double[] right = result.turns.get(1);
            final double[] left = result.turns.get(3);
            helper.assertTrue(Math.abs(right[0]) > 10.0 && Math.abs(left[0]) > 10.0 && Math.signum(right[0]) == -Math.signum(left[0]),
                    "the differential should turn the craft one way and the other, " + result.describe());
            helper.assertTrue(Math.abs(result.turns.get(2)[1]) < 1.0 && Math.abs(result.turns.get(4)[1]) < 1.0,
                    "without the differential the craft should stop turning, " + result.describe());
        });
    }

    /**
     * The same with reverse thrust
     */
    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 900)
    public static void differentialTurnsTheSameWayWithReverseThrust(final GameTestHelper helper) {
        run(helper, 22, false, Hold.TURN, false, List.of(
                new Step(30, 15, null, 128), new Step(40, 15, null, 128, 15), new Step(100, 15, null, 128),
                new Step(40, -15, null, 128), new Step(40, -15, null, 128, 15), new Step(100, -15, null, 128),
                new Step(40, -15, null, 128, -15)), result -> {
            final double[] up = result.turns.get(1);
            final double[] down = result.turns.get(4);
            final double[] downMinus = result.turns.get(6);
            helper.assertTrue(Math.abs(up[0]) > 10.0 && Math.abs(down[0]) > 10.0 && Math.signum(up[0]) == Math.signum(down[0])
                            && Math.signum(downMinus[0]) == -Math.signum(up[0]),
                    "each input should turn the craft its own way with thrust up and down, " + result.describe());
            // (what the goggles say)
            helper.assertTrue(result.plusTurn == Math.signum(up[0]), "\"+\" turns to " + result.plusTurn + ", " + result.describe());
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // the shaft turning the other way

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 900)
    public static void thrustChangesWithTheShaftReversed(final GameTestHelper helper) {
        noTurn(helper, 21, Hold.TURN, false, List.of(
                new Step(40, 15, null, -256), new Step(10, 0, null, -256), new Step(10, 15, null, -256),
                new Step(10, 8, null, -256), new Step(12, 15, Direction.NORTH, -256), new Step(12, 15, Direction.EAST, -256),
                new Step(20, 0, null, -256), new Step(40, 15, null, -256)));
    }

    // ------------------------------------------------------------------------------------------------------------
    // the motor speed changed

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 1000)
    public static void speedChanges(final GameTestHelper helper) {
        noTurn(helper, 5, Hold.TURN, false, List.of(
                new Step(40, 15, null, 256), new Step(40, 15, null, 0), new Step(60, 15, null, 256),
                new Step(30, 15, null, 64), new Step(30, 15, null, 256), new Step(30, 15, null, 128),
                new Step(40, 15, null, 256)));
    }

    // ------------------------------------------------------------------------------------------------------------
    // everything at once, free to tilt and turn, and flying

    /**
     * Thrust (with reverse thrust) and tilt changed every few ticks at random, the craft free to tilt and turn: it is
     * tossed about, and still does not turn about its mast. (It once turned by 24 degrees here. That was not the air on the
     * rotors but the engine, see {@link io.github.iksanbro.aeroswashplate.foundation.HullTurning}.)
     */
    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 1000)
    public static void everythingAtOnceAtTopSpeed(final GameTestHelper helper) {
        tossed(helper, 6, mixed(256, 50));
    }

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 1000)
    public static void everythingAtOnceAtMidSpeed(final GameTestHelper helper) {
        tossed(helper, 7, mixed(96, 50));
    }

    private static void tossed(final GameTestHelper helper, final int id, final List<Step> steps) {
        run(helper, id, false, Hold.GIMBAL, true, steps, result -> {
            helper.assertTrue(result.maxYaw < 1.0 && result.maxYawRate < 1.0, "the coaxial craft should hardly turn about its axis, " + result.describe());
            helper.assertTrue(result.maxTilt < 60.0, "the craft should stay upright, " + result.describe());
        });
    }

    /**
     * The same with weight on top of the upper rotor, so that the center of mass is between the two rotors.
     */
    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 1000)
    public static void everythingAtOnceCenteredAtTopSpeed(final GameTestHelper helper) {
        BALLAST.put(10, 4);
        run(helper, 10, false, Hold.GIMBAL, true, mixed(256, 50), result -> {
            helper.assertTrue(result.maxYaw < 1.0, "the coaxial craft should hardly turn about its axis, " + result.describe());
            helper.assertTrue(result.maxTilt < 60.0, "the craft should stay upright, " + result.describe());
        });
    }

    /**
     * Blocks of iron put on top of the upper rotor mount, by test
     */
    private static final java.util.Map<Integer, Integer> BALLAST = new java.util.concurrent.ConcurrentHashMap<>();

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 700)
    public static void flyingWithTheControlsChanging(final GameTestHelper helper) {
        // a short flight: the test area is 32 blocks high
        final Direction[] sides = {null, Direction.NORTH, null, Direction.EAST, null, Direction.SOUTH, null, Direction.WEST};
        final List<Step> steps = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            steps.add(new Step(6, i % 3 == 2 ? 10 : 15, sides[i], 96));
        }
        noTurn(helper, 8, Hold.FLY, false, steps);
    }

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 1000)
    public static void oneRotorEverythingAtOnce(final GameTestHelper helper) {
        run(helper, 9, true, Hold.GIMBAL, true, mixed(256, 50), result -> {
            // lighter to tilt than the coaxial craft, and tossed about by the same controls
            helper.assertTrue(result.maxTilt < 85.0, "the craft should not turn over, " + result.describe());
        });
    }

    /**
     * A sequence of the controls that keeps changing: the thrust ring and the tilt ring every few ticks (a fixed
     * pseudo-random sequence), then level for two seconds.
     */
    private static List<Step> mixed(final int rpm, final int count) {
        final List<Step> steps = new ArrayList<>();
        final Direction[] sides = {null, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        long seed = 12345L;
        steps.add(new Step(20, 11, null, rpm));
        for (int i = 0; i < count; i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            final int thrust = (int) ((seed >>> 33) % 16);
            final Direction side = sides[(int) ((seed >>> 41) % sides.length)];
            final int ticks = 2 + (int) ((seed >>> 51) % 5);
            steps.add(new Step(ticks, thrust, side, rpm));
        }
        steps.add(new Step(40, 11, null, rpm));
        return steps;
    }

    /**
     * The coaxial craft through the steps: it must not turn about its axis.
     */
    private static void noTurn(final GameTestHelper helper, final int id, final Hold hold, final boolean both, final List<Step> steps) {
        run(helper, id, false, hold, both, steps, result -> {
            helper.assertTrue(result.maxYaw < (hold == Hold.FLY ? 2.0 : 0.5), "the coaxial craft should not turn about its axis, " + result.describe());
            helper.assertTrue(result.maxTilt < 60.0, "the craft should stay upright, " + result.describe());
        });
    }

    // ------------------------------------------------------------------------------------------------------------

    private static void run(final GameTestHelper helper, final int id, final boolean single, final Hold hold, final boolean both,
                            final List<Step> steps, final Consumer<Result> check) {
        final ServerLevel level = helper.getLevel();
        final BlockPos turntablePos = new BlockPos(4, 1, 4);
        final SwivelBearingBlockEntity turntable = LinkageGameTests.buildCoaxialCraft(helper, !single, false, false, false, null, false, single);
        // the thrust ring gets its signal over the air: planks where the redstone was, and on the other side
        final BlockPos thrustRingPos = turntablePos.above(3);
        helper.setBlock(thrustRingPos.south(), Blocks.OAK_PLANKS);
        glue(level, helper.absolutePos(thrustRingPos), helper.absolutePos(thrustRingPos.south()));
        if (BALLAST.containsKey(id)) {
            // weight on top of the upper rotor mount: the center of mass between the rotors
            final BlockPos top = turntablePos.above(8);
            for (int i = 1; i <= BALLAST.get(id); i++) {
                helper.setBlock(top.above(i), Blocks.IRON_BLOCK);
            }
            glue(level, helper.absolutePos(top), helper.absolutePos(top.above(BALLAST.get(id))));
        }
        // a frequency of its own for every test
        final ItemStack first = new ItemStack(DyeItem.byColor(DyeColor.byId(id % 16)));
        final ItemStack second = new ItemStack(DyeItem.byColor(DyeColor.byId((id * 7 + 3) % 16)));
        final UpperRingBlockEntity thrustRingBefore = helper.getBlockEntity(thrustRingPos);
        thrustRingBefore.getPlus().setFrequency(true, first);
        thrustRingBefore.getPlus().setFrequency(false, second);
        thrustRingBefore.getMinus().setFrequency(true, second);
        thrustRingBefore.getMinus().setFrequency(false, first);
        if (both) {
            thrustRingBefore.setRangeMode(UpperRingBlockEntity.RangeMode.BOTH);
        }
        final SwashplateBlockEntity tiltRingBefore = helper.getBlockEntity(turntablePos.above(2));
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            tiltRingBefore.getLink(side).setFrequency(true, first);
            tiltRingBefore.getLink(side).setFrequency(false, new ItemStack(DyeItem.byColor(DyeColor.byId((id * 7 + 4 + side.get2DDataValue()) % 16))));
        }
        // held still while the rotors spin up
        turntable.getBehaviour(ScrollValueBehaviour.TYPE).setValue(0);
        turntable.assembleNextTick = true;

        final Result result = new Result();
        result.label = String.format(Locale.ROOT, "%s, %s%s", single ? "one rotor" : "coaxial",
                switch (hold) {
                    case TURN -> "free to turn";
                    case GIMBAL -> "held at its center";
                    case FLY -> "flying";
                }, both ? ", thrust ring down and up" : "");
        final ServerSubLevel[] body = new ServerSubLevel[1];
        final List<RotorMountBlockEntity> mounts = new ArrayList<>();
        final UpperRingBlockEntity[] thrustRing = new UpperRingBlockEntity[1];
        final SwashplateBlockEntity[] tiltRing = new SwashplateBlockEntity[1];
        final io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity[] repeater =
                new io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity[1];
        final SmartBlockEntity[] motor = new SmartBlockEntity[1];
        // ticks since let go (-1 before), the step, the tick its end comes at
        final int[] clock = {-1, 0, 0};
        final Quaterniond last = new Quaterniond();
        final Vector3d start = new Vector3d();
        // per step: turn at its start, fastest turning, largest torque sum, sum of torque sums, ticks
        final double[] step = new double[5];
        final double[] lastYawRate = new double[1];

        helper.onEachTick(() -> {
            if (clock[0] < 0 || body[0] == null || body[0].isRemoved()) {
                return;
            }
            final Step current = steps.get(clock[1]);
            control(thrustRing[0], tiltRing[0], repeater[0], current);
            clock[0]++;
            final Quaterniondc q = body[0].logicalPose().orientation();
            final Vector3dc position = body[0].logicalPose().position();
            if (!Double.isFinite(q.w()) || !Double.isFinite(position.y())) {
                result.finite = false;
            } else {
                final Vector3d up = q.transform(new Vector3d(0.0, 1.0, 0.0));
                final Quaterniond delta = new Quaterniond(q).mul(new Quaterniond(last).conjugate());
                if (delta.w < 0.0) {
                    delta.set(-delta.x, -delta.y, -delta.z, -delta.w);
                }
                // turning over the tick, world space [rad/s]
                final Vector3d rate = new Vector3d(delta.x, delta.y, delta.z).mul(2.0 * 20.0);
                last.set(q);
                final double yawRate = Math.toDegrees(rate.dot(up));
                lastYawRate[0] = yawRate;
                result.yaw += yawRate / 20.0;
                result.maxYaw = Math.max(result.maxYaw, Math.abs(result.yaw));
                if (clock[0] > 1) {
                    result.maxYawRate = Math.max(result.maxYawRate, Math.abs(yawRate));
                    step[1] = Math.max(step[1], Math.abs(yawRate));
                }
                final Vector3d tiltRate = new Vector3d(rate).fma(-rate.dot(up), up);
                result.maxTiltRate = Math.max(result.maxTiltRate, tiltRate.length());
                result.maxTilt = Math.max(result.maxTilt, Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, up.y)))));
                result.rise = position.y() - start.y;
            }
            double torques = 0.0;
            for (final RotorMountBlockEntity mount : mounts) {
                torques += mount.getAxialTorque();
            }
            if (!single) {
                result.maxTorqueSum = Math.max(result.maxTorqueSum, Math.abs(torques));
                step[2] = Math.max(step[2], Math.abs(torques));
                step[3] += torques;
                step[4]++;
            }
            measureBlades(level, mounts, result);
            if (repeater[0] != null) {
                result.plusTurn = repeater[0].getPlusTurn();
            }

            if (clock[0] >= clock[2]) {
                result.steps.add(String.format(Locale.ROOT, "%d: thrust %d %s %d rpm%s: turned %.2f° (%.1f°/s at most, %.2f°/s at the end), torques off by %.1f (%.1f at most)",
                        clock[1], current.thrust(), current.cyclic() == null ? "level" : current.cyclic().getName(), current.rpm(),
                        current.differential() != 0 ? ", differential " + current.differential() : "",
                        result.yaw - step[0], step[1], lastYawRate[0], step[4] > 0 ? step[3] / step[4] : 0.0, step[2]));
                result.turns.add(new double[]{result.yaw - step[0], lastYawRate[0]});
                step[0] = result.yaw;
                step[1] = 0.0;
                step[2] = 0.0;
                step[3] = 0.0;
                step[4] = 0.0;
                clock[1]++;
                if (clock[1] >= steps.size()) {
                    clock[0] = Integer.MIN_VALUE;
                    AeroSwashplate.LOGGER.info("[gametest] hard stress, {}", result.describe());
                    if (!result.finite) {
                        helper.fail("the physics went out of bounds, " + result.describe());
                    }
                    // the rotor body gives a little on its bearing while the craft is tossed about (a tenth of a block at
                    // two blocks out); a frame a block off would be far beyond that
                    helper.assertTrue(result.frameError < 0.3, "the air should take the rotor where its body is, " + result.describe());
                    helper.assertTrue(result.pitchError < 15.0 && result.gap < 0.1 && result.offAxis < 3.0,
                            "every blade should stay on its bearing and at its pitch, " + result.describe());
                    check.accept(result);
                    helper.succeed();
                    return;
                }
                final Step next = steps.get(clock[1]);
                if (next.rpm() != current.rpm()) {
                    motor[0].getBehaviour(ScrollValueBehaviour.TYPE).setValue(next.rpm());
                }
                clock[2] += next.ticks();
            }
        });

        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(turntable.isAssembled(), "the craft should be on the swivel bearing");
                    body[0] = (ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel(turntable.getSubLevelID());
                    for (final PlotChunkHolder holder : body[0].getPlot().getLoadedChunks()) {
                        for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                            if (blockEntity instanceof final RotorMountBlockEntity mount) {
                                mounts.add(mount);
                            } else if (blockEntity instanceof final UpperRingBlockEntity found) {
                                thrustRing[0] = found;
                            } else if (blockEntity instanceof final SwashplateBlockEntity found) {
                                tiltRing[0] = found;
                            } else if (blockEntity instanceof final io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity found) {
                                repeater[0] = found;
                            } else if (blockEntity instanceof final com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity found) {
                                motor[0] = found;
                            }
                        }
                    }
                    mounts.sort(Comparator.comparingInt(m -> m.getBlockPos().getY()));
                    helper.assertTrue(motor[0] != null && thrustRing[0] != null && tiltRing[0] != null && mounts.size() == (single ? 1 : 2),
                            "the motor, the rings and the rotor mounts should be on the craft");
                    if (repeater[0] != null) {
                        repeater[0].getPlus().setFrequency(true, first);
                        repeater[0].getPlus().setFrequency(false, new ItemStack(DyeItem.byColor(DyeColor.byId((id * 5 + 1) % 16))));
                        repeater[0].getMinus().setFrequency(true, first);
                        repeater[0].getMinus().setFrequency(false, new ItemStack(DyeItem.byColor(DyeColor.byId((id * 5 + 2) % 16))));
                    }
                    motor[0].getBehaviour(ScrollValueBehaviour.TYPE).setValue(steps.get(0).rpm());
                    control(thrustRing[0], tiltRing[0], repeater[0], steps.get(0));
                })
                .thenExecuteAfter(SPIN_UP, () -> {
                    control(thrustRing[0], tiltRing[0], repeater[0], steps.get(0));
                    helper.assertTrue(Math.abs(thrustRing[0].balance() * 15.0 - steps.get(0).thrust()) < 1.0e-9,
                            "the thrust ring should take the signal over the air, got " + thrustRing[0].balance() * 15.0);
                    final ServerSubLevel craft = body[0];
                    if (hold == Hold.TURN) {
                        // free to turn about the vertical
                        turntable.getBehaviour(ScrollValueBehaviour.TYPE).setValue(3);
                    } else {
                        final ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
                        final Vector3dc com = craft.getMassTracker().getCenterOfMass();
                        final EnumSet<ConstraintJointAxis> locked = EnumSet.noneOf(ConstraintJointAxis.class);
                        if (hold == Hold.GIMBAL) {
                            PIVOT.put(craft, new Vector3d(craft.logicalPose().position()));
                        }
                        if (single) {
                            // a tail rotor: the craft does not turn about the vertical
                            locked.add(ConstraintJointAxis.ANGULAR_Y);
                        }
                        if (!locked.isEmpty()) {
                            final Vector3d world = craft.logicalPose().transformPosition(new Vector3d(com));
                            container.physicsSystem().getPipeline().addConstraint(null, craft, new GenericConstraintConfiguration(
                                    world, new Vector3d(com), new Quaterniond(), new Quaterniond(), locked));
                        }
                        final var handle = ((SwivelBearingBlockEntityAccessor) turntable).aeroswashplate$getHandle();
                        if (handle != null) {
                            handle.remove();
                        }
                        helper.setBlock(turntablePos, Blocks.AIR);
                    }
                    last.set(craft.logicalPose().orientation());
                    start.set(craft.logicalPose().position());
                    final var inertia = craft.getMassTracker().getInertiaTensor();
                    result.label += String.format(Locale.ROOT, " (inertia %.0f / %.0f / %.0f, rotors %s above the center)", inertia.m00(), inertia.m11(), inertia.m22(),
                            mounts.stream().map(m -> String.format(Locale.ROOT, "%.2f", m.getBlockPos().getY() + 0.5 - com0(craft))).toList());
                    clock[0] = 0;
                    clock[1] = 0;
                    clock[2] = steps.get(0).ticks();
                });
    }

    private static double com0(final ServerSubLevel craft) {
        return craft.getMassTracker().getCenterOfMass().y();
    }

    /**
     * Sets the signals the rings get over the air for a step.
     */
    private static void control(final UpperRingBlockEntity thrustRing, final SwashplateBlockEntity tiltRing,
                                @Nullable final io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity repeater, final Step step) {
        receive(thrustRing.getPlus(), Math.max(0, step.thrust()));
        receive(thrustRing.getMinus(), Math.max(0, -step.thrust()));
        if (repeater != null) {
            receive(repeater.getPlus(), Math.max(0, step.differential()));
            receive(repeater.getMinus(), Math.max(0, -step.differential()));
        }
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            receive(tiltRing.getLink(side), side == step.cyclic() ? 15 : 0);
        }
    }

    static void receive(final LinkBehaviour link, final int strength) {
        link.newPosition = true;
        link.setReceivedStrength(strength);
    }

    static void measureBlades(final ServerLevel level, final List<RotorMountBlockEntity> mounts, final Result result) {
        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        for (final RotorMountBlockEntity mount : mounts) {
            final RotorMountHubBlockEntity hub = mount.getHub();
            final SubLevel rotor = mount.getSubLevelID() != null ? container.getSubLevel(mount.getSubLevelID()) : null;
            if (hub == null || rotor == null) {
                if (mount.isAssembled()) {
                    result.gap = Double.POSITIVE_INFINITY;
                }
                continue;
            }
            // the air takes the blades where the craft holds the hub: that is where the rotor body is
            final double frameError = mount.craftFrameError();
            result.frameError = Math.max(result.frameError, Double.isNaN(frameError) ? Double.POSITIVE_INFINITY : frameError);
            for (final BladeHinge hinge : hub.getHinges()) {
                final SubLevel blade = container.getSubLevel(hinge.blade());
                if (blade == null) {
                    result.gap = Double.POSITIVE_INFINITY;
                    continue;
                }
                final double error = Math.toDegrees(Math.abs(hinge.angle() - hub.measuredAngle(hinge)));
                result.pitchError = Math.max(result.pitchError, Double.isNaN(error) ? 90.0 : error);
                result.gap = Math.max(result.gap, rotor.logicalPose().transformPosition(hinge.rotorAnchor())
                        .distance(blade.logicalPose().transformPosition(hinge.bladeAnchor())));
                final Vector3d axis = new Vector3d(hinge.side().getStepX(), hinge.side().getStepY(), hinge.side().getStepZ());
                result.offAxis = Math.max(result.offAxis, Math.toDegrees(rotor.logicalPose().transformNormal(new Vector3d(axis))
                        .angle(blade.logicalPose().transformNormal(new Vector3d(axis)))));
            }
        }
    }

    static void glue(final ServerLevel level, final BlockPos from, final BlockPos to) {
        level.addFreshEntity(new SuperGlueEntity(level,
                new AABB(Math.min(from.getX(), to.getX()), Math.min(from.getY(), to.getY()), Math.min(from.getZ(), to.getZ()),
                        Math.max(from.getX(), to.getX()) + 1, Math.max(from.getY(), to.getY()) + 1, Math.max(from.getZ(), to.getZ()) + 1).deflate(0.05)));
    }
}
