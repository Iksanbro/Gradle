package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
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
import io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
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
 * Stress tests of the tilt physics: the coaxial craft of the turntable tests and the same craft with one rotor (held
 * against turning about its axis, as a tail rotor would), at speeds up to the top speed of Create, level, with cyclic
 * pitch, with cyclic pitch switched round quickly, held at its center of mass (free to tilt only) and in free flight.
 * The craft with one rotor is held against turning about the vertical by a joint, as a tail rotor would hold it.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StressGameTests {
    private static final String TALL = "tall";
    private static final String BATCH = "stress";
    private static final int SPIN_UP = 80;

    private StressGameTests() {
    }

    enum Kind {
        /** two rotors turning against each other (reverse of the repeater) */
        COAXIAL,
        /** one rotor; the craft held against turning about the rotor axis */
        SINGLE
    }

    enum Hold {
        /** held at its center of mass: free to tilt (and, coaxial, to turn), not to move */
        GIMBAL,
        /** free flight */
        FLY
    }

    /**
     * Cyclic pitch from a redstone block on {@code cyclic} of the tilt ring (null: level) for {@code ticks}.
     */
    record Phase(int ticks, @Nullable Direction cyclic) {
    }

    /**
     * What a run measured, per phase and over the run.
     */
    static final class Result {
        final List<double[]> phases = new ArrayList<>();
        /** largest tilt [deg], largest tilt rate [rad/s] after the first ticks, turn about the vertical [deg] */
        double maxTilt;
        double maxRate;
        double yaw;
        double maxYaw;
        /** blades: worst pitch error [deg], widest gap at a bearing [blocks], worst tilt off the bearing [deg] */
        double pitchError;
        double gap;
        double offAxis;
        /** worst rotor speed off its shaft, over half a second [rpm] */
        double rpmError;
        double rpmSum;
        int rpmSamples;
        boolean finite = true;
        double rise;
        final Vector3d moved = new Vector3d();
        String label = "";

        /** at the end of phase i: up.x, up.z, tilt [deg], tilt rate [rad/s], peak tilt rate in the phase, x, z moved */
        double[] phase(final int i) {
            return this.phases.get(i);
        }

        String describe() {
            final StringBuilder sb = new StringBuilder(String.format(Locale.ROOT,
                    "%s: tilt %.2f° at most, tilt rate %.3f rad/s at most, turned %.2f° (%.2f° at most), rose %.1f, moved (%.2f, %.2f); "
                            + "blades: pitch error %.2f°, gap %.3f, off the bearing %.2f°; rotor speed off by %.1f rpm",
                    this.label, this.maxTilt, this.maxRate, this.yaw, this.maxYaw, this.rise, this.moved.x, this.moved.z,
                    this.pitchError, this.gap, this.offAxis, this.rpmError));
            for (int i = 0; i < this.phases.size(); i++) {
                final double[] p = this.phases.get(i);
                sb.append(String.format(Locale.ROOT, " | phase %d: up (%.3f, %.3f) tilt %.2f° rate %.3f (peak %.3f) moved (%.2f, %.2f)",
                        i, p[0], p[1], p[2], p[3], p[4], p[5], p[6]));
            }
            if (!this.finite) {
                sb.append(" | NOT FINITE");
            }
            return sb.toString();
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // level: does the craft stay put, at any speed?

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 600)
    public static void coaxialLevelAt32(final GameTestHelper helper) {
        level(helper, Kind.COAXIAL, 32);
    }

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 600)
    public static void coaxialLevelAt128(final GameTestHelper helper) {
        level(helper, Kind.COAXIAL, 128);
    }

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 600)
    public static void coaxialLevelAt256(final GameTestHelper helper) {
        level(helper, Kind.COAXIAL, 256);
    }

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 600)
    public static void singleLevelAt32(final GameTestHelper helper) {
        level(helper, Kind.SINGLE, 32);
    }

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 600)
    public static void singleLevelAt128(final GameTestHelper helper) {
        level(helper, Kind.SINGLE, 128);
    }

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 600)
    public static void singleLevelAt256(final GameTestHelper helper) {
        level(helper, Kind.SINGLE, 256);
    }

    private static void level(final GameTestHelper helper, final Kind kind, final int rpm) {
        run(helper, kind, Hold.GIMBAL, rpm, List.of(new Phase(300, null)), result -> {
            helper.assertTrue(result.maxTilt < 1.0, "level rings should keep the craft level, " + result.describe());
            helper.assertTrue(result.maxRate < 0.02, "level rings should not rock the craft, " + result.describe());
            if (kind == Kind.COAXIAL) {
                helper.assertTrue(result.maxYaw < 1.0, "the rotors should cancel their torques, " + result.describe());
            }
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // cyclic: does the craft tilt the right way, and come to rest when the rings are level again?

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 600)
    public static void coaxialCyclicAt64(final GameTestHelper helper) {
        cyclic(helper, Kind.COAXIAL, 64, Direction.NORTH);
    }

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 600)
    public static void coaxialCyclicAt256(final GameTestHelper helper) {
        cyclic(helper, Kind.COAXIAL, 256, Direction.EAST);
    }

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 600)
    public static void singleCyclicAt64(final GameTestHelper helper) {
        cyclic(helper, Kind.SINGLE, 64, Direction.NORTH);
    }

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 600)
    public static void singleCyclicAt256(final GameTestHelper helper) {
        cyclic(helper, Kind.SINGLE, 256, Direction.EAST);
    }

    private static void cyclic(final GameTestHelper helper, final Kind kind, final int rpm, final Direction side) {
        // the cyclic moment grows with the square of the speed: a shorter pulse at higher speed
        final int pulse = Math.max(4, Math.round(30.0f * 64.0f / rpm));
        run(helper, kind, Hold.GIMBAL, rpm, List.of(new Phase(20, null), new Phase(pulse, side), new Phase(160, null)), result -> {
            final double[] tilted = result.phase(1);
            // a redstone signal on one side of the tilt ring tilts the ring, the thrust and the craft towards that side
            final Direction away = side;
            final double along = tilted[0] * away.getStepX() + tilted[1] * away.getStepZ();
            final double across = tilted[0] * away.getStepZ() - tilted[1] * away.getStepX();
            helper.assertTrue(tilted[2] > 1.0, "the cyclic should tilt the craft, " + result.describe());
            helper.assertTrue(along > 0.0 && Math.abs(across) < 0.6 * along,
                    "the craft should tilt towards the powered side of the ring, " + result.describe());
            final double[] after = result.phase(2);
            helper.assertTrue(after[3] < 0.25 * tilted[4], "with level rings the craft should come to rest, " + result.describe());
            helper.assertTrue(result.maxTilt < 60.0, "the craft should not turn over, " + result.describe());
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // the cyclic switched round every half second at top speed

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 900)
    public static void coaxialCyclicSwitchedRoundAtTopSpeed(final GameTestHelper helper) {
        switchedRound(helper, Kind.COAXIAL);
    }

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 900)
    public static void singleCyclicSwitchedRoundAtTopSpeed(final GameTestHelper helper) {
        switchedRound(helper, Kind.SINGLE);
    }

    private static void switchedRound(final GameTestHelper helper, final Kind kind) {
        final List<Phase> phases = new ArrayList<>();
        final Direction[] sides = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        for (int i = 0; i < 40; i++) {
            phases.add(new Phase(3, sides[i % sides.length]));
        }
        phases.add(new Phase(120, null));
        run(helper, kind, Hold.GIMBAL, 256, phases, result -> {
            helper.assertTrue(result.maxTilt < 30.0, "the craft should stay upright, " + result.describe());
            helper.assertTrue(result.phase(phases.size() - 1)[3] < 0.05, "with level rings the craft should come to rest, " + result.describe());
        });
    }

    // ------------------------------------------------------------------------------------------------------------
    // free flight with the cyclic: does the craft fly the way it tilts?

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 600)
    public static void coaxialFliesWithTheCyclic(final GameTestHelper helper) {
        flies(helper, Kind.COAXIAL);
    }

    @GameTest(template = TALL, batch = BATCH, timeoutTicks = 600)
    public static void singleFliesWithTheCyclic(final GameTestHelper helper) {
        flies(helper, Kind.SINGLE);
    }

    private static void flies(final GameTestHelper helper, final Kind kind) {
        run(helper, kind, Hold.FLY, 64, List.of(new Phase(10, null), new Phase(40, Direction.NORTH)), result -> {
            helper.assertTrue(result.rise > 1.0, "the craft should fly, " + result.describe());
            // powered on the north (-z): it flies north
            helper.assertTrue(result.moved.z < -0.3 && Math.abs(result.moved.x) < -0.6 * result.moved.z,
                    "the craft should fly towards the powered side of the ring, " + result.describe());
            helper.assertTrue(result.maxTilt < 45.0, "the craft should not turn over, " + result.describe());
        });
    }

    // ------------------------------------------------------------------------------------------------------------

    private static void run(final GameTestHelper helper, final Kind kind, final Hold hold, final int rpm,
                            final List<Phase> phases, final Consumer<Result> check) {
        final ServerLevel level = helper.getLevel();
        final boolean single = kind == Kind.SINGLE;
        final BlockPos turntablePos = new BlockPos(4, 1, 4);
        final SwivelBearingBlockEntity turntable = LinkageGameTests.buildCoaxialCraft(helper, !single, false, true, false, null, false, single);
        // balanced: the redstone block that raises the thrust ring on the north side, a block as heavy on the south
        final BlockPos thrustRing = turntablePos.above(3);
        helper.setBlock(thrustRing.south(), Blocks.IRON_BLOCK);
        glue(level, helper.absolutePos(thrustRing), helper.absolutePos(thrustRing.south()));
        // held still while the rotors spin up
        turntable.getBehaviour(ScrollValueBehaviour.TYPE).setValue(0);
        turntable.assembleNextTick = true;

        final Result result = new Result();
        result.label = String.format(Locale.ROOT, "%s, %s, %d rpm", kind == Kind.COAXIAL ? "coaxial" : "one rotor",
                hold == Hold.GIMBAL ? "held at its center" : "flying", rpm);
        final ServerSubLevel[] body = new ServerSubLevel[1];
        final List<RotorMountBlockEntity> mounts = new ArrayList<>();
        final SwashplateBlockEntity[] ring = new SwashplateBlockEntity[1];
        // ticks since let go, -1 before; the phase and the tick its end comes at
        final int[] clock = {-1, 0, 0};
        final Quaterniond last = new Quaterniond();
        final Vector3d start = new Vector3d();
        final double[] heading = new double[1];
        final double[] peak = new double[1];
        final BlockPos[] powered = new BlockPos[1];

        helper.onEachTick(() -> {
            if (clock[0] < 0 || body[0] == null || body[0].isRemoved()) {
                return;
            }
            clock[0]++;
            final Quaterniondc q = body[0].logicalPose().orientation();
            final Vector3dc position = body[0].logicalPose().position();
            if (!Double.isFinite(q.w()) || !Double.isFinite(position.y())) {
                result.finite = false;
                return;
            }
            final Vector3d up = q.transform(new Vector3d(0.0, 1.0, 0.0));
            final double tilt = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, up.y))));
            // turning rate from the change of the pose over the tick (world space)
            final Quaterniond step = new Quaterniond(q).mul(new Quaterniond(last).conjugate());
            if (step.w < 0.0) {
                step.set(-step.x, -step.y, -step.z, -step.w);
            }
            final Vector3d rate = new Vector3d(step.x, step.y, step.z).mul(2.0 * 20.0);
            last.set(q);
            final double tiltRate = Math.sqrt(rate.x * rate.x + rate.z * rate.z);
            final Vector3d forward = q.transform(new Vector3d(1.0, 0.0, 0.0));
            final double now = Math.toDegrees(Math.atan2(-forward.z, forward.x));
            double delta = now - heading[0];
            delta -= Math.round(delta / 360.0) * 360.0;
            heading[0] = now;
            result.yaw += delta;
            result.maxYaw = Math.max(result.maxYaw, Math.abs(result.yaw));
            result.maxTilt = Math.max(result.maxTilt, tilt);
            if (clock[0] > 5) {
                result.maxRate = Math.max(result.maxRate, tiltRate);
            }
            peak[0] = Math.max(peak[0], tiltRate);
            result.rise = position.y() - start.y;
            result.moved.set(position).sub(start);
            measureBlades(level, mounts, result, rpm);

            if (clock[0] >= clock[2]) {
                result.phases.add(new double[]{up.x, up.z, tilt, tiltRate, peak[0], result.moved.x, result.moved.z});
                peak[0] = 0.0;
                clock[1]++;
                if (clock[1] >= phases.size()) {
                    clock[0] = Integer.MIN_VALUE;
                    AeroSwashplate.LOGGER.info("[gametest] stress, {}", result.describe());
                    if (!result.finite) {
                        helper.fail("the physics went out of bounds, " + result.describe());
                    }
                    helper.assertTrue(result.pitchError < 15.0 && result.gap < 0.1 && result.offAxis < 3.0,
                            "every blade should stay on its bearing and at its pitch, " + result.describe());
                    helper.assertTrue(result.rpmError < 0.08 * rpm + 1.0, "the rotors should keep up with their shaft, " + result.describe());
                    check.accept(result);
                    helper.succeed();
                    return;
                }
                setCyclic(level, ring[0], powered, phases.get(clock[1]).cyclic());
                clock[2] += phases.get(clock[1]).ticks();
            }
        });

        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(turntable.isAssembled(), "the craft should be on the swivel bearing");
                    body[0] = (ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel(turntable.getSubLevelID());
                    SmartBlockEntity motor = null;
                    for (final PlotChunkHolder holder : body[0].getPlot().getLoadedChunks()) {
                        for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                            if (blockEntity instanceof final RotorMountBlockEntity mount) {
                                mounts.add(mount);
                            } else if (blockEntity instanceof final SwashplateBlockEntity found) {
                                ring[0] = found;
                            } else if (blockEntity instanceof final com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity found) {
                                motor = found;
                            }
                        }
                    }
                    mounts.sort(Comparator.comparingInt(m -> m.getBlockPos().getY()));
                    helper.assertTrue(motor != null && ring[0] != null && mounts.size() == (single ? 1 : 2),
                            "the motor, the tilt ring and the rotor mounts should be on the craft");
                    motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
                })
                .thenExecuteAfter(SPIN_UP, () -> {
                    final ServerSubLevel craft = body[0];
                    final ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
                    final Vector3dc com = craft.getMassTracker().getCenterOfMass();
                    final EnumSet<ConstraintJointAxis> locked = EnumSet.noneOf(ConstraintJointAxis.class);
                    if (hold == Hold.GIMBAL) {
                        locked.add(ConstraintJointAxis.LINEAR_X);
                        locked.add(ConstraintJointAxis.LINEAR_Y);
                        locked.add(ConstraintJointAxis.LINEAR_Z);
                    }
                    if (single) {
                        // a tail rotor: the craft does not turn about the rotor axis, and is free to tilt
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
                    last.set(craft.logicalPose().orientation());
                    start.set(craft.logicalPose().position());
                    final Vector3d forward = craft.logicalPose().orientation().transform(new Vector3d(1.0, 0.0, 0.0));
                    heading[0] = Math.toDegrees(Math.atan2(-forward.z, forward.x));
                    clock[0] = 0;
                    clock[1] = 0;
                    clock[2] = phases.get(0).ticks();
                    setCyclic(level, ring[0], powered, phases.get(0).cyclic());
                });
    }

    /**
     * Powers the tilt ring on one side with a redstone block on the craft (null: none).
     */
    private static void setCyclic(final ServerLevel level, final SwashplateBlockEntity ring, final BlockPos[] powered,
                                  @Nullable final Direction side) {
        if (powered[0] != null) {
            level.setBlock(powered[0], Blocks.AIR.defaultBlockState(), 3);
            powered[0] = null;
        }
        if (side != null) {
            powered[0] = ring.getBlockPos().relative(side);
            level.setBlock(powered[0], Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        }
    }

    private static void measureBlades(final ServerLevel level, final List<RotorMountBlockEntity> mounts, final Result result, final int rpm) {
        final SubLevelContainer container = SubLevelContainer.getContainer(level);
        for (final RotorMountBlockEntity mount : mounts) {
            final RotorMountHubBlockEntity hub = mount.getHub();
            final SubLevel rotor = mount.getSubLevelID() != null ? container.getSubLevel(mount.getSubLevelID()) : null;
            if (hub == null || rotor == null) {
                result.gap = Double.POSITIVE_INFINITY;
                continue;
            }
            result.rpmSum += Math.abs(Math.abs(mount.getRotorRpm()) - rpm);
            result.rpmSamples++;
            if (result.rpmSamples >= 10 * mounts.size()) {
                result.rpmError = Math.max(result.rpmError, result.rpmSum / result.rpmSamples);
                result.rpmSum = 0.0;
                result.rpmSamples = 0;
            }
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

    private static void glue(final ServerLevel level, final BlockPos from, final BlockPos to) {
        level.addFreshEntity(new SuperGlueEntity(level,
                new AABB(Math.min(from.getX(), to.getX()), Math.min(from.getY(), to.getY()), Math.min(from.getZ(), to.getZ()),
                        Math.max(from.getX(), to.getX()) + 1, Math.max(from.getY(), to.getY()) + 1, Math.max(from.getZ(), to.getZ()) + 1).deflate(0.05)));
    }
}
