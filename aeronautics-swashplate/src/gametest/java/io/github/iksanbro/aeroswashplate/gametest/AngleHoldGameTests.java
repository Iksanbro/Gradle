package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The angle hold of the tilt ring: every signal is an angle of the craft, which it takes and keeps while the signal
 * lasts, and without a signal it is level. In Sable's physics, on a stand that holds the craft at its center of mass and
 * leaves it free to turn, and in free flight from the ground up.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AngleHoldGameTests {
    private static final String TALL = "tall";
    private static final int RANGE = 20;

    private AngleHoldGameTests() {
    }

    /**
     * @param signals of the north, east, south and west side
     */
    record Step(int ticks, int thrust, int north, int east, int south, int west) {
        int signal(final Direction side) {
            return switch (side) {
                case NORTH -> this.north;
                case EAST -> this.east;
                case SOUTH -> this.south;
                default -> this.west;
            };
        }

        /**
         * @return where the craft should lean, in its frame [deg]
         */
        Vector3d target() {
            final Vector3d target = new Vector3d(this.east - this.west, 0.0, this.south - this.north).mul(RANGE / 15.0);
            final double length = target.length();
            return length > RANGE ? target.mul(RANGE / length) : target;
        }
    }

    static final class Setup {
        int id;
        int rpm = 128;
        boolean single;
        /** free flight from the ground, else held at its center */
        boolean fly;
        /** a single rotor kept from turning by a joint, as by a tail rotor */
        boolean tail = true;
        /** thrust ring range [deg]: thrust about the weight of the craft at 128 RPM; 10 is many times that */
        int collective = 2;
        /** iron blocks beside the thrust ring: the center of mass beside the rotor axis */
        int offset;
        /** iron blocks on top of the upper rotor */
        int ballast;
        /** turning rate given to the craft at the start of the second step [rad/s] */
        double kick;
    }

    /**
     * What came of a step: at its end, over its last second and over all of it
     */
    static final class Leg {
        double off;
        double wander;
        double most;
        double yaw;
        double rate;
        double cyclic;
        double height;
        double speed;

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "off %.2f° (last second at most %.2f°, tilt at most %.1f°), rate %.3f, cyclic %.2f°, yaw %.1f°, height %.0f, speed %.1f",
                    this.off, this.wander, this.most, this.rate, this.cyclic, this.yaw, this.height, this.speed);
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // the angle goes with the signal

    private static final List<Step> ANALOG = List.of(new Step(60, 11, 0, 0, 0, 0), new Step(120, 11, 5, 0, 0, 0), new Step(120, 11, 15, 0, 0, 0),
            new Step(120, 11, 0, 10, 0, 0), new Step(120, 11, 0, 0, 8, 8), new Step(120, 11, 0, 0, 0, 0));

    private static void analog(final GameTestHelper helper, final Setup setup) {
        run(helper, setup, ANALOG, legs -> {
            for (int i = 0; i < legs.size(); i++) {
                final Leg leg = legs.get(i);
                helper.assertTrue(leg.off < 1.0 && leg.wander < 1.5 && leg.rate < 0.05, "step " + i + ": the craft should keep the angle of its signal, " + legs);
                helper.assertTrue(leg.most < RANGE + 4.0, "step " + i + ": it should not swing past it, " + legs);
            }
        });
    }

    @GameTest(template = TALL, batch = "hold", timeoutTicks = 1200)
    public static void holdAnalogAt64(final GameTestHelper helper) {
        final Setup setup = new Setup();
        setup.id = 1;
        setup.rpm = 64;
        setup.collective = 4;
        analog(helper, setup);
    }

    @GameTest(template = TALL, batch = "hold", timeoutTicks = 1200)
    public static void holdAnalogAt128(final GameTestHelper helper) {
        final Setup setup = new Setup();
        setup.id = 2;
        analog(helper, setup);
    }

    @GameTest(template = TALL, batch = "hold", timeoutTicks = 1200)
    public static void holdAnalogAt256(final GameTestHelper helper) {
        final Setup setup = new Setup();
        setup.id = 3;
        setup.rpm = 256;
        analog(helper, setup);
    }

    /**
     * Thrust many times the weight
     */
    @GameTest(template = TALL, batch = "hold", timeoutTicks = 1200)
    public static void holdAnalogStrong(final GameTestHelper helper) {
        final Setup setup = new Setup();
        setup.id = 13;
        setup.rpm = 256;
        setup.collective = 10;
        analog(helper, setup);
    }

    @GameTest(template = TALL, batch = "hold", timeoutTicks = 1200)
    public static void holdAnalogOneRotor(final GameTestHelper helper) {
        final Setup setup = new Setup();
        setup.id = 4;
        setup.single = true;
        setup.collective = 3;
        analog(helper, setup);
    }

    @GameTest(template = TALL, batch = "hold", timeoutTicks = 1200)
    public static void holdAnalogOneRotorAt256(final GameTestHelper helper) {
        final Setup setup = new Setup();
        setup.id = 5;
        setup.single = true;
        setup.rpm = 256;
        analog(helper, setup);
    }

    /**
     * The shaft turned the other way: every link is on a trailing edge then, the ring works the blades backwards (the
     * thrust ring is set to a negative range for it, as a player would). The tilt ring finds that out by itself.
     */
    @GameTest(template = TALL, batch = "hold", timeoutTicks = 1200)
    public static void holdAnalogShaftReversed(final GameTestHelper helper) {
        final Setup setup = new Setup();
        setup.id = 6;
        setup.single = true;
        setup.rpm = -128;
        setup.collective = -4;
        analog(helper, setup);
    }

    // ------------------------------------------------------------------------------------------------------------
    // against what would tilt the craft

    @GameTest(template = TALL, batch = "hold", timeoutTicks = 1200)
    public static void holdAfterAKick(final GameTestHelper helper) {
        final Setup setup = new Setup();
        setup.id = 7;
        setup.kick = 1.0;
        run(helper, setup, List.of(new Step(60, 11, 0, 0, 0, 0), new Step(160, 11, 0, 0, 0, 0)), legs -> {
            final Leg leg = legs.get(1);
            helper.assertTrue(leg.most > 1.0 && leg.most < 45.0, "the kick should tilt the craft, not turn it over, " + legs);
            helper.assertTrue(leg.off < 0.5 && leg.rate < 0.02, "the craft should come back level, " + legs);
        });
    }

    /**
     * A craft with one rotor and nothing against its torque: it spins, and stays level.
     */
    @GameTest(template = TALL, batch = "hold", timeoutTicks = 1200)
    public static void holdLevelWhileSpinning(final GameTestHelper helper) {
        final Setup setup = new Setup();
        setup.id = 8;
        setup.single = true;
        setup.tail = false;
        setup.kick = 0.4;
        run(helper, setup, List.of(new Step(60, 11, 0, 0, 0, 0), new Step(200, 11, 0, 0, 0, 0)), legs -> helper.assertTrue(
                legs.get(1).off < 1.5 && legs.get(1).most < 30.0, "the spinning craft should stay level, " + legs));
    }

    @GameTest(template = TALL, batch = "hold", timeoutTicks = 1200)
    public static void holdWithTheMassBetweenTheRotors(final GameTestHelper helper) {
        final Setup setup = new Setup();
        setup.id = 9;
        setup.ballast = 2;
        run(helper, setup, List.of(new Step(60, 11, 0, 0, 0, 0), new Step(200, 11, 8, 0, 0, 0), new Step(200, 11, 0, 0, 0, 0)), legs -> helper.assertTrue(
                legs.get(1).off < 1.5 && legs.get(2).off < 1.5, "the craft should keep its angles, " + legs));
    }

    // ------------------------------------------------------------------------------------------------------------
    // free flight, each in a batch of its own: they leave their test area

    @GameTest(template = TALL, batch = "hold_flight", timeoutTicks = 900)
    public static void holdFlight(final GameTestHelper helper) {
        final Setup setup = new Setup();
        setup.id = 10;
        setup.fly = true;
        setup.collective = 10;
        run(helper, setup, List.of(new Step(130, 11, 0, 0, 0, 0), new Step(120, 5, 8, 0, 0, 0), new Step(120, 5, 0, 0, 0, 0),
                new Step(120, 5, 0, 0, 15, 0), new Step(120, 5, 0, 0, 0, 0)), legs -> flown(helper, legs));
    }

    @GameTest(template = TALL, batch = "hold_flight_offset", timeoutTicks = 900)
    public static void holdFlightOffCenter(final GameTestHelper helper) {
        final Setup setup = new Setup();
        setup.id = 11;
        setup.fly = true;
        setup.collective = 10;
        setup.offset = 1;
        run(helper, setup, List.of(new Step(130, 11, 0, 0, 0, 0), new Step(120, 5, 0, 8, 0, 0), new Step(120, 5, 0, 0, 0, 0)), legs -> flown(helper, legs));
    }

    @GameTest(template = TALL, batch = "hold_flight_fast", timeoutTicks = 900)
    public static void holdFlightAt256(final GameTestHelper helper) {
        final Setup setup = new Setup();
        setup.id = 12;
        setup.fly = true;
        setup.collective = 10;
        setup.rpm = 256;
        run(helper, setup, List.of(new Step(110, 6, 0, 0, 0, 0), new Step(120, 3, 0, 0, 0, 10), new Step(120, 3, 0, 0, 0, 0)), legs -> flown(helper, legs));
    }

    private static void flown(final GameTestHelper helper, final List<Leg> legs) {
        for (int i = 0; i < legs.size(); i++) {
            final Leg leg = legs.get(i);
            helper.assertTrue(leg.off < 1.5 && leg.wander < 2.0 && leg.most < RANGE + 6.0, "step " + i + ": the craft should fly at the angle of its signal, " + legs);
        }
    }

    // ------------------------------------------------------------------------------------------------------------

    private static void run(final GameTestHelper helper, final Setup setup, final List<Step> steps, final Consumer<List<Leg>> check) {
        final ServerLevel level = helper.getLevel();
        final BlockPos turntablePos = new BlockPos(4, 1, 4);
        final SwivelBearingBlockEntity turntable = LinkageGameTests.buildCoaxialCraft(helper, !setup.single, false, false, false, null, false, setup.single);
        final BlockPos thrustRingPos = turntablePos.above(3);
        helper.setBlock(thrustRingPos.south(), Blocks.OAK_PLANKS);
        HardStressGameTests.glue(level, helper.absolutePos(thrustRingPos), helper.absolutePos(thrustRingPos.south()));
        for (int i = 1; i <= setup.offset; i++) {
            helper.setBlock(turntablePos.above().east(1 + i), Blocks.IRON_BLOCK);
            HardStressGameTests.glue(level, helper.absolutePos(turntablePos.above().east(i)), helper.absolutePos(turntablePos.above().east(1 + i)));
        }
        if (setup.ballast > 0) {
            final BlockPos top = turntablePos.above(8);
            for (int i = 1; i <= setup.ballast; i++) {
                helper.setBlock(top.above(i), Blocks.IRON_BLOCK);
            }
            HardStressGameTests.glue(level, helper.absolutePos(top), helper.absolutePos(top.above(setup.ballast)));
        }
        if (setup.fly) {
            // no walls and no roof
            for (int x = -6; x <= 6; x++) {
                for (int z = -6; z <= 6; z++) {
                    for (int y = 1; y <= 34; y++) {
                        final BlockPos pos = helper.absolutePos(turntablePos.offset(x, y - 1, z));
                        if (level.getBlockState(pos).is(Blocks.BARRIER)) {
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                        }
                    }
                }
            }
            forceChunks(helper, turntablePos, true);
        }
        final ItemStack first = new ItemStack(DyeItem.byColor(DyeColor.byId(setup.id % 16)));
        final UpperRingBlockEntity thrustBefore = helper.getBlockEntity(thrustRingPos);
        thrustBefore.getPlus().setFrequency(true, first);
        thrustBefore.getPlus().setFrequency(false, new ItemStack(net.minecraft.world.item.Items.STONE));
        thrustBefore.setPitchRange(setup.collective);
        final SwashplateBlockEntity tiltBefore = helper.getBlockEntity(turntablePos.above(2));
        tiltBefore.setMixing(SwashplateBlockEntity.MixingMode.HOLD_ANGLE);
        tiltBefore.setPitchRange(RANGE);
        final List<net.minecraft.world.item.Item> marks = List.of(net.minecraft.world.item.Items.APPLE, net.minecraft.world.item.Items.STICK,
                net.minecraft.world.item.Items.COAL, net.minecraft.world.item.Items.BONE);
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            tiltBefore.getLink(side).setFrequency(true, first);
            tiltBefore.getLink(side).setFrequency(false, new ItemStack(marks.get(side.get2DDataValue())));
        }
        turntable.getBehaviour(ScrollValueBehaviour.TYPE).setValue(0);
        turntable.assembleNextTick = true;

        final ServerSubLevel[] body = new ServerSubLevel[1];
        final UpperRingBlockEntity[] thrustRing = new UpperRingBlockEntity[1];
        final SwashplateBlockEntity[] tiltRing = new SwashplateBlockEntity[1];
        final List<RotorMountBlockEntity> mounts = new ArrayList<>();
        final List<Leg> legs = new ArrayList<>();
        final int[] clock = {-1, 0};
        final double[] yaw = new double[1];

        helper.onEachTick(() -> {
            if (clock[0] < 0) {
                return;
            }
            final Step step = steps.get(clock[1]);
            control(thrustRing[0], tiltRing[0], step);
            if (clock[0] == 0) {
                legs.add(new Leg());
                yaw[0] = 0.0;
                if (clock[1] == 1 && setup.kick != 0.0) {
                    RigidBodyHandle.of(body[0]).addLinearAndAngularVelocity(new Vector3d(), new Vector3d(setup.kick, 0.0, -0.5 * setup.kick));
                }
            }
            if (body[0].isRemoved()) {
                helper.fail("the craft is gone, " + legs);
                return;
            }
            if (setup.fly && clock[1] == 1 && clock[0] == 0) {
                // off the ground: on above what earlier tests built around here
                lift(level, body[0], mounts, 50.0);
            }
            final Leg leg = legs.get(clock[1]);
            // where the craft leans, in its own frame: up, seen from it, leans the other way
            final Vector3d up = body[0].logicalPose().transformNormalInverse(new Vector3d(0.0, 1.0, 0.0));
            final double tilt = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, up.y))));
            final Vector3d lean = new Vector3d(-up.x, 0.0, -up.z);
            if (lean.lengthSquared() > 1.0e-12) {
                lean.normalize(tilt);
            }
            final Vector3d rate = RigidBodyHandle.of(body[0]).getAngularVelocity(new Vector3d());
            final Vector3d mast = body[0].logicalPose().transformNormal(new Vector3d(0.0, 1.0, 0.0));
            yaw[0] += Math.toDegrees(rate.dot(mast)) / 20.0;
            leg.yaw = yaw[0];
            leg.rate = new Vector3d(rate).fma(-rate.dot(mast), mast).length();
            leg.off = lean.distance(step.target());
            leg.most = Math.max(leg.most, tilt);
            leg.cyclic = tiltRing[0].getState().cyclicDeg().length();
            leg.height = body[0].logicalPose().position().y();
            leg.speed = RigidBodyHandle.of(body[0]).getLinearVelocity(new Vector3d()).length();
            if (clock[0] >= step.ticks() - 20) {
                leg.wander = Math.max(leg.wander, leg.off);
            }
            if (++clock[0] >= step.ticks()) {
                clock[0] = 0;
                if (++clock[1] >= steps.size()) {
                    clock[0] = -1;
                    HardStressGameTests.PIVOT.remove(body[0]);
                    if (setup.fly) {
                        forceChunks(helper, turntablePos, false);
                    }
                    AeroSwashplate.LOGGER.info("[gametest] angle hold {} ({} rpm, {}{}): {}", setup.id, setup.rpm, setup.single ? "one rotor" : "coaxial",
                            setup.fly ? ", flying" : "", legs);
                    check.accept(legs);
                    helper.succeed();
                }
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
                            } else if (blockEntity instanceof final UpperRingBlockEntity found) {
                                thrustRing[0] = found;
                            } else if (blockEntity instanceof final SwashplateBlockEntity found) {
                                tiltRing[0] = found;
                            } else if (blockEntity instanceof final com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity found) {
                                motor = found;
                            }
                        }
                    }
                    helper.assertTrue(motor != null && thrustRing[0] != null && tiltRing[0] != null, "the motor and the rings should be on the craft");
                    motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(setup.rpm);
                    control(thrustRing[0], tiltRing[0], new Step(0, setup.fly ? 0 : steps.get(0).thrust(), 0, 0, 0, 0));
                })
                .thenExecuteAfter(80, () -> {
                    final ServerSubLevel craft = body[0];
                    if (!setup.fly) {
                        HardStressGameTests.PIVOT.put(craft, new Vector3d(craft.logicalPose().position()));
                    }
                    if (setup.single && setup.tail) {
                        final Vector3d com = new Vector3d(craft.getMassTracker().getCenterOfMass());
                        SubLevelContainer.getContainer(level).physicsSystem().getPipeline().addConstraint(null, craft, new GenericConstraintConfiguration(
                                craft.logicalPose().transformPosition(new Vector3d(com)), com, new Quaterniond(), new Quaterniond(),
                                EnumSet.of(ConstraintJointAxis.ANGULAR_Y)));
                    }
                    final var handle = ((SwivelBearingBlockEntityAccessor) turntable).aeroswashplate$getHandle();
                    if (handle != null) {
                        handle.remove();
                    }
                    helper.setBlock(turntablePos, Blocks.AIR);
                    AeroSwashplate.LOGGER.info("[gametest] angle hold {}: mass {}, thrust {}, inertia {} / {}, rotors {} above the center", setup.id,
                            craft.getMassTracker().getMass(), mounts.stream().map(RotorMountBlockEntity::getRotorThrust).toList(),
                            craft.getMassTracker().getInertiaTensor().m00(), craft.getMassTracker().getInertiaTensor().m22(),
                            mounts.stream().map(m -> m.getBlockPos().getY() + 0.5 - craft.getMassTracker().getCenterOfMass().y()).toList());
                    helper.assertTrue(mounts.stream().allMatch(m -> m.getHub().getHinges().stream().allMatch(io.github.iksanbro.aeroswashplate.content.mount.BladeHinge::isDriven)),
                            "every blade should hang on its link");
                    clock[0] = 0;
                });
    }

    static void forceChunks(final GameTestHelper helper, final BlockPos around, final boolean forced) {
        final BlockPos here = helper.absolutePos(around);
        for (int x = -5; x <= 5; x++) {
            for (int z = -5; z <= 5; z++) {
                helper.getLevel().setChunkForced((here.getX() >> 4) + x, (here.getZ() >> 4) + z, forced);
            }
        }
    }

    /**
     * Moves the craft with its rotors and blades up as they are
     */
    static void lift(final ServerLevel level, final ServerSubLevel craft, final List<RotorMountBlockEntity> mounts, final double height) {
        shift(level, craft, mounts, new Vector3d(0.0, height, 0.0));
    }

    /**
     * Puts a craft with its rotors and blades somewhere else, moving and turning as it is.
     */
    static void shift(final ServerLevel level, final ServerSubLevel craft, final List<RotorMountBlockEntity> mounts, final Vector3d way) {
        final var container = SubLevelContainer.getContainer(level);
        final List<ServerSubLevel> parts = new ArrayList<>(List.of(craft));
        for (final RotorMountBlockEntity mount : mounts) {
            parts.add((ServerSubLevel) container.getSubLevel(mount.getSubLevelID()));
            for (final var hinge : mount.getHub().getHinges()) {
                parts.add((ServerSubLevel) container.getSubLevel(hinge.blade()));
            }
        }
        for (final ServerSubLevel part : parts) {
            RigidBodyHandle.of(part).teleport(new Vector3d(part.logicalPose().position()).add(way), new Quaterniond(part.logicalPose().orientation()));
        }
    }

    /**
     * Two rotors side by side, each with a ring of its own that holds the angle: together they give the craft what it
     * needs, not each all of it. They turn against each other; the links of the second are on its trailing edges, its
     * ring works the blades backwards.
     */
    @GameTest(template = TALL, batch = "hold", timeoutTicks = 900)
    public static void holdWithTwoRings(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final BlockPos turntablePos = new BlockPos(4, 1, 4);
        helper.setBlock(turntablePos, dev.simulated_team.simulated.index.SimBlocks.SWIVEL_BEARING.getDefaultState()
                .setValue(dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock.FACING, Direction.UP));
        for (int x = 1; x <= 7; x++) {
            helper.setBlock(new BlockPos(x, 2, 4), Blocks.SMOOTH_STONE);
        }
        HardStressGameTests.glue(level, helper.absolutePos(new BlockPos(1, 2, 4)), helper.absolutePos(new BlockPos(7, 2, 4)));
        // six blocks apart: the blades reach two and a half
        final int[] xs = {1, 7};
        for (int i = 0; i < 2; i++) {
            final BlockPos foot = new BlockPos(xs[i], 3, 4);
            final BlockPos motor = foot;
            LinkageGameTests.addMotor(helper, motor, 0);
            final BlockPos tilt = motor.above();
            final BlockPos thrust = tilt.above();
            final BlockPos mount = thrust.above();
            helper.setBlock(tilt, io.github.iksanbro.aeroswashplate.AeroRegistry.SWASHPLATE.get().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Y));
            helper.setBlock(thrust, io.github.iksanbro.aeroswashplate.AeroRegistry.UPPER_RING.get().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Y));
            helper.setBlock(mount, io.github.iksanbro.aeroswashplate.AeroRegistry.ROTOR_MOUNT.get().defaultBlockState()
                    .setValue(dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock.FACING, Direction.UP));
            HardStressGameTests.glue(level, helper.absolutePos(foot.below()), helper.absolutePos(mount));
            final UpperRingBlockEntity ring = helper.getBlockEntity(thrust);
            ring.setPitchRange(i == 0 ? 3 : -3);
            ring.getPlus().setFrequency(true, new ItemStack(net.minecraft.world.item.Items.DIAMOND));
            ring.getPlus().setFrequency(false, new ItemStack(net.minecraft.world.item.Items.STONE));
            final SwashplateBlockEntity hold = helper.getBlockEntity(tilt);
            hold.setMixing(SwashplateBlockEntity.MixingMode.HOLD_ANGLE);
            hold.setPitchRange(RANGE);
            for (final Direction side : Direction.Plane.HORIZONTAL) {
                for (int r = 1; r <= 2; r++) {
                    helper.setBlock(mount.relative(side, r), LinkageGameTests.sail());
                }
                final Direction edge = side.getCounterClockWise();
                final BlockPos connector = mount.relative(side, 2).relative(edge);
                helper.setBlock(connector, LinkageGameTests.connector(edge));
                helper.assertTrue(io.github.iksanbro.aeroswashplate.content.linkage.LinkManager.connect(helper.getBlockEntity(connector), ring)
                        == io.github.iksanbro.aeroswashplate.content.linkage.LinkManager.Result.OK, "link");
                HardStressGameTests.glue(level, helper.absolutePos(mount), helper.absolutePos(mount.relative(side, 2)));
                HardStressGameTests.glue(level, helper.absolutePos(mount.relative(side, 2)), helper.absolutePos(connector));
            }
        }
        final SwivelBearingBlockEntity turntable = helper.getBlockEntity(turntablePos);
        turntable.getBehaviour(ScrollValueBehaviour.TYPE).setValue(0);
        turntable.assembleNextTick = true;
        final ServerSubLevel[] body = new ServerSubLevel[1];
        final List<UpperRingBlockEntity> thrusts = new ArrayList<>();
        final List<SwashplateBlockEntity> tilts = new ArrayList<>();
        final int[] north = new int[1];
        final double[] worst = new double[2];
        helper.onEachTick(() -> {
            for (final UpperRingBlockEntity ring : thrusts) {
                HardStressGameTests.receive(ring.getPlus(), 10);
            }
            if (tilts.size() == 2) {
                // the signal reaches only one of them
                HardStressGameTests.receive(tilts.get(1).getLink(Direction.NORTH), north[0]);
            }
            if (body[0] != null) {
                final Vector3d up = body[0].logicalPose().transformNormalInverse(new Vector3d(0.0, 1.0, 0.0));
                worst[0] = Math.max(worst[0], Math.toDegrees(Math.acos(Math.min(1.0, up.y))));
                worst[1] = Math.toDegrees(new Vector3d(-up.x, 0.0, -up.z).sub(0.0, 0.0, -Math.sin(Math.toRadians(north[0] * RANGE / 15.0))).length());
            }
        });
        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(turntable.isAssembled(), "the craft should be on the swivel bearing");
                    body[0] = (ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel(turntable.getSubLevelID());
                    for (final PlotChunkHolder holder : body[0].getPlot().getLoadedChunks()) {
                        for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                            if (blockEntity instanceof final UpperRingBlockEntity found) {
                                thrusts.add(found);
                            } else if (blockEntity instanceof final SwashplateBlockEntity found) {
                                tilts.add(found);
                            }
                        }
                    }
                    tilts.sort(java.util.Comparator.comparingInt(r -> r.getBlockPos().getX()));
                    helper.assertTrue(tilts.size() == 2 && thrusts.size() == 2, "two rotors with their rings should be on the craft");
                    for (int i = 0; i < 2; i++) {
                        final SwashplateBlockEntity ring = tilts.get(i);
                        for (final Direction side : Direction.Plane.HORIZONTAL) {
                            ring.getLink(side).setFrequency(true, new ItemStack(net.minecraft.world.item.Items.DIAMOND));
                            ring.getLink(side).setFrequency(false, new ItemStack(DyeItem.byColor(DyeColor.byId(side.get2DDataValue()))));
                        }
                        ((SmartBlockEntity) level.getBlockEntity(ring.getBlockPos().below())).getBehaviour(ScrollValueBehaviour.TYPE).setValue(i == 0 ? 128 : -128);
                    }
                })
                .thenExecuteAfter(80, () -> {
                    HardStressGameTests.PIVOT.put(body[0], new Vector3d(body[0].logicalPose().position()));
                    final var handle = ((SwivelBearingBlockEntityAccessor) turntable).aeroswashplate$getHandle();
                    if (handle != null) {
                        handle.remove();
                    }
                    helper.setBlock(turntablePos, Blocks.AIR);
                })
                .thenExecuteAfter(120, () -> {
                    AeroSwashplate.LOGGER.info("[gametest] angle hold two rings level (128 rpm): off by {}, at most {}, cyclic {} / {}, thrust {} / {}, center {}", worst[1], worst[0],
                            tilts.get(0).getState().cyclicDeg(), tilts.get(1).getState().cyclicDeg(), thrusts.get(0).findBearing().getRotorThrust(),
                            thrusts.get(1).findBearing().getRotorThrust(), new Vector3d(body[0].getMassTracker().getCenterOfMass())
                                    .sub(tilts.get(0).getBlockPos().getX() + 0.5, tilts.get(0).getBlockPos().getY() + 0.5, tilts.get(0).getBlockPos().getZ() + 0.5));
                    helper.assertTrue(worst[1] < 1.0, "the craft should be level, off by " + worst[1] + ", at most " + worst[0]);
                    north[0] = 9;
                })
                .thenExecuteAfter(140, () -> {
                    AeroSwashplate.LOGGER.info("[gametest] angle hold two rings (128 rpm): off by {}, at most {}, cyclic {} / {}", worst[1], worst[0],
                            tilts.get(0).getState().cyclicDeg(), tilts.get(1).getState().cyclicDeg());
                    HardStressGameTests.PIVOT.remove(body[0]);
                    helper.assertTrue(worst[1] < 1.0 && worst[0] < 20.0, "the craft should lean 12 degrees north, off by " + worst[1] + ", at most " + worst[0]);
                })
                .thenSucceed();
    }

    private static void control(final UpperRingBlockEntity thrustRing, final SwashplateBlockEntity tiltRing, final Step step) {
        HardStressGameTests.receive(thrustRing.getPlus(), step.thrust());
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            HardStressGameTests.receive(tiltRing.getLink(side), step.signal(side));
        }
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * In the world there is no craft to tilt: the ring stays level and says so. What it holds is saved with it.
     */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void holdNeedsACraftAndIsSaved(final GameTestHelper helper) {
        final BlockPos pos = new BlockPos(4, 2, 4);
        helper.setBlock(pos, io.github.iksanbro.aeroswashplate.AeroRegistry.SWASHPLATE.get().defaultBlockState()
                .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(pos.north(), Blocks.REDSTONE_BLOCK);
        final SwashplateBlockEntity ring = helper.getBlockEntity(pos);
        ring.setMixing(SwashplateBlockEntity.MixingMode.HOLD_ANGLE);
        helper.startSequence().thenExecuteAfter(10, () -> {
            helper.assertTrue(ring.getState().isNeutral(), "without a craft the ring should stay level, " + ring.getState());
            helper.assertTrue(ring.getHoldStatus() == SwashplateBlockEntity.HoldStatus.NO_CRAFT, "and say that there is none");
            helper.assertTrue(Math.abs(Math.toDegrees(ring.targetTilt().z) + 10.0) < 1.0e-6, "a full signal on the north side asks for 10 degrees north, " + ring.targetTilt());
            final CompoundTag tag = ring.saveWithoutMetadata(helper.getLevel().registryAccess());
            final net.minecraft.nbt.ListTag held = new net.minecraft.nbt.ListTag();
            held.add(net.minecraft.nbt.DoubleTag.valueOf(1.5));
            held.add(net.minecraft.nbt.DoubleTag.valueOf(0.0));
            held.add(net.minecraft.nbt.DoubleTag.valueOf(-2.0));
            tag.put("HeldCyclic", held);
            final SwashplateBlockEntity copy = new SwashplateBlockEntity(ring.getType(), helper.absolutePos(pos), ring.getBlockState());
            copy.loadWithComponents(tag, helper.getLevel().registryAccess());
            final CompoundTag again = copy.saveWithoutMetadata(helper.getLevel().registryAccess());
            helper.assertTrue(copy.isHoldingAngle() && held.equals(again.get("HeldCyclic")), "the pitch it holds should be saved, " + again);
        }).thenSucceed();
    }
}
