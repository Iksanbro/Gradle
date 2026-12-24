package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.index.SimBlocks;
import io.github.iksanbro.aeroswashplate.AeroConfig;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.List;
import java.util.Locale;

/**
 * In-world tests with the real Create, Sable, Simulated and Aeronautics mods: the rotor mount on the ground, by itself.
 * Run with {@code ./gradlew runGameTestServer} (see README).
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RotorGameTests {
    private static final String EMPTY = "empty";

    private RotorGameTests() {
    }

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

    /**
     * A shaft from a motor below runs straight through the mount and turns the rotor with it, as fast as Create turns a
     * shaft, without overstressing anything. Blades nobody pitches make no thrust. An empty hand puts them back.
     */
    @GameTest(template = EMPTY, timeoutTicks = 500)
    public static void theShaftTurnsTheRotor(final GameTestHelper helper) {
        final BlockPos motor = new BlockPos(4, 1, 4);
        final BlockPos mount = motor.above(2);
        final BlockPos above = mount.above();
        helper.setBlock(motor.above(), AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(mount, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        helper.setBlock(above, AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 2; r++) {
                helper.setBlock(mount.relative(side, r), LinkageGameTests.sail());
            }
        }

        helper.startSequence()
                // the shaft starting to turn assembles the rotor
                .thenExecuteAfter(2, () -> LinkageGameTests.addMotor(helper, motor, 64))
                .thenExecuteAfter(100, () -> {
                    turns(helper, motor, mount, above, 64);
                    ((CreativeMotorBlockEntity) helper.getBlockEntity(motor)).getBehaviour(ScrollValueBehaviour.TYPE).setValue(256);
                })
                .thenExecuteAfter(100, () -> {
                    turns(helper, motor, mount, above, 256);
                    ((RotorMountBlockEntity) helper.getBlockEntity(mount)).assembleNextTick = true;
                })
                .thenExecuteAfter(5, () -> {
                    final RotorMountBlockEntity be = helper.getBlockEntity(mount);
                    helper.assertTrue(!be.isAssembled(), "the rotor should be taken apart");
                    for (final Direction side : Direction.Plane.HORIZONTAL) {
                        for (int r = 1; r <= 2; r++) {
                            helper.assertBlockPresent(SimBlocks.WHITE_SYMMETRIC_SAIL.get(), mount.relative(side, r));
                        }
                    }
                    helper.assertTrue(helper.getEntities(EntityType.ITEM).isEmpty(), "nothing should drop, " + helper.getEntities(EntityType.ITEM));
                })
                .thenSucceed();
    }

    private static void turns(final GameTestHelper helper, final BlockPos motorPos, final BlockPos mount, final BlockPos above, final int rpm) {
        final RotorMountBlockEntity be = helper.getBlockEntity(mount);
        final KineticBlockEntity motor = helper.getBlockEntity(motorPos);
        final KineticBlockEntity shaft = helper.getBlockEntity(above);
        final int blades = be.getHub() != null ? be.getHub().getHinges().size() : 0;
        final String info = String.format(Locale.ROOT, "assembled=%s speed=%.1f rpm=%.2f above=%.1f overstressed=%s/%s blades=%d sails=%d thrust=%.3f",
                be.isAssembled(), be.getSpeed(), be.getRotorRpm(), shaft.getSpeed(), be.isOverStressed(), motor.isOverStressed(), blades,
                be.getWorkingSails(), be.getRotorThrust());
        AeroSwashplate.LOGGER.info("[gametest] the shaft turns the rotor: {}", info);
        helper.assertTrue(be.isAssembled() && blades == 4, "the rotor should be assembled with four blades, " + info);
        helper.assertTrue(!be.isOverStressed() && !motor.isOverStressed(), "nothing should be overstressed, " + info);
        helper.assertTrue(Math.abs(be.getSpeed()) == rpm && shaft.getSpeed() == be.getSpeed(), "the shaft should run through the mount, " + info);
        helper.assertTrue(Math.abs(be.getRotorRpm() - be.getSpeed()) < 0.02 * rpm, "the rotor should turn with the shaft, " + info);
        helper.assertTrue(be.getWorkingSails() == 8 && Math.abs(be.getRotorThrust()) < 0.01, "flat blades should turn and not push, " + info);
    }

    /**
     * The thrust ring gives the thrust, the tilt ring steers it: the ring leans to the powered side, the blades have less
     * pitch there and more on the other, and the thrust leans to the powered side by as much as the ring.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void theRingsSteerTheThrust(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final BlockPos motor = new BlockPos(4, 1, 4);
        final BlockPos mount = HighSpeedGameTests.buildRotor(helper, level, helper.absolutePos(motor.above()));
        LinkageGameTests.addMotor(helper, motor, 64);

        helper.startSequence()
                .thenExecuteAfter(100, () -> {
                    final RotorMountBlockEntity be = (RotorMountBlockEntity) level.getBlockEntity(mount);
                    final String info = describe(be);
                    AeroSwashplate.LOGGER.info("[gametest] the rings steer the thrust, level: {}", info);
                    // full signal, 10 degrees: as strong as a propeller with as many sails
                    final double propeller = AeroConfig.propellerStrength() * Math.pow(12, 1.5) * 64 * be.getAirDensity();
                    helper.assertTrue(Math.abs(be.getRotorThrust() - propeller) < 0.005 * propeller, "12 sails should push with " + propeller + ", " + info);
                    helper.assertTrue(be.getThrustTiltDegrees() < 0.05 && be.getCyclicSide() == null, "with a level ring the thrust should go along the mast, " + info);
                    level.setBlock(helper.absolutePos(motor.above().north()), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
                })
                .thenExecuteAfter(40, () -> {
                    final RotorMountBlockEntity be = (RotorMountBlockEntity) level.getBlockEntity(mount);
                    final String info = describe(be);
                    AeroSwashplate.LOGGER.info("[gametest] the rings steer the thrust, tilted: {}", info);
                    // signal 15 on one face of four: half of the 10 degrees
                    helper.assertTrue(be.getCyclicSide() == Direction.SOUTH && Math.abs(be.getCyclicPitchDegrees() - 5.0) < 0.1,
                            "there should be 5 degrees more pitch on the south side, " + info);
                    helper.assertTrue(be.getThrustTiltSide() == Direction.NORTH && Math.abs(be.getThrustTiltDegrees() - 5.0) < 0.2,
                            "the thrust should lean to the north by 5 degrees, " + info);
                })
                .thenSucceed();
    }

    /**
     * Breaking the turning hub (it is part of the rotor) breaks the mount and drops it, once. The blade stays a blade.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void breakingTheHubDropsTheMount(final GameTestHelper helper) {
        final BlockPos mount = new BlockPos(4, 3, 4);
        helper.setBlock(mount, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        helper.setBlock(mount.east(), LinkageGameTests.sail());
        final RotorMountBlockEntity be = helper.getBlockEntity(mount);
        be.assembleNextTick = true;

        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(be.isAssembled() && be.getPlatePos() != null, "the rotor should be assembled");
                    helper.assertTrue(helper.getLevel().getBlockState(be.getPlatePos()).is(AeroRegistry.ROTOR_MOUNT_HUB.get()), "the hub should be in the rotor");
                    helper.getLevel().destroyBlock(be.getPlatePos(), true);
                })
                .thenExecuteAfter(5, () -> {
                    helper.assertBlockNotPresent(AeroRegistry.ROTOR_MOUNT.get(), mount);
                    final List<ItemEntity> items = helper.getEntities(EntityType.ITEM);
                    helper.assertTrue(items.size() == 1 && items.get(0).getItem().is(AeroRegistry.ROTOR_MOUNT_ITEM.get()) && items.get(0).getItem().getCount() == 1,
                            "exactly one rotor mount should drop, got " + items.stream().map(item -> item.getItem().toString()).toList());
                })
                .thenSucceed();
    }

    private static String describe(final RotorMountBlockEntity be) {
        return String.format(Locale.ROOT, "rpm=%.1f thrust=%.2f cyclic=%.3f deg (%s) thrustTilt=%.3f deg (%s) sails=%d air=%.4f",
                be.getRotorRpm(), be.getRotorThrust(), be.getCyclicPitchDegrees(), be.getCyclicSide(), be.getThrustTiltDegrees(),
                be.getThrustTiltSide(), be.getWorkingSails(), be.getAirDensity());
    }

    private static void assertNear(final GameTestHelper helper, final double actual, final double expected, final String what) {
        helper.assertTrue(Math.abs(actual - expected) < 0.05,
                String.format(Locale.ROOT, "%s: expected %.3f, got %.3f", what, expected, actual));
    }
}
