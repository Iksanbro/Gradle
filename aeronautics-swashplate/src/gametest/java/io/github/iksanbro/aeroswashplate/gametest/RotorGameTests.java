package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.compact.CompactRotorBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.pitch.BladePitchBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.rotor.SwivelPropellerBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateState;
import io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

/**
 * In-world tests with the real Create, Sable, Simulated and Aeronautics mods.
 * Run with {@code ./gradlew runGameTestServer} (see README).
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RotorGameTests {
    private static final String EMPTY = "empty";

    private RotorGameTests() {
    }

    // --------------------------------------------------------------------------------------------------------------

    @GameTest(template = EMPTY)
    public static void swashplateMixesRedstone(final GameTestHelper helper) {
        final BlockPos pos = new BlockPos(4, 2, 4);
        helper.setBlock(pos, AeroRegistry.SWASHPLATE.get().defaultBlockState()
                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(pos.north(), Blocks.REDSTONE_BLOCK);

        helper.succeedWhen(() -> {
            final SwashplateBlockEntity swashplate = helper.getBlockEntity(pos);
            final SwashplateState state = swashplate.getState();
            // 4 servos, range 10 degrees, only the north face powered: the plate leans to the north, less pitch there
            assertNear(helper, state.collectiveDeg(), 2.5, "collective");
            assertNear(helper, state.pitchAt(new Vector3d(0, 0, -1)), -2.5, "pitch at north");
            assertNear(helper, state.pitchAt(new Vector3d(0, 0, 1)), 7.5, "pitch at south");
            assertNear(helper, state.pitchAt(new Vector3d(1, 0, 0)), 2.5, "pitch at east");
        });
    }

    // --------------------------------------------------------------------------------------------------------------

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void rotorSpinsAndMakesThrust(final GameTestHelper helper) {
        final BlockPos bearing = new BlockPos(4, 2, 4);
        buildRotor(helper, bearing);

        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    final SwivelPropellerBearingBlockEntity be = helper.getBlockEntity(bearing);
                    helper.assertTrue(be.isAssembled() && be.getSubLevelID() != null, "rotor should be assembled");
                    // symmetric sails push only with pitch: set like a fixed-pitch propeller
                    be.setSailPitch(10);
                    // drive the bearing cogwheel only now: Simulated would otherwise assemble the drive into the rotor
                    addDrive(helper, bearing, 64);
                })
                .thenExecuteAfter(120, () -> {
                    final SwivelPropellerBearingBlockEntity be = helper.getBlockEntity(bearing);
                    final String info = String.format(Locale.ROOT, "rpm=%.1f thrust=%.1f sails=%d",
                            be.getRotorRpm(), be.getRotorThrust(), be.getWorkingSails());
                    AeroSwashplate.LOGGER.info("[gametest] rotorSpinsAndMakesThrust: {}", info);

                    helper.assertTrue(Math.abs(Math.abs(be.getRotorRpm()) - 64) < 4, "rotor should spin with the cogwheel, " + info);
                    helper.assertTrue(be.getWorkingSails() == 8, "all 8 sails should work, " + info);
                    helper.assertTrue(be.getRotorThrust() > 50, "rotor should make thrust, " + info);
                })
                .thenSucceed();
    }

    // --------------------------------------------------------------------------------------------------------------

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void swashplateDrivesBladePitchBearing(final GameTestHelper helper) {
        final BlockPos swashplate = new BlockPos(4, 2, 4);
        final BlockPos bearing = swashplate.above();
        // a two block mast, so that the blades pass above the drive cogwheel next to the bearing
        final BlockPos mast = bearing.above();
        final BlockPos hub = mast.above();

        helper.setBlock(swashplate, AeroRegistry.SWASHPLATE.get().defaultBlockState()
                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(swashplate.north(), Blocks.REDSTONE_BLOCK);

        helper.setBlock(bearing, AeroRegistry.SWIVEL_PROPELLER_BEARING.get().defaultBlockState()
                .setValue(SwivelBearingBlock.FACING, Direction.UP));
        helper.setBlock(mast, Blocks.OAK_PLANKS);
        helper.setBlock(hub, Blocks.OAK_PLANKS);
        // blade on the east: pitch bearing facing along the blade, then the sail
        helper.setBlock(hub.east(), AeroRegistry.BLADE_PITCH_BEARING.get().defaultBlockState()
                .setValue(SwivelBearingBlock.FACING, Direction.EAST));
        helper.setBlock(hub.east(2), sail());
        helper.setBlock(hub.west(), sail());
        // like a player would: super glue the hub, the pitch bearing and the blade together
        final BlockPos glueMin = helper.absolutePos(mast.west());
        final BlockPos glueMax = helper.absolutePos(hub.east(2));
        helper.getLevel().addFreshEntity(new SuperGlueEntity(helper.getLevel(),
                new AABB(Vec3.atLowerCornerOf(glueMin), Vec3.atLowerCornerOf(glueMax).add(1, 1, 1))));

        final SwivelPropellerBearingBlockEntity rotorBearing = helper.getBlockEntity(bearing);
        rotorBearing.assembleNextTick = true;

        final AtomicReference<BladePitchBearingBlockEntity> pitch = new AtomicReference<>();

        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(rotorBearing.isAssembled(), "rotor should be assembled");
                    final BladePitchBearingBlockEntity found = findPitchBearing(helper, rotorBearing);
                    helper.assertTrue(found != null, "the blade pitch bearing should be on the rotor");
                    // assembled together with the rotor, no cogwheel needed
                    helper.assertTrue(found.isAssembled(), "the blade should be assembled with the rotor");
                    pitch.set(found);
                })
                .thenExecuteAfter(10, () -> {
                    final BladePitchBearingBlockEntity be = pitch.get();
                    helper.assertTrue(be.isAssembled(), "the blade should stay assembled");
                    helper.assertTrue(be.isDrivenBySwashplate(), "the pitch bearing should follow the swashplate");
                    // one glue region over the whole rotor: the blade takes only its sail, the hub stays on the rotor
                    final SubLevelContainer container = SubLevelContainer.getContainer(helper.getLevel());
                    final ServerSubLevel rotorPlot = (ServerSubLevel) container.getSubLevel(rotorBearing.getSubLevelID());
                    final ServerSubLevel bladePlot = (ServerSubLevel) container.getSubLevel(be.getSubLevelID());
                    helper.assertTrue(rotorPlot.getPlot().getLiftProviders().size() == 1 && bladePlot.getPlot().getLiftProviders().size() == 1,
                            "one sail on the rotor and one on the blade, got " + rotorPlot.getPlot().getLiftProviders().size()
                                    + " and " + bladePlot.getPlot().getLiftProviders().size());

                    // Only the north face is powered: pitch(d) = 2.5 - 5 * (d . north) for a blade in direction d.
                    // The blade sits east of the hub; its measured direction is used as the rotor may have settled a bit.
                    final SubLevel rotorLevel = SubLevelContainer.getContainer(helper.getLevel()).getSubLevel(rotorBearing.getSubLevelID());
                    final Vector3d root = rotorLevel.logicalPose().transformPosition(new Vector3d(
                            be.getBlockPos().getX() + 0.5, be.getBlockPos().getY() + 0.5, be.getBlockPos().getZ() + 0.5));
                    final Vec3 hubCenter = helper.absolutePos(bearing).getCenter();
                    final Vector3d radial = new Vector3d(root.x - hubCenter.x, 0, root.z - hubCenter.z).normalize();
                    helper.assertTrue(radial.x > 0.8, "the blade should be east of the hub, " + radial);
                    final double expected = 2.5 - 5.0 * -radial.z;

                    final double target = ((SwivelBearingBlockEntityAccessor) be).aeroswashplate$getTargetAngle();
                    AeroSwashplate.LOGGER.info("[gametest] swashplateDrivesBladePitchBearing: target={} expected={}", target, expected);
                    assertNear(helper, rotorBearing.commandedPitchDegrees(root, 0.0), expected, "commanded pitch of the blade");
                    // the servo target is evaluated a tick ahead, the rotor is locked so it barely moves
                    assertNear(helper, target, expected, "pitch bearing target angle");

                    // the virtual pitch for a sail north of the hub
                    final Vector3d north = new Vector3d(helper.absolutePos(hub.north(2)).getCenter().x,
                            helper.absolutePos(hub.north(2)).getCenter().y, helper.absolutePos(hub.north(2)).getCenter().z);
                    assertNear(helper, rotorBearing.commandedPitchDegrees(north, 0.0), -2.5, "pitch at north");

                    // now spin it up
                    addDrive(helper, bearing, 64);
                })
                .thenExecuteAfter(80, () -> {
                    final BladePitchBearingBlockEntity be = pitch.get();
                    final double target = ((SwivelBearingBlockEntityAccessor) be).aeroswashplate$getTargetAngle();
                    final String info = String.format(Locale.ROOT, "rpm=%.1f thrust=%.1f sails=%d pitch=%.2f",
                            rotorBearing.getRotorRpm(), rotorBearing.getRotorThrust(), rotorBearing.getWorkingSails(), target);
                    AeroSwashplate.LOGGER.info("[gametest] swashplateDrivesBladePitchBearing (spinning): {}", info);

                    helper.assertTrue(Math.abs(Math.abs(rotorBearing.getRotorRpm()) - 64) < 4, "rotor should spin, " + info);
                    helper.assertTrue(be.isAssembled() && be.isDrivenBySwashplate(), "the blade should keep following the swashplate, " + info);
                    // the cyclic pitch goes around between 2.5 - 5 and 2.5 + 5 degrees; the bearing turns its blade by that
                    // or by the opposite, depending on the way it faces the blade (see pitchBearingSign)
                    helper.assertTrue(Math.abs(target) < 7.6, "pitch out of the cyclic range, " + info);
                    // the blade on its pitch bearing and the virtual pitch of the other sail both show up as cyclic pitch
                    final String cyclic = describe(rotorBearing);
                    AeroSwashplate.LOGGER.info("[gametest] swashplateDrivesBladePitchBearing (cyclic): {}", cyclic);
                    helper.assertTrue(rotorBearing.getCyclicSide() == Direction.SOUTH
                            && Math.abs(rotorBearing.getCyclicPitchDegrees() - 5.0) < 1.5, "cyclic pitch of the blades, " + cyclic);
                    helper.assertTrue(rotorBearing.getWorkingSails() == 2 && rotorBearing.getRotorThrust() > 0, "both sails should work, " + info);
                })
                .thenSucceed();
    }

    // --------------------------------------------------------------------------------------------------------------

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void breakingThePlateDropsTheBearing(final GameTestHelper helper) {
        final BlockPos bearing = new BlockPos(4, 2, 4);
        helper.setBlock(bearing, AeroRegistry.SWIVEL_PROPELLER_BEARING.get().defaultBlockState()
                .setValue(SwivelBearingBlock.FACING, Direction.UP));
        helper.setBlock(bearing.above(), Blocks.OAK_PLANKS);
        final SwivelPropellerBearingBlockEntity be = helper.getBlockEntity(bearing);
        be.assembleNextTick = true;

        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(be.isAssembled() && be.getPlatePos() != null, "bearing should be assembled");
                    helper.getLevel().destroyBlock(be.getPlatePos(), true);
                })
                .thenExecuteAfter(5, () -> {
                    helper.assertBlockNotPresent(AeroRegistry.SWIVEL_PROPELLER_BEARING.get(), bearing);

                    final List<? extends ItemEntity> items = helper.getLevel().getEntities(EntityType.ITEM, e -> true);
                    final ResourceLocation swivel = ResourceLocation.fromNamespaceAndPath("simulated", "swivel_bearing");
                    final long ours = items.stream().filter(e -> e.getItem().is(AeroRegistry.SWIVEL_PROPELLER_BEARING_ITEM.get())).count();
                    final long plain = items.stream().filter(e -> BuiltInRegistries.ITEM.getKey(e.getItem().getItem()).equals(swivel)).count();
                    helper.assertTrue(ours == 1, "the propeller bearing should drop itself once, got " + ours);
                    helper.assertTrue(plain == 0, "the link plate must not drop a swivel bearing, got " + plain);
                })
                .thenSucceed();
    }


    /**
     * Raising the collective on the swashplate behind the bearing increases the thrust of the whole rotor.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void collectivePitchRaisesThrust(final GameTestHelper helper) {
        final BlockPos swashplatePos = new BlockPos(4, 2, 4);
        final BlockPos bearing = swashplatePos.above();
        helper.setBlock(swashplatePos, AeroRegistry.SWASHPLATE.get().defaultBlockState()
                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        buildRotor(helper, bearing);
        final double[] neutral = new double[1];

        helper.startSequence()
                .thenExecuteAfter(5, () -> addDrive(helper, bearing, 64))
                .thenExecuteAfter(100, () -> {
                    final SwivelPropellerBearingBlockEntity be = helper.getBlockEntity(bearing);
                    neutral[0] = be.getRotorThrust();
                    helper.assertTrue(Math.abs(neutral[0]) < 5, "flat symmetric sails should make no thrust without pitch, " + neutral[0]);

                    // full collective (pitch range 10 degrees) from a single redstone block
                    final SwashplateBlockEntity swashplate = helper.getBlockEntity(swashplatePos);
                    swashplate.forEachBehaviour(behaviour -> {
                        if (behaviour instanceof final ScrollOptionBehaviour<?> option
                                && option.get() instanceof SwashplateBlockEntity.MixingMode) {
                            option.setValue(SwashplateBlockEntity.MixingMode.COLLECTIVE_ONLY.ordinal());
                        }
                    });
                    helper.setBlock(swashplatePos.west(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(40, () -> {
                    final SwivelPropellerBearingBlockEntity be = helper.getBlockEntity(bearing);
                    final SwashplateBlockEntity swashplate = helper.getBlockEntity(swashplatePos);
                    assertNear(helper, swashplate.getState().collectiveDeg(), 10.0, "collective");

                    final double raised = be.getRotorThrust();
                    AeroSwashplate.LOGGER.info("[gametest] collectivePitchRaisesThrust: neutral={} raised={}", neutral[0], raised);
                    helper.assertTrue(raised > 50,
                            String.format(Locale.ROOT, "collective should raise the thrust, %.1f -> %.1f", neutral[0], raised));
                })
                .thenSucceed();
    }

    /**
     * Cyclic pitch steers the thrust: with only the north servo up the blades on the north side of the disk get more
     * pitch, flap up there, and the rotor disk with its thrust tilts towards the south. The aircraft does not have to
     * tilt for that.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void cyclicPitchTiltsTheThrust(final GameTestHelper helper) {
        final BlockPos swashplatePos = new BlockPos(4, 2, 4);
        final BlockPos bearing = swashplatePos.above();
        helper.setBlock(swashplatePos, AeroRegistry.SWASHPLATE.get().defaultBlockState()
                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        buildRotor(helper, bearing);
        ((SwivelPropellerBearingBlockEntity) helper.getBlockEntity(bearing)).setSailPitch(10);

        helper.startSequence()
                // the rotor turns clockwise seen from below, so with the default thrust direction it pulls upwards
                .thenExecuteAfter(5, () -> addDrive(helper, bearing, -64))
                .thenExecuteAfter(60, () -> {
                    final SwivelPropellerBearingBlockEntity be = helper.getBlockEntity(bearing);
                    helper.assertTrue(be.getRotorRpm() > 56, "the rotor should turn right-handed about up, " + be.getRotorRpm());
                    helper.assertTrue(be.getThrustTiltDegrees() < 0.5 && be.getCyclicSide() == null,
                            "without cyclic the thrust should go along the axis, " + describe(be));
                    helper.setBlock(swashplatePos.north(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(20, () -> {
                    final SwivelPropellerBearingBlockEntity be = helper.getBlockEntity(bearing);
                    final String info = describe(be);
                    AeroSwashplate.LOGGER.info("[gametest] cyclicPitchTiltsTheThrust: {}", info);
                    // signal 15 on one face with a pitch range of 10: 5 degrees of cyclic pitch
                    // the plate leans towards the powered north face: least pitch there, the thrust tilts to the north
                    helper.assertTrue(be.getCyclicSide() == Direction.SOUTH, "most pitch should be on the south side, " + info);
                    helper.assertTrue(Math.abs(be.getCyclicPitchDegrees() - 5.0) < 0.5, "cyclic pitch should be 5 degrees, " + info);
                    helper.assertTrue(be.getThrustTiltSide() == Direction.NORTH, "the thrust should tilt to the north, " + info);
                    helper.assertTrue(Math.abs(be.getThrustTiltDegrees() - 5.0) < 1.0, "the thrust should tilt by 5 degrees, " + info);
                    helper.assertTrue(be.getRotorThrust() > 300, "the rotor should keep its thrust, " + info);
                })
                .thenSucceed();
    }

    /**
     * Compact rotor bearing: a shaft from a motor below runs straight through it and turns the rotor with it; the shaft
     * on one side of the bearing gets the rotation inside the rotor; the sails make thrust.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void compactBearingTurnsWithItsShaft(final GameTestHelper helper) {
        final BlockPos bearing = new BlockPos(4, 3, 4);
        final BlockPos shaftAbove = bearing.above();
        helper.setBlock(bearing, AeroRegistry.COMPACT_ROTOR_BEARING.get().defaultBlockState()
                .setValue(SwivelBearingBlock.FACING, Direction.UP));
        helper.setBlock(shaftAbove, AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        ((CompactRotorBearingBlockEntity) helper.getBlockEntity(bearing)).setSailPitch(10);

        // sails on two sides; a shaft (axis along the blade) and a sail on the east; a blade pitch bearing facing out
        // and its sail on the west
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            if (side == Direction.EAST) {
                helper.setBlock(bearing.east(), AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.X));
            } else if (side == Direction.WEST) {
                helper.setBlock(bearing.west(), AeroRegistry.BLADE_PITCH_BEARING.get().defaultBlockState()
                        .setValue(SwivelBearingBlock.FACING, Direction.WEST));
            } else {
                helper.setBlock(bearing.relative(side), sail());
            }
            helper.setBlock(bearing.relative(side, 2), sail());
        }
        helper.getLevel().addFreshEntity(new SuperGlueEntity(helper.getLevel(), new AABB(
                Vec3.atLowerCornerOf(helper.absolutePos(bearing.east())), Vec3.atLowerCornerOf(helper.absolutePos(bearing.east(2))).add(1, 1, 1))));
        helper.getLevel().addFreshEntity(new SuperGlueEntity(helper.getLevel(), new AABB(
                Vec3.atLowerCornerOf(helper.absolutePos(bearing.west(2))), Vec3.atLowerCornerOf(helper.absolutePos(bearing.west())).add(1, 1, 1))));

        helper.startSequence()
                // a motor below: the shaft starting to turn assembles the rotor
                .thenExecuteAfter(2, () -> {
                    helper.setBlock(bearing.below(), AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
                    helper.setBlock(bearing.below(2), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP));
                    final SmartBlockEntity motor = helper.getBlockEntity(bearing.below(2));
                    motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(64);
                })
                .thenExecuteAfter(100, () -> {
                    final CompactRotorBearingBlockEntity be = helper.getBlockEntity(bearing);
                    final KineticBlockEntity above = helper.getBlockEntity(shaftAbove);
                    final KineticBlockEntity sideShaft = findInRotor(helper, be, KineticBlockEntity.class,
                            blockEntity -> blockEntity.getBlockState().is(AllBlocks.SHAFT.get()));
                    final BladePitchBearingBlockEntity pitch = findPitchBearing(helper, be);
                    final String info = String.format(Locale.ROOT, "assembled=%s speed=%.1f rpm=%.1f above=%.1f side=%s pitch=%s thrust=%.1f sails=%d",
                            be.isAssembled(), be.getSpeed(), be.getRotorRpm(), above.getSpeed(),
                            sideShaft == null ? "none" : String.format(Locale.ROOT, "%.1f", sideShaft.getSpeed()),
                            pitch == null ? "none" : String.format(Locale.ROOT, "%s/%.1f", pitch.isAssembled(), pitch.getSpeed()),
                            be.getRotorThrust(), be.getWorkingSails());
                    AeroSwashplate.LOGGER.info("[gametest] compactBearingTurnsWithItsShaft: {}", info);

                    helper.assertTrue(be.isAssembled(), "the rotor should be assembled, " + info);
                    helper.assertTrue(Math.abs(be.getSpeed()) == 64, "the bearing should get the shaft speed, " + info);
                    helper.assertTrue(above.getSpeed() == be.getSpeed(), "the shaft should run through the bearing, " + info);
                    helper.assertTrue(Math.abs(be.getRotorRpm() - be.getSpeed()) < 4, "the rotor should turn with the shaft, " + info);
                    helper.assertTrue(sideShaft != null && Math.abs(sideShaft.getSpeed()) == 64,
                            "the side of the bearing should turn the shaft in the rotor, " + info);
                    helper.assertTrue(pitch != null && pitch.isAssembled() && Math.abs(pitch.getSpeed()) == 64,
                            "the blade pitch bearing should be assembled and get the rotation through its back, " + info);
                    helper.assertTrue(Math.abs(pitch.getTrimDegrees()) < 0.01, "the blade pitch should not be wound by the shaft, " + info);
                    helper.assertTrue(be.getWorkingSails() == 6 && be.getRotorThrust() > 200, "the sails should make thrust, " + info);
                })
                .thenSucceed();
    }

    /**
     * A swashplate on the shaft of a compact rotor bearing (the shaft runs through the swashplate too).
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void compactBearingWithSwashplate(final GameTestHelper helper) {
        final BlockPos swashplatePos = new BlockPos(4, 2, 4);
        final BlockPos bearing = swashplatePos.above();
        helper.setBlock(swashplatePos, AeroRegistry.SWASHPLATE.get().defaultBlockState()
                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(bearing, AeroRegistry.COMPACT_ROTOR_BEARING.get().defaultBlockState()
                .setValue(SwivelBearingBlock.FACING, Direction.UP));
        ((CompactRotorBearingBlockEntity) helper.getBlockEntity(bearing)).setSailPitch(10);
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 2; r++) {
                helper.setBlock(bearing.relative(side, r), sail());
            }
        }

        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    helper.setBlock(swashplatePos.below(), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP));
                    final SmartBlockEntity motor = helper.getBlockEntity(swashplatePos.below());
                    motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(64);
                })
                .thenExecuteAfter(60, () -> helper.setBlock(swashplatePos.north(), Blocks.REDSTONE_BLOCK))
                .thenExecuteAfter(30, () -> {
                    final CompactRotorBearingBlockEntity be = helper.getBlockEntity(bearing);
                    final String info = describe(be) + String.format(Locale.ROOT, " rpm=%.1f", be.getRotorRpm());
                    AeroSwashplate.LOGGER.info("[gametest] compactBearingWithSwashplate: {}", info);
                    helper.assertTrue(be.isAssembled() && Math.abs(Math.abs(be.getRotorRpm()) - 64) < 4, "the rotor should turn, " + info);
                    helper.assertTrue(be.getSwashplate() != null, "the swashplate should be found on the shaft, " + info);
                    // the plate leans towards the powered north face, and the thrust with it
                    helper.assertTrue(be.getCyclicSide() == Direction.SOUTH && be.getThrustTiltSide() == Direction.NORTH
                            && Math.abs(be.getThrustTiltDegrees() - 5.0) < 1.0, "the cyclic pitch should tilt the thrust, " + info);

                    // an empty hand disassembles it again
                    be.assembleNextTick = true;
                })
                .thenExecuteAfter(5, () -> {
                    final CompactRotorBearingBlockEntity be = helper.getBlockEntity(bearing);
                    helper.assertTrue(!be.isAssembled(), "the rotor should be disassembled");
                    for (final Direction side : Direction.Plane.HORIZONTAL) {
                        for (int r = 1; r <= 2; r++) {
                            helper.assertBlockPresent(dev.simulated_team.simulated.index.SimBlocks.WHITE_SYMMETRIC_SAIL.get(), bearing.relative(side, r));
                        }
                    }
                })
                .thenSucceed();
    }

    /**
     * The rotor of a compact bearing keeps up with the fastest shaft Create allows, without overstressing or breaking
     * anything.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void compactBearingFollowsFastShafts(final GameTestHelper helper) {
        final BlockPos bearing = new BlockPos(4, 3, 4);
        helper.setBlock(bearing, AeroRegistry.COMPACT_ROTOR_BEARING.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 2; r++) {
                helper.setBlock(bearing.relative(side, r), sail());
            }
        }
        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    helper.setBlock(bearing.below(), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP));
                    final SmartBlockEntity motor = helper.getBlockEntity(bearing.below());
                    motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(256);
                })
                .thenExecuteAfter(100, () -> {
                    helper.assertBlockPresent(AllBlocks.CREATIVE_MOTOR.get(), bearing.below());
                    helper.assertBlockPresent(AeroRegistry.COMPACT_ROTOR_BEARING.get(), bearing);
                    final CompactRotorBearingBlockEntity be = helper.getBlockEntity(bearing);
                    final KineticBlockEntity motor = helper.getBlockEntity(bearing.below());
                    final String info = String.format(Locale.ROOT, "speed=%.1f rpm=%.1f overstressed=%s/%s thrust=%.1f",
                            be.getSpeed(), be.getRotorRpm(), be.isOverStressed(), motor.isOverStressed(), be.getRotorThrust());
                    AeroSwashplate.LOGGER.info("[gametest] compactBearingFollowsFastShafts: {}", info);
                    helper.assertTrue(!be.isOverStressed() && !motor.isOverStressed(), "nothing should be overstressed, " + info);
                    helper.assertTrue(Math.abs(be.getRotorRpm() - be.getSpeed()) < 8, "the rotor should keep up with the shaft, " + info);
                })
                .thenSucceed();
    }

    /**
     * Breaking the turning hub of a compact bearing (it is part of the rotor) breaks the bearing and drops it, once.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void breakingTheCompactHubDropsTheBearing(final GameTestHelper helper) {
        final BlockPos bearing = new BlockPos(4, 3, 4);
        helper.setBlock(bearing, AeroRegistry.COMPACT_ROTOR_BEARING.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        helper.setBlock(bearing.east(), sail());
        final CompactRotorBearingBlockEntity be = helper.getBlockEntity(bearing);
        be.assembleNextTick = true;

        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(be.isAssembled() && be.getPlatePos() != null, "the rotor should be assembled");
                    helper.assertTrue(helper.getLevel().getBlockState(be.getPlatePos()).is(AeroRegistry.COMPACT_ROTOR_HUB.get()),
                            "the hub should be in the rotor");
                    helper.getLevel().destroyBlock(be.getPlatePos(), true);
                })
                .thenExecuteAfter(5, () -> {
                    helper.assertBlockNotPresent(AeroRegistry.COMPACT_ROTOR_BEARING.get(), bearing);
                    final List<ItemEntity> items = helper.getEntities(EntityType.ITEM);
                    final long ours = items.stream().filter(e -> e.getItem().is(AeroRegistry.COMPACT_ROTOR_BEARING_ITEM.get())).count();
                    final long others = items.stream().filter(e -> !e.getItem().is(AeroRegistry.COMPACT_ROTOR_BEARING_ITEM.get())
                            && !e.getItem().is(dev.simulated_team.simulated.index.SimBlocks.WHITE_SYMMETRIC_SAIL.get().asItem())).count();
                    helper.assertTrue(ours == 1 && others == 0, "exactly one compact bearing should drop, got " + ours + " and " + others + " others");
                })
                .thenSucceed();
    }

    private static <T extends BlockEntity> T findInRotor(final GameTestHelper helper, final SwivelPropellerBearingBlockEntity bearing,
                                                       final Class<T> type, final java.util.function.Predicate<T> filter) {
        if (bearing.getSubLevelID() == null
                || !(SubLevelContainer.getContainer(helper.getLevel()).getSubLevel(bearing.getSubLevelID()) instanceof final ServerSubLevel rotor)) {
            return null;
        }
        for (final PlotChunkHolder holder : rotor.getPlot().getLoadedChunks()) {
            for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                if (type.isInstance(blockEntity) && filter.test(type.cast(blockEntity))) {
                    return type.cast(blockEntity);
                }
            }
        }
        return null;
    }

    private static String describe(final SwivelPropellerBearingBlockEntity be) {
        return String.format(Locale.ROOT, "thrust=%.1f cyclic=%.2f deg (%s) thrustTilt=%.2f deg (%s) moment=%.1f (%s)",
                be.getRotorThrust(), be.getCyclicPitchDegrees(), be.getCyclicSide(), be.getThrustTiltDegrees(),
                be.getThrustTiltSide(), be.getTiltMoment(), be.getTiltSide());
    }

    // --------------------------------------------------------------------------------------------------------------

    /**
     * A symmetric sail lying flat (its normal up): the only sail that works as a blade
     */
    private static BlockState sail() {
        return dev.simulated_team.simulated.index.SimBlocks.WHITE_SYMMETRIC_SAIL.getDefaultState()
                .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Y);
    }

    /**
     * Bearing facing up with a plank hub and 8 flat sails (radius 1 and 2 in every horizontal direction).
     */
    private static void buildRotor(final GameTestHelper helper, final BlockPos bearing) {
        helper.setBlock(bearing, AeroRegistry.SWIVEL_PROPELLER_BEARING.get().defaultBlockState()
                .setValue(SwivelBearingBlock.FACING, Direction.UP));
        final BlockPos hub = bearing.above();
        helper.setBlock(hub, Blocks.OAK_PLANKS);
        for (final Direction direction : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 2; r++) {
                helper.setBlock(hub.relative(direction, r), sail());
            }
        }
        final SwivelPropellerBearingBlockEntity be = helper.getBlockEntity(bearing);
        be.assembleNextTick = true;
    }

    /**
     * Creative motor below a cogwheel next to the bearing, meshing with the bearing cogwheel.
     */
    private static void addDrive(final GameTestHelper helper, final BlockPos bearing, final int rpm) {
        final BlockPos cog = bearing.east();
        helper.setBlock(cog, AllBlocks.COGWHEEL.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(cog.below(), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP));
        final SmartBlockEntity motor = helper.getBlockEntity(cog.below());
        motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
    }

    private static BladePitchBearingBlockEntity findPitchBearing(final GameTestHelper helper,
                                                                 final SwivelPropellerBearingBlockEntity rotorBearing) {
        final SubLevel rotor = SubLevelContainer.getContainer(helper.getLevel()).getSubLevel(rotorBearing.getSubLevelID());
        if (!(rotor instanceof final ServerSubLevel serverRotor)) {
            return null;
        }
        for (final PlotChunkHolder holder : serverRotor.getPlot().getLoadedChunks()) {
            for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                if (blockEntity instanceof final BladePitchBearingBlockEntity pitch) {
                    return pitch;
                }
            }
        }
        return null;
    }

    private static void assertNear(final GameTestHelper helper, final double actual, final double expected, final String what) {
        helper.assertTrue(Math.abs(actual - expected) < 0.05,
                String.format(Locale.ROOT, "%s: expected %.3f, got %.3f", what, expected, actual));
    }
}
