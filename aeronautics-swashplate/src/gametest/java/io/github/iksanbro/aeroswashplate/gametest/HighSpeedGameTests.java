package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.index.SimBlocks;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlock;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkRegistry;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountHubBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.Locale;
import java.util.function.Supplier;

/**
 * Rotor mounts with blades on their bearings at the top speed of Create (256 RPM), with the physics of Sable at its
 * default two steps per tick. The light hub of a rotor mount with heavy blades hinged on it went wild at such speeds:
 * the rotor fell behind its shaft and the servo pulled it back, the blades came off their bearings.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HighSpeedGameTests {
    private static final String EMPTY = "empty";
    /**
     * A batch of their own, after the other tests: rotors this fast are the most demanding on the physics
     */
    private static final String TOP_SPEED_BATCH = "top_speed";
    /**
     * Blades of three sails: four would reach the barriers around the test
     */
    static final int BLADE_LENGTH = 3;
    private static final int RPM = 256;
    private static final int SPIN_UP = 80;
    private static final int MEASURED = 200;

    private HighSpeedGameTests() {
    }

    /**
     * Motor, rings, rotor mount and blades glued into a craft (as in the game), standing on a locked swivel bearing.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = TOP_SPEED_BATCH)
    public static void craftRotorHoldsItsBladesAtTopSpeed(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final BlockPos turntablePos = helper.absolutePos(new BlockPos(4, 1, 4));
        final BlockPos motorPos = turntablePos.above();
        level.setBlock(turntablePos, SimBlocks.SWIVEL_BEARING.getDefaultState().setValue(SwivelBearingBlock.FACING, Direction.UP), 3);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx != 0 || dz != 0) {
                    level.setBlock(motorPos.offset(dx, 0, dz), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                }
            }
        }
        level.setBlock(motorPos, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP), 3);
        final BlockPos mountPos = buildRotor(helper, level, motorPos.above());
        glue(level, motorPos.offset(-1, 0, -1), motorPos.offset(1, 0, 1));
        glue(level, motorPos, mountPos);
        glue(level, mountPos.below().north(), mountPos.below());
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            glue(level, mountPos, mountPos.relative(side, BLADE_LENGTH));
            glue(level, mountPos.relative(side, 2), mountPos.relative(side, 2).relative(side.getCounterClockWise()));
        }
        final SwivelBearingBlockEntity turntable = (SwivelBearingBlockEntity) level.getBlockEntity(turntablePos);
        // locked: the craft stays where it is
        turntable.getBehaviour(ScrollValueBehaviour.TYPE).setValue(0);
        turntable.assembleNextTick = true;

        final RotorMountBlockEntity[] mount = new RotorMountBlockEntity[1];
        measure(helper, () -> {
            if (mount[0] == null && turntable.isAssembled()
                    && SubLevelContainer.getContainer(level).getSubLevel(turntable.getSubLevelID()) instanceof final ServerSubLevel body) {
                for (final PlotChunkHolder holder : body.getPlot().getLoadedChunks()) {
                    for (final BlockEntity be : holder.getChunk().getBlockEntities().values()) {
                        if (be instanceof final RotorMountBlockEntity found) {
                            mount[0] = found;
                        } else if (be instanceof final CreativeMotorBlockEntity motor) {
                            motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(RPM);
                        }
                    }
                }
            }
            return mount[0];
        }, "craft");
    }

    /**
     * The same rotor on a mount standing on the ground.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = TOP_SPEED_BATCH)
    public static void groundRotorHoldsItsBladesAtTopSpeed(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final BlockPos motorPos = helper.absolutePos(new BlockPos(4, 1, 4));
        final BlockPos mountPos = buildRotor(helper, level, motorPos.above());
        level.setBlock(motorPos, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP), 3);
        ((CreativeMotorBlockEntity) level.getBlockEntity(motorPos)).getBehaviour(ScrollValueBehaviour.TYPE).setValue(RPM);
        measure(helper, () -> level.getBlockEntity(mountPos) instanceof final RotorMountBlockEntity found ? found : null, "ground");
    }

    /**
     * A blade that loses its link in flight stays at the pitch it has, on its bearing, whatever the ring and the other blades do then.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = TOP_SPEED_BATCH)
    public static void bladeThatLosesItsLinkKeepsItsPitch(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final BlockPos motorPos = helper.absolutePos(new BlockPos(4, 2, 4));
        level.setBlock(motorPos, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP), 3);
        final BlockPos mountPos = buildRotor(helper, level, motorPos.above());
        ((CreativeMotorBlockEntity) level.getBlockEntity(motorPos)).getBehaviour(ScrollValueBehaviour.TYPE).setValue(RPM);
        final double[] before = {Double.NaN};
        helper.runAtTickTime(SPIN_UP, () -> {
            final RotorMountHubBlockEntity hub = hubOf(helper, mountPos);
            final BladeHinge hinge = hub.getHinges().getFirst();
            before[0] = Math.toDegrees(hub.measuredAngle(hinge));
            helper.assertTrue(hinge.isDriven() && Math.abs(before[0]) > 3.0, "the raised ring should pitch the blade, it has " + before[0]);
            for (final LinkConnectorBlockEntity connector : LinkRegistry.connectors(level)) {
                final SubLevel body = Sable.HELPER.getContaining(connector);
                if (body != null && body.getUniqueId().equals(hinge.blade())) {
                    LinkManager.disconnect(connector, connector.getLinks().getFirst(), false);
                }
            }
            level.setBlock(mountPos.below().north(), Blocks.AIR.defaultBlockState(), 3);
        });
        helper.runAtTickTime(SPIN_UP + 100, () -> {
            final RotorMountHubBlockEntity hub = hubOf(helper, mountPos);
            final SubLevelContainer container = SubLevelContainer.getContainer(level);
            final SubLevel rotor = Sable.HELPER.getContaining(hub);
            for (final BladeHinge hinge : hub.getHinges()) {
                final boolean loose = hinge == hub.getHinges().getFirst();
                final double now = Math.toDegrees(hub.measuredAngle(hinge));
                final double gap = rotor.logicalPose().transformPosition(hinge.rotorAnchor())
                        .distance(container.getSubLevel(hinge.blade()).logicalPose().transformPosition(hinge.bladeAnchor()));
                final String info = String.format(Locale.ROOT, "%s blade: %.2f° before, %.2f° now, %.4f from its bearing",
                        loose ? "loose" : "linked", before[0], now, gap);
                AeroSwashplate.LOGGER.info("[gametest] top speed: {}", info);
                helper.assertTrue(hinge.isDriven() != loose && Math.abs(now - (loose ? before[0] : 0.0)) < 0.5 && gap < 0.05, info);
            }
            helper.succeed();
        });
    }

    private static RotorMountHubBlockEntity hubOf(final GameTestHelper helper, final BlockPos mountPos) {
        final RotorMountHubBlockEntity hub = helper.getLevel().getBlockEntity(mountPos) instanceof final RotorMountBlockEntity mount ? mount.getHub() : null;
        helper.assertTrue(hub != null && hub.getHinges().size() == 4, "the mount should be assembled");
        return hub;
    }

    /**
     * Tilt ring, thrust ring (raised by a redstone block next to it), rotor mount, a blade on every side with a
     * connector on its leading edge linked to the thrust ring.
     *
     * @return the position of the rotor mount
     */
    static BlockPos buildRotor(final GameTestHelper helper, final ServerLevel level, final BlockPos lowerPos) {
        final BlockPos upperPos = lowerPos.above();
        final BlockPos mountPos = upperPos.above();
        level.setBlock(lowerPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(upperPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(mountPos, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP), 3);
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= BLADE_LENGTH; r++) {
                level.setBlock(mountPos.relative(side, r), sail(), 3);
            }
            final Direction edge = side.getCounterClockWise();
            final BlockPos connectorPos = mountPos.relative(side, 2).relative(edge);
            level.setBlock(connectorPos, AeroRegistry.LINK_CONNECTOR.get().defaultBlockState().setValue(LinkConnectorBlock.FACING, edge), 3);
            helper.assertTrue(LinkManager.connect((LinkConnectorBlockEntity) level.getBlockEntity(connectorPos),
                    (UpperRingBlockEntity) level.getBlockEntity(upperPos)) == LinkManager.Result.OK, "linking " + connectorPos);
        }
        level.setBlock(upperPos.north(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        return mountPos;
    }

    /**
     * Once the mount is there, gives the rotor time to spin up, then watches every blade: the rotor keeps up with its
     * shaft, every blade stays on its bearing and, on average, at the pitch of its link.
     */
    private static void measure(final GameTestHelper helper, final Supplier<RotorMountBlockEntity> find, final String where) {
        final ServerLevel level = helper.getLevel();
        // pitch error: sum, samples, worst [deg]; gap at a bearing [blocks]; tilt of a blade off its bearing [deg]
        final double[] seen = new double[5];
        final int[] ticks = {-1};
        helper.onEachTick(() -> {
            final RotorMountBlockEntity mount = find.get();
            if (mount == null) {
                return;
            }
            if (++ticks[0] < SPIN_UP) {
                return;
            }
            final RotorMountHubBlockEntity hub = mount.getHub();
            final SubLevelContainer container = SubLevelContainer.getContainer(level);
            final SubLevel rotor = mount.getSubLevelID() != null ? container.getSubLevel(mount.getSubLevelID()) : null;
            helper.assertTrue(hub != null && rotor != null, "the mount should be assembled");
            for (final BladeHinge hinge : hub.getHinges()) {
                final SubLevel blade = container.getSubLevel(hinge.blade());
                helper.assertTrue(blade != null, "every blade should be there");
                final double error = Math.toDegrees(Math.abs(hinge.angle() - hub.measuredAngle(hinge)));
                seen[0] += Double.isNaN(error) ? 90.0 : error;
                seen[1]++;
                seen[2] = Math.max(seen[2], Double.isNaN(error) ? 90.0 : error);
                seen[3] = Math.max(seen[3], rotor.logicalPose().transformPosition(hinge.rotorAnchor())
                        .distance(blade.logicalPose().transformPosition(hinge.bladeAnchor())));
                final Vector3d axis = new Vector3d(hinge.side().getStepX(), hinge.side().getStepY(), hinge.side().getStepZ());
                seen[4] = Math.max(seen[4], Math.toDegrees(rotor.logicalPose().transformNormal(new Vector3d(axis))
                        .angle(blade.logicalPose().transformNormal(new Vector3d(axis)))));
            }
            if (ticks[0] == SPIN_UP + MEASURED) {
                final String info = String.format(Locale.ROOT,
                        "%s, %d rpm (rotor %.1f, thrust %.0f): pitch error %.2f° on average, %.2f° at worst, gap at a bearing %.3f, blade off its bearing %.2f°",
                        where, RPM, mount.getRotorRpm(), mount.getRotorThrust(), seen[0] / seen[1], seen[2], seen[3], seen[4]);
                AeroSwashplate.LOGGER.info("[gametest] top speed: {}", info);
                // the speed is measured from the turn of the rotor in one tick (over a quarter turn at this speed)
                helper.assertTrue(Math.abs(mount.getRotorRpm() - RPM) < RPM * 0.08, "the rotor should keep up with its shaft, " + info);
                helper.assertTrue(seen[3] < 0.1 && seen[4] < 3.0, "every blade should stay on its bearing, " + info);
                // the blades jitter by about a degree at this speed (the air sees them at the angle of their link)
                helper.assertTrue(seen[0] / seen[1] < 3.0 && seen[2] < 15.0, "every blade should stay at its pitch, " + info);
                helper.succeed();
            }
        });
    }

    private static void glue(final ServerLevel level, final BlockPos from, final BlockPos to) {
        level.addFreshEntity(new SuperGlueEntity(level,
                new AABB(Math.min(from.getX(), to.getX()), Math.min(from.getY(), to.getY()), Math.min(from.getZ(), to.getZ()),
                        Math.max(from.getX(), to.getX()) + 1, Math.max(from.getY(), to.getY()) + 1, Math.max(from.getZ(), to.getZ()) + 1).deflate(0.05)));
    }

    private static BlockState sail() {
        return SimBlocks.WHITE_SYMMETRIC_SAIL.getDefaultState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
    }
}
