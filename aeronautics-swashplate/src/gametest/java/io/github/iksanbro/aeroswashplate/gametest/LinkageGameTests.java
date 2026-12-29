package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.contraptions.bearing.SailBlock;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.content.redstone.link.LinkBehaviour;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.index.SimBlocks;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.linkage.Link;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlock;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkInteractions;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkItem;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkRegistry;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountHubBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.AbstractRingBlock;
import io.github.iksanbro.aeroswashplate.content.swashplate.InputRingBlock;
import io.github.iksanbro.aeroswashplate.content.swashplate.InputRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import io.github.iksanbro.aeroswashplate.mixin.SwivelBearingBlockEntityAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The multiblock swashplate: ring, rotor mount with free blade bearings, connectors and pitch links.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LinkageGameTests {
    private static final String EMPTY = "empty";
    /**
     * An empty area 32 blocks high, for a craft to fly up in (the test area has barriers above it)
     */
    private static final String TALL = "tall";

    private LinkageGameTests() {
    }

    /**
     * A symmetric sail lying flat (its normal up): the only sail that works as a blade
     */
    static BlockState sail() {
        return SimBlocks.WHITE_SYMMETRIC_SAIL.getDefaultState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
    }

    static BlockState connector(final Direction facing) {
        return AeroRegistry.LINK_CONNECTOR.get().defaultBlockState().setValue(LinkConnectorBlock.FACING, facing);
    }

    /**
     * Swashplate under a rotor mount, a blade of two sails on every side, a connector on the leading edge of every
     * blade tip, linked to the ring. Returns the connector positions.
     */
    private static List<BlockPos> buildLinkedRotor(final GameTestHelper helper, final BlockPos swashplatePos) {
        final BlockPos mount = swashplatePos.above();
        helper.setBlock(swashplatePos, AeroRegistry.SWASHPLATE.get().defaultBlockState()
                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(mount, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        final List<BlockPos> connectors = new ArrayList<>();
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 2; r++) {
                helper.setBlock(mount.relative(side, r), sail());
            }
            final Direction edge = side.getClockWise();
            final BlockPos connector = mount.relative(side, 2).relative(edge);
            helper.setBlock(connector, connector(edge));
            connectors.add(connector);
        }
        final SwashplateBlockEntity ring = helper.getBlockEntity(swashplatePos);
        for (final BlockPos pos : connectors) {
            final LinkConnectorBlockEntity connector = helper.getBlockEntity(pos);
            final LinkManager.Result result = LinkManager.connect(connector, ring);
            helper.assertTrue(result == LinkManager.Result.OK, "linking " + pos + " failed: " + result);
        }
        return connectors;
    }

    /**
     * A craft that leaves the loaded chunks in the very tick one of its blades is destroyed: Sable saves what hangs
     * together with it, and must not try to save the blade.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void unloadingWithADestroyedBlade(final GameTestHelper helper) {
        final BlockPos ringPos = new BlockPos(4, 3, 4);
        buildLinkedRotor(helper, ringPos);
        addMotor(helper, ringPos.below(), 64);
        final RotorMountBlockEntity mount = helper.getBlockEntity(ringPos.above());
        helper.startSequence().thenExecuteAfter(40, () -> {
            final var container = SubLevelContainer.getContainer(helper.getLevel());
            helper.assertTrue(mount.isAssembled() && mount.getHub() != null, "the rotor should be assembled");
            final var rotor = (ServerSubLevel) container.getSubLevel(mount.getSubLevelID());
            // (with anything else that happens to touch them: other tests run next to this one)
            final var before = SubLevelHelper.getLoadingDependencyChain(rotor);
            final long blades = mount.getHub().getHinges().stream()
                    .filter(hinge -> before.contains((ServerSubLevel) container.getSubLevel(hinge.blade()))).count();
            helper.assertTrue(blades == 4 && before.contains(rotor), "the rotor and its four blades are saved together, got " + blades + " of " + before.size());
            container.getSubLevel(mount.getHub().getHinges().get(0).blade()).markRemoved();
            container.getHoldingChunkMap().moveToUnloaded(rotor, new ChunkPos(mount.getBlockPos()));
            helper.assertTrue(rotor.isRemoved(), "the rotor should be unloaded");
        }).thenExecuteAfter(5, () -> {
        }).thenSucceed();
    }

    /**
     * Something looks at a place where no craft is, and in the same tick one is assembled there: its blocks keep what
     * they know. (Minecraft remembered the empty chunk; links and settings were lost now and then.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void assemblyKeepsLinksWhereACraftWas(final GameTestHelper helper) {
        final var level = helper.getLevel();
        final BlockPos first = new BlockPos(1, 2, 1);
        final BlockPos ringPos = new BlockPos(4, 2, 4);
        helper.setBlock(first, Blocks.OAK_PLANKS);
        helper.setBlock(ringPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(ringPos.east(), Blocks.OAK_PLANKS);
        helper.setBlock(ringPos.east().above(), connector(Direction.UP));
        helper.startSequence().thenExecuteAfter(2, () -> {
            final var container = SubLevelContainer.getContainer(level);
            helper.assertTrue(LinkManager.connect(helper.getBlockEntity(ringPos.east().above()), helper.getBlockEntity(ringPos)) == LinkManager.Result.OK, "link");
            final SwashplateBlockEntity ring = helper.getBlockEntity(ringPos);
            ring.setPitchRange(23);
            // a craft that comes and goes, and a look at where it was
            final BlockPos one = helper.absolutePos(first);
            final var gone = SubLevelAssemblyHelper.assembleBlocks(level, one, List.of(one),
                    BoundingBox3i.from(List.of(one)));
            final BlockPos center = gone.getPlot().getCenterBlock();
            container.removeSubLevel(gone, SubLevelRemovalReason.REMOVED);
            helper.assertTrue(level.getBlockState(center).is(Blocks.VOID_AIR), "nothing should be there now");

            final List<BlockPos> blocks = List.of(helper.absolutePos(ringPos), helper.absolutePos(ringPos.east()), helper.absolutePos(ringPos.east().above()));
            final var craft = SubLevelAssemblyHelper.assembleBlocks(level, blocks.get(0), blocks,
                    BoundingBox3i.from(blocks));
            helper.assertTrue(craft.getPlot().getCenterBlock().equals(center), "the craft should take the place of the first one");
            int links = -1;
            CompoundTag settings = null;
            for (final BlockPos pos : DupeGameTests.blocksOf(level, craft)) {
                if (level.getBlockEntity(pos) instanceof final LinkConnectorBlockEntity connector) {
                    links = connector.getLinks().size();
                } else if (level.getBlockEntity(pos) instanceof final SwashplateBlockEntity moved) {
                    settings = moved.saveWithoutMetadata(level.registryAccess());
                }
            }
            helper.assertTrue(links == 1, "the link should come along, got " + links);
            helper.assertTrue(settings != null && settings.toString().contains("23"), "and the setting of the ring, " + settings);
        }).thenSucceed();
    }

    static void addMotor(final GameTestHelper helper, final BlockPos below, final int rpm) {
        helper.setBlock(below, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP));
        final SmartBlockEntity motor = helper.getBlockEntity(below);
        motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
    }

    /**
     * @return the largest difference between the length of a link and the distance of its ends
     */
    private static double linkError(final GameTestHelper helper, final List<LinkConnectorBlockEntity> connectors) {
        double worst = 0.0;
        for (final LinkConnectorBlockEntity connector : connectors) {
            for (final Link link : connector.getLinks()) {
                final Vector3d a = LinkManager.connectorWorld(connector, false);
                final Vector3d b = LinkManager.otherEndWorld(connector, link, false);
                if (a == null || b == null) {
                    return Double.POSITIVE_INFINITY;
                }
                worst = Math.max(worst, Math.abs(a.distance(b) - link.length()));
            }
        }
        return worst;
    }

    /**
     * @return the connectors linked to the ring of this test
     */
    private static List<LinkConnectorBlockEntity> allConnectors(final GameTestHelper helper, final BlockPos ringPos) {
        final SwashplateBlockEntity ring = helper.getBlockEntity(ringPos);
        final List<LinkConnectorBlockEntity> list = new ArrayList<>();
        for (final LinkConnectorBlockEntity connector : LinkRegistry.connectors(helper.getLevel())) {
            if (connector.getLinks().stream().anyMatch(link -> link.other().id().equals(ring.linkPointId()))) {
                list.add(connector);
            }
        }
        return list;
    }

    private static String hinges(final RotorMountHubBlockEntity hub) {
        final StringBuilder text = new StringBuilder();
        for (final BladeHinge hinge : hub.getHinges()) {
            text.append(String.format(Locale.ROOT, " %s:%s cmd=%.2f real=%.2f", hinge.side().getName(),
                    hinge.isDriven() ? "linked" : "free", Math.toDegrees(hinge.angle()), Math.toDegrees(hub.measuredAngle(hinge))));
        }
        return text.toString();
    }

    /**
     * The shaft turns the mount; every side becomes a blade on a free bearing; the pitch links (made before assembly)
     * survive the assembly and hold every blade; tilting the ring pitches the blades cyclically while the rotor turns;
     * disassembly puts everything back.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void rotorMountBladesFollowTheRing(final GameTestHelper helper) {
        final BlockPos swashplatePos = new BlockPos(4, 2, 4);
        final BlockPos mountPos = swashplatePos.above();
        buildLinkedRotor(helper, swashplatePos);
        final double[] spread = new double[2];

        helper.startSequence()
                .thenExecuteAfter(2, () -> addMotor(helper, swashplatePos.below(), 32))
                .thenExecuteAfter(60, () -> {
                    final RotorMountBlockEntity mount = helper.getBlockEntity(mountPos);
                    final RotorMountHubBlockEntity hub = mount.getHub();
                    helper.assertTrue(mount.isAssembled() && hub != null, "the mount should be assembled");
                    final List<LinkConnectorBlockEntity> connectors = allConnectors(helper, swashplatePos);
                    final String info = String.format(Locale.ROOT, "rpm=%.1f error=%.3f connectors=%d%s", mount.getRotorRpm(),
                            linkError(helper, connectors), connectors.size(), hinges(hub));
                    AeroSwashplate.LOGGER.info("[gametest] rotorMountBladesFollowTheRing (neutral): {}", info);
                    helper.assertTrue(hub.getHinges().size() == 4, "four blades on four bearings, " + info);
                    helper.assertTrue(hub.getHinges().stream().allMatch(BladeHinge::isDriven), "every blade held by its link, " + info);
                    helper.assertTrue(connectors.size() == 4, "the connectors should keep their links, " + info);
                    helper.assertTrue(Math.abs(Math.abs(mount.getRotorRpm()) - 32) < 4, "the rotor should turn, " + info);
                    helper.assertTrue(linkError(helper, connectors) < 0.05, "the links should keep their length, " + info);
                    final long dropped = helper.getEntities(EntityType.ITEM).stream()
                            .filter(item -> item.getItem().is(AeroRegistry.LINK_ITEM.get())).count();
                    helper.assertTrue(dropped == 0, "assembly must not drop links, dropped " + dropped);
                    for (final BladeHinge hinge : hub.getHinges()) {
                        helper.assertTrue(Math.abs(Math.toDegrees(hinge.angle())) < 2.0, "a neutral ring leaves the blades alone, " + info);
                    }
                })
                .thenExecuteAfter(1, () -> helper.setBlock(swashplatePos.north(), Blocks.REDSTONE_BLOCK))
                .thenExecuteAfter(40, () -> {
                    final RotorMountBlockEntity mount = helper.getBlockEntity(mountPos);
                    final RotorMountHubBlockEntity hub = mount.getHub();
                    spread[0] = Double.POSITIVE_INFINITY;
                    spread[1] = Double.NEGATIVE_INFINITY;
                })
                .thenExecuteFor(40, () -> {
                    final RotorMountBlockEntity mount = helper.getBlockEntity(mountPos);
                    final RotorMountHubBlockEntity hub = mount.getHub();
                    if (hub == null) {
                        return;
                    }
                    for (final BladeHinge hinge : hub.getHinges()) {
                        spread[0] = Math.min(spread[0], Math.toDegrees(hinge.angle()));
                        spread[1] = Math.max(spread[1], Math.toDegrees(hinge.angle()));
                    }
                })
                .thenExecute(() -> {
                    final RotorMountBlockEntity mount = helper.getBlockEntity(mountPos);
                    final RotorMountHubBlockEntity hub = mount.getHub();
                    final List<LinkConnectorBlockEntity> connectors = allConnectors(helper, swashplatePos);
                    double tracking = 0.0;
                    for (final BladeHinge hinge : hub.getHinges()) {
                        tracking = Math.max(tracking, Math.abs(Math.toDegrees(hub.measuredAngle(hinge) - hinge.angle())));
                    }
                    final String info = String.format(Locale.ROOT, "error=%.3f range=[%.2f..%.2f] tracking=%.2f%s",
                            linkError(helper, connectors), spread[0], spread[1], tracking, hinges(hub));
                    AeroSwashplate.LOGGER.info("[gametest] rotorMountBladesFollowTheRing (cyclic): {}", info);
                    helper.assertTrue(spread[1] - spread[0] > 3.0, "the tilted ring should pitch the blades as they go round, " + info);
                    helper.assertTrue(linkError(helper, connectors) < 0.05, "the links should keep their length, " + info);
                    helper.assertTrue(tracking < 3.0, "the blades should follow their links, " + info);
                    mount.assembleNextTick = true;
                })
                .thenExecuteAfter(5, () -> {
                    final RotorMountBlockEntity mount = helper.getBlockEntity(mountPos);
                    helper.assertTrue(!mount.isAssembled(), "the mount should be disassembled");
                    final long dropped = helper.getEntities(EntityType.ITEM).stream()
                            .filter(item -> item.getItem().is(AeroRegistry.LINK_ITEM.get())).count();
                    helper.assertTrue(dropped == 0, "disassembly must not drop links, dropped " + dropped);
                    for (final Direction side : Direction.Plane.HORIZONTAL) {
                        for (int r = 1; r <= 2; r++) {
                            helper.assertBlockPresent(SimBlocks.WHITE_SYMMETRIC_SAIL.get(), mountPos.relative(side, r));
                        }
                        final BlockPos connectorPos = mountPos.relative(side, 2).relative(side.getClockWise());
                        helper.assertBlockPresent(AeroRegistry.LINK_CONNECTOR.get(), connectorPos);
                        final LinkConnectorBlockEntity connector = helper.getBlockEntity(connectorPos);
                        helper.assertTrue(connector.getLinks().size() == 1
                                        && connector.resolve(connector.getLinks().get(0)) instanceof SwashplateBlockEntity,
                                "the link should be back at " + connectorPos);
                    }
                })
                .thenSucceed();
    }

    /**
     * A copy of a structure (what a schematic does) brings its own working links: the copy of the ring takes a new
     * id and the copied connectors link to the copied ring, not to the original.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void copiedLinksFindTheCopiedRing(final GameTestHelper helper) {
        final BlockPos ringPos = new BlockPos(1, 2, 2);
        helper.setBlock(ringPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(ringPos.above().east(), Blocks.OAK_PLANKS);
        helper.setBlock(ringPos.above().east().east(), connector(Direction.EAST));
        helper.setBlock(ringPos.above().north(), Blocks.OAK_PLANKS);
        helper.setBlock(ringPos.above().north().north(), connector(Direction.NORTH));
        final SwashplateBlockEntity ring = helper.getBlockEntity(ringPos);
        final LinkConnectorBlockEntity a = helper.getBlockEntity(ringPos.above().east().east());
        final LinkConnectorBlockEntity b = helper.getBlockEntity(ringPos.above().north().north());
        final BlockPos copyOffset = new BlockPos(4, 0, 4);

        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    helper.assertTrue(LinkManager.connect(a, ring) == LinkManager.Result.OK, "ring link");
                    helper.assertTrue(LinkManager.connect(a, b) == LinkManager.Result.OK, "connector link");
                })
                .thenExecuteAfter(2, () -> {
                    final StructureTemplate template = new StructureTemplate();
                    final BlockPos from = helper.absolutePos(new BlockPos(0, 2, 0));
                    template.fillFromWorld(helper.getLevel(), from, new Vec3i(4, 2, 4), false, null);
                    final BlockPos to = from.offset(copyOffset);
                    template.placeInWorld(helper.getLevel(), to, to, new StructurePlaceSettings(), helper.getLevel().getRandom(), 2);
                })
                .thenExecuteAfter(25, () -> {
                    final SwashplateBlockEntity copyRing = helper.getBlockEntity(ringPos.offset(copyOffset));
                    final LinkConnectorBlockEntity copyA = helper.getBlockEntity(ringPos.above().east().east().offset(copyOffset));
                    final LinkConnectorBlockEntity copyB = helper.getBlockEntity(ringPos.above().north().north().offset(copyOffset));
                    helper.assertTrue(!copyRing.linkPointId().equals(ring.linkPointId()), "the copied ring should take a new id");
                    helper.assertTrue(!copyA.linkPointId().equals(a.linkPointId()) && !copyB.linkPointId().equals(b.linkPointId()),
                            "the copied connectors should take new ids");
                    BlockEntity toRing = null;
                    BlockEntity toConnector = null;
                    for (final Link link : copyA.getLinks()) {
                        final BlockEntity other = copyA.resolve(link);
                        if (other instanceof SwashplateBlockEntity) {
                            toRing = other;
                        } else {
                            toConnector = other;
                        }
                    }
                    helper.assertTrue(toRing == copyRing, "the copied connector should link to the copied ring, got " + toRing);
                    helper.assertTrue(toConnector == copyB, "the copied connectors should link to each other, got " + toConnector);
                    helper.assertTrue(copyB.getLinks().size() == 1 && copyB.resolve(copyB.getLinks().get(0)) == copyA,
                            "the other copied connector should link back");
                    // the originals are untouched
                    helper.assertTrue(a.getLinks().stream().allMatch(link -> {
                        final BlockEntity other = a.resolve(link);
                        return other == ring || other == b;
                    }), "the original links should stay");
                    // a rotated copy (Create's schematicannon turns the block entities like this) finds its ring point again
                    a.transform(a, new StructureTransform(BlockPos.ZERO, Direction.Axis.Y,
                            Rotation.NONE, Mirror.NONE));
                })
                .thenExecuteAfter(2, () -> {
                    final double error = a.getLinks().stream().mapToDouble(link -> {
                        final Vector3d p = LinkManager.connectorWorld(a, false);
                        final Vector3d q = LinkManager.otherEndWorld(a, link, false);
                        return p == null || q == null ? 99 : Math.abs(p.distance(q) - link.length());
                    }).max().orElse(99);
                    helper.assertTrue(error < 0.01, "after a transform the ring point is found again, error " + error);
                })
                .thenSucceed();
    }

    /**
     * Breaking a ring takes every link to it along, also several links of one connector.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void breakingARingRemovesItsLinks(final GameTestHelper helper) {
        final BlockPos ringPos = new BlockPos(4, 2, 4);
        helper.setBlock(ringPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(ringPos.above(), AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(new BlockPos(6, 2, 4), Blocks.OAK_PLANKS);
        helper.setBlock(new BlockPos(6, 3, 4), connector(Direction.UP));
        helper.setBlock(new BlockPos(2, 2, 4), Blocks.OAK_PLANKS);
        helper.setBlock(new BlockPos(2, 3, 4), connector(Direction.UP));
        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    final LinkConnectorBlockEntity a = helper.getBlockEntity(new BlockPos(6, 3, 4));
                    final LinkConnectorBlockEntity b = helper.getBlockEntity(new BlockPos(2, 3, 4));
                    helper.assertTrue(LinkManager.connect(a, helper.getBlockEntity(ringPos)) == LinkManager.Result.OK, "a-lower");
                    helper.assertTrue(LinkManager.connect(a, helper.getBlockEntity(ringPos.above())) == LinkManager.Result.OK, "a-upper");
                    helper.assertTrue(LinkManager.connect(b, helper.getBlockEntity(ringPos.above())) == LinkManager.Result.OK, "b-upper");
                    helper.getLevel().destroyBlock(helper.absolutePos(ringPos.above()), true);
                })
                .thenExecuteAfter(3, () -> {
                    final LinkConnectorBlockEntity a = helper.getBlockEntity(new BlockPos(6, 3, 4));
                    final LinkConnectorBlockEntity b = helper.getBlockEntity(new BlockPos(2, 3, 4));
                    helper.assertTrue(a.getLinks().size() == 1 && b.getLinks().isEmpty(),
                            "only the links to the lower ring should be left, got " + a.getLinks().size() + " / " + b.getLinks().size());
                    final long links = helper.getEntities(EntityType.ITEM).stream().filter(e -> e.getItem().is(AeroRegistry.LINK_ITEM.get()))
                            .mapToInt(e -> e.getItem().getCount()).sum();
                    helper.assertTrue(links == 2, "two links should drop, got " + links);
                })
                .thenSucceed();
    }

    /**
     * The wrench takes a link off when the player looks at it; breaking a connector takes its links along.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void wrenchAndBreakingRemoveLinks(final GameTestHelper helper) {
        final BlockPos left = new BlockPos(1, 2, 2);
        final BlockPos right = new BlockPos(4, 2, 2);
        helper.setBlock(left, Blocks.OAK_PLANKS);
        helper.setBlock(left.above(), connector(Direction.UP));
        helper.setBlock(right, Blocks.OAK_PLANKS);
        helper.setBlock(right.above(), connector(Direction.UP));
        helper.setBlock(new BlockPos(2, 2, 4), Blocks.OAK_PLANKS);
        helper.setBlock(new BlockPos(2, 3, 4), connector(Direction.UP));

        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    final LinkConnectorBlockEntity a = helper.getBlockEntity(left.above());
                    final LinkConnectorBlockEntity b = helper.getBlockEntity(right.above());
                    final LinkConnectorBlockEntity c = helper.getBlockEntity(new BlockPos(2, 3, 4));
                    helper.assertTrue(LinkManager.connect(a, b) == LinkManager.Result.OK, "a-b");
                    helper.assertTrue(LinkManager.connect(c, b) == LinkManager.Result.OK, "c-b");
                    helper.assertTrue(b.getLinks().size() == 2, "both ends keep the links");

                    // look at the middle of a-b from the side
                    final Vector3d pa = LinkManager.connectorWorld(a, false);
                    final Vector3d pb = LinkManager.connectorWorld(b, false);
                    final Vector3d middle = new Vector3d(pa).add(pb).mul(0.5);
                    final Vector3d eye = new Vector3d(middle).add(0, 0.5, -2.0);
                    final Vector3d look = new Vector3d(middle).sub(eye).normalize();
                    final LinkInteractions.Hit hit = LinkInteractions.pick(helper.getLevel(), eye, look, 5.0);
                    helper.assertTrue(hit != null && (hit.connector() == a || hit.connector() == b)
                            && hit.link().other().id().equals(hit.connector() == a ? b.linkPointId() : a.linkPointId()),
                            "the wrench should find the a-b link, got " + hit);
                    LinkManager.disconnect(hit.connector(), hit.link(), true);
                    helper.assertTrue(a.getLinks().isEmpty() && b.getLinks().size() == 1, "a-b should be gone from both ends");

                    // breaking b takes c-b along
                    helper.getLevel().destroyBlock(helper.absolutePos(right.above()), true);
                })
                .thenExecuteAfter(3, () -> {
                    final LinkConnectorBlockEntity c = helper.getBlockEntity(new BlockPos(2, 3, 4));
                    helper.assertTrue(c.getLinks().isEmpty(), "c should lose the link to the broken connector");
                    final List<ItemEntity> items = helper.getEntities(EntityType.ITEM);
                    final long links = items.stream().filter(e -> e.getItem().is(AeroRegistry.LINK_ITEM.get()))
                            .mapToInt(e -> e.getItem().getCount()).sum();
                    helper.assertTrue(links == 2, "two links should drop, got " + links);
                })
                .thenSucceed();
    }

    /**
     * The link item: click a connector, then the ring; the link is made and the item used up.
     */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void linkItemConnectsTwoPoints(final GameTestHelper helper) {
        final BlockPos ringPos = new BlockPos(2, 2, 2);
        helper.setBlock(ringPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(new BlockPos(4, 3, 2), Blocks.OAK_PLANKS);
        helper.setBlock(new BlockPos(4, 3, 3), connector(Direction.SOUTH));
        final Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AeroRegistry.LINK_ITEM.get(), 2));

        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    use(helper, player, new BlockPos(4, 3, 3));
                    helper.assertTrue(LinkItem.getStart(player.getMainHandItem()) != null,
                            "the first click should select the connector");
                    use(helper, player, ringPos);
                    final LinkConnectorBlockEntity connector = helper.getBlockEntity(new BlockPos(4, 3, 3));
                    final SwashplateBlockEntity ring = helper.getBlockEntity(ringPos);
                    helper.assertTrue(connector.getLinks().size() == 1 && connector.resolve(connector.getLinks().get(0)) == ring,
                            "the second click should link the connector to the ring");
                    helper.assertTrue(player.getMainHandItem().getCount() == 1, "one link item should be used up");
                    helper.assertTrue(LinkItem.getStart(player.getMainHandItem()) == null,
                            "the selection should be cleared");
                })
                .thenSucceed();
    }

    private static void use(final GameTestHelper helper, final Player player, final BlockPos relative) {
        final BlockPos pos = helper.absolutePos(relative);
        final BlockHitResult hit = new BlockHitResult(
                Vec3.atCenterOf(pos), Direction.UP, pos, false);
        player.getMainHandItem().useOn(new UseOnContext(player,
                InteractionHand.MAIN_HAND, hit));
    }

    /**
     * Lower ring, upper ring and rotor mount on one shaft, the blades linked to the upper ring. Redstone on the upper
     * ring raises it and pitches every blade the same way; redstone on the lower ring still tilts it (cyclic).
     */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void upperRingPitchesEveryBlade(final GameTestHelper helper) {
        final BlockPos lowerPos = new BlockPos(4, 2, 4);
        final BlockPos upperPos = lowerPos.above();
        final BlockPos mountPos = upperPos.above();
        helper.setBlock(lowerPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(upperPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(mountPos, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        final List<BlockPos> connectors = new ArrayList<>();
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 2; r++) {
                helper.setBlock(mountPos.relative(side, r), sail());
            }
            // the leading edge: the blades turn right-handed about +Y at positive speed
            final Direction edge = side.getCounterClockWise();
            final BlockPos connector = mountPos.relative(side, 2).relative(edge);
            helper.setBlock(connector, connector(edge));
            connectors.add(connector);
        }
        final UpperRingBlockEntity upper = helper.getBlockEntity(upperPos);
        for (final BlockPos pos : connectors) {
            final LinkConnectorBlockEntity connector = helper.getBlockEntity(pos);
            helper.assertTrue(LinkManager.connect(connector, upper) == LinkManager.Result.OK, "linking " + pos);
        }
        final double[] spread = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
        final double[] thrust = new double[1];

        helper.startSequence()
                .thenExecuteAfter(2, () -> addMotor(helper, lowerPos.below(), 32))
                .thenExecuteAfter(60, () -> {
                    final RotorMountBlockEntity mount = helper.getBlockEntity(mountPos);
                    helper.assertTrue(mount.isAssembled() && mount.getHub() != null, "the mount should be assembled");
                    helper.assertTrue(mount.getUpperRing() == upper && mount.getSwashplate() != null,
                            "the mount should find both rings on its shaft");
                    helper.assertTrue(upper.findBearing() == mount, "the upper ring should find the mount");
                    final SwashplateBlockEntity lower = helper.getBlockEntity(lowerPos);
                    helper.assertTrue(lower.findBearing() == mount && upper.getLowerRing() == lower,
                            "the lower ring should find the mount through the upper ring");
                    thrust[0] = mount.getRotorThrust();
                    helper.setBlock(upperPos.north(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(40, () -> {
                    final RotorMountBlockEntity mount = helper.getBlockEntity(mountPos);
                    final RotorMountHubBlockEntity hub = mount.getHub();
                    final String info = String.format(Locale.ROOT, "collective=%.2f/%.2f thrust %.1f -> %.1f%s", upper.getCollectiveDegrees(),
                            upper.getTargetDegrees(), thrust[0], mount.getRotorThrust(), hinges(hub));
                    AeroSwashplate.LOGGER.info("[gametest] upperRingPitchesEveryBlade (collective): {}", info);
                    helper.assertTrue(Math.abs(upper.getCollectiveDegrees() - 10.0) < 0.01, "the ring should be raised fully, " + info);
                    helper.assertTrue(mount.getRotorThrust() > thrust[0] * 1.2, "raising the ring should raise the thrust, " + info);
                    double min = Double.POSITIVE_INFINITY;
                    double max = Double.NEGATIVE_INFINITY;
                    for (final BladeHinge hinge : hub.getHinges()) {
                        min = Math.min(min, Math.toDegrees(hinge.angle()));
                        max = Math.max(max, Math.toDegrees(hinge.angle()));
                    }
                    helper.assertTrue(Math.abs(min) > 2.0 && Math.signum(min) == Math.signum(max) && max - min < 1.0,
                            "every blade should get the same pitch, " + info);
                    upper.setPitchRange(7);
                })
                .thenExecuteAfter(40, () -> {
                    // a small change is followed too
                    final RotorMountHubBlockEntity hub = ((RotorMountBlockEntity) helper.getBlockEntity(mountPos)).getHub();
                    final String info = String.format(Locale.ROOT, "collective=%.2f%s", upper.getCollectiveDegrees(), hinges(hub));
                    AeroSwashplate.LOGGER.info("[gametest] upperRingPitchesEveryBlade (range 7): {}", info);
                    for (final BladeHinge hinge : hub.getHinges()) {
                        helper.assertTrue(Math.abs(Math.toDegrees(hub.measuredAngle(hinge) - hinge.angle())) < 1.0,
                                "the blades should follow a small change, " + info);
                    }
                    upper.setPitchRange(10);
                    helper.setBlock(upperPos.north(), Blocks.AIR);
                })
                .thenExecuteAfter(40, () -> {
                    final RotorMountHubBlockEntity hub = ((RotorMountBlockEntity) helper.getBlockEntity(mountPos)).getHub();
                    final String info = String.format(Locale.ROOT, "collective=%.2f%s", upper.getCollectiveDegrees(), hinges(hub));
                    AeroSwashplate.LOGGER.info("[gametest] upperRingPitchesEveryBlade (lowered again): {}", info);
                    for (final BladeHinge hinge : hub.getHinges()) {
                        helper.assertTrue(Math.abs(Math.toDegrees(hub.measuredAngle(hinge))) < 1.0, "the blades should come back, " + info);
                    }
                    helper.setBlock(lowerPos.north(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(20, () -> {
                })
                .thenExecuteFor(40, () -> {
                    final RotorMountHubBlockEntity hub = ((RotorMountBlockEntity) helper.getBlockEntity(mountPos)).getHub();
                    for (final BladeHinge hinge : hub.getHinges()) {
                        spread[0] = Math.min(spread[0], Math.toDegrees(hinge.angle()));
                        spread[1] = Math.max(spread[1], Math.toDegrees(hinge.angle()));
                    }
                })
                .thenExecute(() -> {
                    final RotorMountHubBlockEntity hub = ((RotorMountBlockEntity) helper.getBlockEntity(mountPos)).getHub();
                    final String info = String.format(Locale.ROOT, "range=[%.2f..%.2f]%s", spread[0], spread[1], hinges(hub));
                    AeroSwashplate.LOGGER.info("[gametest] upperRingPitchesEveryBlade (cyclic): {}", info);
                    helper.assertTrue(spread[1] - spread[0] > 3.0, "the lower ring should still tilt the blades, " + info);
                })
                .thenSucceed();
    }

    /**
     * The upper ring is moved by its shaft: without rotation it stays, with rotation it follows the signal.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void upperRingNeedsRotation(final GameTestHelper helper) {
        final BlockPos upperPos = new BlockPos(2, 2, 2);
        helper.setBlock(upperPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        addMotor(helper, upperPos.below(), 0);
        helper.setBlock(upperPos.north(), Blocks.REDSTONE_BLOCK);
        final UpperRingBlockEntity upper = helper.getBlockEntity(upperPos);
        helper.startSequence()
                .thenExecuteAfter(20, () -> {
                    helper.assertTrue(upper.getTargetDegrees() > 9.9, "the signal should set the target, " + upper.getTargetDegrees());
                    helper.assertTrue(upper.getCollectiveDegrees() == 0.0, "without rotation the ring must not move, "
                            + upper.getCollectiveDegrees());
                    final SmartBlockEntity motor = helper.getBlockEntity(upperPos.below());
                    motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(16);
                })
                .thenExecuteAfter(30, () -> helper.assertTrue(Math.abs(upper.getCollectiveDegrees() - 10.0) < 0.01,
                        "with rotation the ring should reach the target, " + upper.getCollectiveDegrees()))
                .thenSucceed();
    }

    /**
     * Frequencies: a redstone link transmitter reaches the north side of the lower ring and the upper ring, while
     * direct redstone keeps working.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void ringsReceiveRedstoneLinks(final GameTestHelper helper) {
        final BlockPos lowerPos = new BlockPos(2, 2, 2);
        final BlockPos upperPos = new BlockPos(6, 2, 2);
        final BlockPos linkPos = new BlockPos(4, 3, 6);
        helper.setBlock(lowerPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(upperPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(linkPos.below(), Blocks.STONE);
        helper.setBlock(linkPos, AllBlocks.REDSTONE_LINK.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        final ItemStack red = new ItemStack(Items.RED_DYE);
        final ItemStack blue = new ItemStack(Items.BLUE_DYE);

        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    final SwashplateBlockEntity lower = helper.getBlockEntity(lowerPos);
                    final UpperRingBlockEntity upper = helper.getBlockEntity(upperPos);
                    final SmartBlockEntity link = helper.getBlockEntity(linkPos);
                    final LinkBehaviour transmitter =
                            link.getBehaviour(LinkBehaviour.TYPE);
                    transmitter.setFrequency(true, red);
                    transmitter.setFrequency(false, blue);
                    final Direction north = Direction.NORTH;
                    lower.getLink(north).setFrequency(true, red);
                    lower.getLink(north).setFrequency(false, blue);
                    upper.getPlus().setFrequency(true, red);
                    upper.getPlus().setFrequency(false, blue);
                    // direct redstone on the east side of the lower ring at the same time
                    helper.setBlock(lowerPos.east(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(2, () -> helper.setBlock(linkPos.east(), Blocks.REDSTONE_BLOCK))
                .thenExecuteAfter(10, () -> {
                    final SwashplateBlockEntity lower = helper.getBlockEntity(lowerPos);
                    final UpperRingBlockEntity upper = helper.getBlockEntity(upperPos);
                    final SmartBlockEntity linkBe = helper.getBlockEntity(linkPos);
                    final LinkBehaviour tx =
                            linkBe.getBehaviour(LinkBehaviour.TYPE);
                    final String info = "link=" + helper.getBlockState(linkPos) + " tx=" + tx.getTransmittedStrength()
                            + " key=" + tx.getNetworkKey().get(true).getStack() + "/" + lower.getLink(Direction.NORTH).getNetworkKey().get(true).getStack()
                            + " north=" + lower.getSignal(Direction.NORTH) + " east=" + lower.getSignal(Direction.EAST)
                            + " south=" + lower.getSignal(Direction.SOUTH) + " upper=" + upper.getPlusSignal()
                            + " cyclic=" + lower.getState().cyclicDeg();
                    AeroSwashplate.LOGGER.info("[gametest] ringsReceiveRedstoneLinks: {}", info);
                    helper.assertTrue(lower.getSignal(Direction.NORTH) == 15, "the north side should get the link signal, " + info);
                    helper.assertTrue(lower.getSignal(Direction.EAST) == 15, "direct redstone should still work, " + info);
                    helper.assertTrue(lower.getSignal(Direction.SOUTH) == 0, "other sides have no frequency, " + info);
                    helper.assertTrue(upper.balance() == 1.0 && upper.getTargetDegrees() > 9.9, "the upper ring should get it too, " + info);
                    // an empty frequency does not listen
                    lower.getLink(Direction.NORTH).setFrequency(true, ItemStack.EMPTY);
                    lower.getLink(Direction.NORTH).setFrequency(false, ItemStack.EMPTY);
                })
                .thenExecuteAfter(3, () -> {
                    final SwashplateBlockEntity lower = helper.getBlockEntity(lowerPos);
                    helper.assertTrue(lower.getSignal(Direction.NORTH) == 0, "without a frequency the side should not listen");
                })
                .thenSucceed();
    }

    /**
     * A connector in the corner between the sails of two blades belongs to the blade it sits on and does not join
     * the two blades; the assembled mount keeps its core (with the shaft) in the body.
     */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void cornerConnectorKeepsBladesApart(final GameTestHelper helper) {
        final BlockPos mountPos = new BlockPos(4, 3, 4);
        helper.setBlock(mountPos, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        for (int r = 1; r <= 2; r++) {
            helper.setBlock(mountPos.east(r), sail());
            helper.setBlock(mountPos.north(r), sail());
        }
        // in the corner: on the east blade, next to the north blade
        final BlockPos corner = mountPos.east().north();
        helper.setBlock(corner, connector(Direction.NORTH));
        // glue over the connector and the sail of the other blade (one glue area over the rotor does this)
        final BlockPos glueFrom = helper.absolutePos(mountPos.north());
        helper.getLevel().addFreshEntity(new SuperGlueEntity(helper.getLevel(),
                new AABB(glueFrom.getX(), glueFrom.getY(), glueFrom.getZ(),
                        glueFrom.getX() + 2, glueFrom.getY() + 1, glueFrom.getZ() + 1).deflate(0.05)));
        final RotorMountBlockEntity mount = helper.getBlockEntity(mountPos);

        helper.startSequence()
                .thenExecuteAfter(1, () -> {
                    mount.assembleNextTick = true;
                })
                .thenExecuteAfter(5, () -> {
                    final RotorMountHubBlockEntity hub = mount.getHub();
                    helper.assertTrue(mount.isAssembled() && hub != null, "the mount should be assembled");
                    final StringBuilder info = new StringBuilder();
                    java.util.UUID east = null;
                    java.util.UUID north = null;
                    for (final BladeHinge hinge : hub.getHinges()) {
                        info.append(' ').append(hinge.side().getName());
                        if (hinge.side() == Direction.EAST) {
                            east = hinge.blade();
                        } else if (hinge.side() == Direction.NORTH) {
                            north = hinge.blade();
                        }
                    }
                    helper.assertTrue(east != null && north != null && !east.equals(north),
                            "the two blades should stay two bodies, got" + info);
                    LinkConnectorBlockEntity connector = null;
                    for (final LinkConnectorBlockEntity candidate : LinkRegistry.connectors(helper.getLevel())) {
                        final var subLevel = Sable.HELPER.getContaining(candidate);
                        if (subLevel != null && (subLevel.getUniqueId().equals(east) || subLevel.getUniqueId().equals(north))) {
                            connector = candidate;
                        }
                    }
                    helper.assertTrue(connector != null && Sable.HELPER.getContaining(connector).getUniqueId().equals(east),
                            "the connector should go with the blade it sits on");
                    // what stays of the mount is the core with the shaft
                    final var shape = helper.getBlockState(mountPos).getCollisionShape(helper.getLevel(), helper.absolutePos(mountPos));
                    helper.assertTrue(Math.abs(shape.bounds().minX - 3 / 16.0) < 1.0e-6 && Math.abs(shape.bounds().maxX - 13 / 16.0) < 1.0e-6
                            && shape.bounds().minY == 0.0 && shape.bounds().maxY == 1.0, "the core should stay, " + shape.bounds());
                })
                .thenSucceed();
    }

    /**
     * One piece of glue over the whole rotor and the ring below it: every side is a blade of its own all the same, the ring
     * stays, and so does the glue, however often the rotor is assembled.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void oneGlueOverTheRotorKeepsBladesApart(final GameTestHelper helper) {
        final BlockPos mount = new BlockPos(4, 3, 4);
        helper.setBlock(mount.below(), AeroRegistry.SWASHPLATE.get().defaultBlockState());
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 3; r++) {
                helper.setBlock(mount.relative(side, r), sail());
            }
            // on the leading edge at the root, next to the blade behind it
            helper.setBlock(mount.relative(side).relative(side.getClockWise()), connector(side.getClockWise()));
        }
        HardStressGameTests.glue(helper.getLevel(), helper.absolutePos(mount.offset(-3, -1, -3)), helper.absolutePos(mount.offset(3, 0, 3)));
        assembleBlades(helper, mount, 4, 1);
    }

    /**
     * Blades two sails wide touch at the root, and sails hold on to each other: they are blades of their own all the same.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void wideBladesTouchingAtTheRootStayApart(final GameTestHelper helper) {
        final BlockPos mount = new BlockPos(4, 3, 4);
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 3; r++) {
                helper.setBlock(mount.relative(side, r), sail());
                helper.setBlock(mount.relative(side, r).relative(side.getClockWise()), sail());
            }
        }
        assembleBlades(helper, mount, 6, 0);
    }

    /**
     * Assembles a rotor with four blades twice.
     *
     * @param blocks the blocks every blade has
     * @param glues  the pieces of glue that stay at the mount
     */
    private static void assembleBlades(final GameTestHelper helper, final BlockPos mountPos, final int blocks, final int glues) {
        helper.setBlock(mountPos, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        final RotorMountBlockEntity mount = helper.getBlockEntity(mountPos);
        final BlockState below = helper.getBlockState(mountPos.below());
        final Runnable blades = () -> {
            final RotorMountHubBlockEntity hub = mount.getHub();
            helper.assertTrue(mount.isAssembled() && hub != null, "the mount should be assembled");
            final StringBuilder info = new StringBuilder();
            boolean even = hub.getHinges().size() == 4;
            for (final BladeHinge hinge : hub.getHinges()) {
                int count = 0;
                if (SubLevelContainer.getContainer(helper.getLevel()).getSubLevel(hinge.blade()) instanceof final ServerSubLevel blade) {
                    final var bounds = blade.getPlot().getBoundingBox();
                    for (final BlockPos pos : BlockPos.betweenClosed(bounds.minX(), bounds.minY(), bounds.minZ(), bounds.maxX(), bounds.maxY(), bounds.maxZ())) {
                        count += helper.getLevel().getBlockState(pos).isAir() ? 0 : 1;
                    }
                }
                even &= count == blocks;
                info.append(' ').append(hinge.side().getName()).append(' ').append(count);
            }
            helper.assertTrue(even, "four blades of " + blocks + " blocks each expected, got" + info);
            helper.assertTrue(helper.getBlockState(mountPos.below()).equals(below), "what is below the mount should stay");
            checkGlue(helper, mountPos, glues);
        };
        final Runnable apart = () -> {
            helper.assertTrue(!mount.isAssembled(), "the mount should be apart");
            for (final Direction side : Direction.Plane.HORIZONTAL) {
                helper.assertTrue(helper.getBlockState(mountPos.relative(side, 3)).equals(sail()), "the " + side + " blade should be back");
            }
            checkGlue(helper, mountPos, glues);
        };
        helper.startSequence()
                .thenExecuteAfter(1, () -> mount.assembleNextTick = true)
                .thenExecuteAfter(5, blades)
                .thenExecuteAfter(1, mount::disassemble)
                .thenExecuteAfter(5, apart)
                .thenExecuteAfter(1, () -> mount.assembleNextTick = true)
                .thenExecuteAfter(5, blades)
                .thenExecuteAfter(1, mount::disassemble)
                .thenExecuteAfter(5, apart)
                .thenSucceed();
    }

    private static void checkGlue(final GameTestHelper helper, final BlockPos mountPos, final int glues) {
        final int found = helper.getLevel().getEntitiesOfClass(SuperGlueEntity.class,
                new AABB(helper.absolutePos(mountPos)).inflate(4.0)).size();
        helper.assertTrue(found == glues, "there should be " + glues + " pieces of glue at the mount, not " + found);
    }

    /**
     * Coaxial: lower ring, upper ring, lower rotor mount, a gearbox (turns the rest the other way), repeater ring,
     * upper rotor mount. The rotors turn in opposite directions; the upper ring changes the pitch of both rotors;
     * the differential on the repeater gives the upper rotor more thrust and the lower one less.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void coaxialRotorsWithRepeaterRing(final GameTestHelper helper) {
        final BlockPos lowerPos = new BlockPos(4, 1, 4);
        final BlockPos upperPos = lowerPos.above();
        final BlockPos mount1 = upperPos.above();
        final BlockPos gearbox = mount1.above();
        final BlockPos repeaterPos = gearbox.above();
        final BlockPos mount2 = repeaterPos.above();
        helper.setBlock(lowerPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(upperPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(mount1, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        helper.setBlock(gearbox, AllBlocks.GEARBOX.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.X));
        helper.setBlock(repeaterPos, AeroRegistry.REPEATER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(mount2, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        final UpperRingBlockEntity upper = helper.getBlockEntity(upperPos);
        final RepeaterRingBlockEntity repeater = helper.getBlockEntity(repeaterPos);
        // blades with a connector on the leading edge: the lower rotor turns right-handed about +Y, the upper one the other way
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 2; r++) {
                helper.setBlock(mount1.relative(side, r), sail());
                helper.setBlock(mount2.relative(side, r), sail());
            }
            final BlockPos c1 = mount1.relative(side, 2).relative(side.getCounterClockWise());
            final BlockPos c2 = mount2.relative(side, 2).relative(side.getClockWise());
            helper.setBlock(c1, connector(side.getCounterClockWise()));
            helper.setBlock(c2, connector(side.getClockWise()));
            helper.assertTrue(LinkManager.connect(helper.getBlockEntity(c1), upper) == LinkManager.Result.OK, "link lower rotor");
            helper.assertTrue(LinkManager.connect(helper.getBlockEntity(c2), repeater) == LinkManager.Result.OK, "link upper rotor");
        }
        final double[] thrust = new double[4];

        helper.startSequence()
                .thenExecuteAfter(2, () -> addMotor(helper, lowerPos.below(), 32))
                .thenExecuteAfter(60, () -> {
                    final RotorMountBlockEntity m1 = helper.getBlockEntity(mount1);
                    final RotorMountBlockEntity m2 = helper.getBlockEntity(mount2);
                    final String info = String.format(Locale.ROOT, "rpm %.1f / %.1f thrust %.1f / %.1f source=%s rings2=%s",
                            m1.getRotorRpm(), m2.getRotorRpm(), m1.getRotorThrust(), m2.getRotorThrust(), repeater.findSource(),
                            m2.getRings() != null ? m2.getRings().first() : null);
                    AeroSwashplate.LOGGER.info("[gametest] coaxial (neutral): {}", info);
                    helper.assertTrue(m1.isAssembled() && m2.isAssembled(), "both rotors should be assembled, " + info);
                    helper.assertTrue(Math.abs(m1.getRotorRpm() - 32) < 3 && Math.abs(m2.getRotorRpm() + 32) < 3,
                            "the rotors should turn in opposite directions, " + info);
                    helper.assertTrue(repeater.findSource() == upper && m2.getRepeaterRing() == repeater,
                            "the repeater should repeat the upper ring of the lower rotor, " + info);
                    thrust[0] = m1.getRotorThrust();
                    thrust[1] = m2.getRotorThrust();
                    helper.setBlock(upperPos.north(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(40, () -> {
                    final RotorMountBlockEntity m1 = helper.getBlockEntity(mount1);
                    final RotorMountBlockEntity m2 = helper.getBlockEntity(mount2);
                    final String info = String.format(Locale.ROOT, "thrust %.1f -> %.1f / %.1f -> %.1f%s |%s", thrust[0], m1.getRotorThrust(),
                            thrust[1], m2.getRotorThrust(), hinges(m1.getHub()), hinges(m2.getHub()));
                    AeroSwashplate.LOGGER.info("[gametest] coaxial (collective): {}", info);
                    helper.assertTrue(m1.getRotorThrust() > thrust[0] * 1.2 && m2.getRotorThrust() > thrust[1] * 1.2,
                            "raising the upper ring should raise the thrust of both rotors, " + info);
                    thrust[2] = m1.getRotorThrust();
                    thrust[3] = m2.getRotorThrust();
                    helper.setBlock(repeaterPos.north(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(40, () -> {
                    final RotorMountBlockEntity m1 = helper.getBlockEntity(mount1);
                    final RotorMountBlockEntity m2 = helper.getBlockEntity(mount2);
                    final String info = String.format(Locale.ROOT, "differential=%.2f offset=%.2f thrust %.1f -> %.1f / %.1f -> %.1f%s",
                            repeater.getDifferentialDegrees(), upper.getFollowerOffset(),
                            thrust[2], m1.getRotorThrust(), thrust[3], m2.getRotorThrust(), hinges(m1.getHub()));
                    AeroSwashplate.LOGGER.info("[gametest] coaxial (differential): {}", info);
                    helper.assertTrue(Math.abs(repeater.getDifferentialDegrees() - 5.0) < 0.01, "the differential should be set, " + info);
                    helper.assertTrue(m2.getRotorThrust() > thrust[3] * 1.05 && m1.getRotorThrust() < thrust[2] * 0.95,
                            "the upper rotor should get more and the lower one less, " + info);
                })
                .thenSucceed();
    }

    /**
     * Two rotors on one shaft, the repeater directly on the lower rotor, no gearbox; the upper rotor is the mirror image
     * of the lower one (connectors on its own leading edge). Without the reverse both turn the same way and their drag
     * torques add up: the body is turned. With the reverse the upper one turns the other way: it pushes the same way,
     * the torques cancel, the repeater stays parallel to the ring under the lower rotor (tie rods), the collective acts
     * on both alike and the differential unbalances them (yaw).
     */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void repeaterReverseCancelsTheTorque(final GameTestHelper helper) {
        final BlockPos lowerPos = new BlockPos(4, 1, 4);
        final BlockPos upperPos = lowerPos.above();
        final BlockPos mount1 = upperPos.above();
        final BlockPos repeaterPos = mount1.above();
        final BlockPos mount2 = repeaterPos.above();
        helper.setBlock(lowerPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(upperPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(mount1, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        helper.setBlock(repeaterPos, AeroRegistry.REPEATER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(mount2, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        final UpperRingBlockEntity upper = helper.getBlockEntity(upperPos);
        final RepeaterRingBlockEntity repeater = helper.getBlockEntity(repeaterPos);
        // mirror images: connectors on the leading edge of each rotor (the upper one turns the other way)
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 2; r++) {
                helper.setBlock(mount1.relative(side, r), sail());
                helper.setBlock(mount2.relative(side, r), sail());
            }
            final BlockPos c1 = mount1.relative(side, 2).relative(side.getCounterClockWise());
            final BlockPos c2 = mount2.relative(side, 2).relative(side.getClockWise());
            helper.setBlock(c1, connector(side.getCounterClockWise()));
            helper.setBlock(c2, connector(side.getClockWise()));
            helper.assertTrue(LinkManager.connect(helper.getBlockEntity(c1), upper) == LinkManager.Result.OK, "link lower rotor");
            helper.assertTrue(LinkManager.connect(helper.getBlockEntity(c2), repeater) == LinkManager.Result.OK, "link upper rotor");
        }
        final double[] thrust = new double[4];
        // symmetric blades push only with pitch: the collective is up from the start
        helper.setBlock(upperPos.north(), Blocks.REDSTONE_BLOCK);

        helper.startSequence()
                .thenExecuteAfter(2, () -> addMotor(helper, lowerPos.below(), 32))
                .thenExecuteAfter(60, () -> {
                    final RotorMountBlockEntity m1 = helper.getBlockEntity(mount1);
                    final RotorMountBlockEntity m2 = helper.getBlockEntity(mount2);
                    final String info = coaxialInfo(m1, m2);
                    AeroSwashplate.LOGGER.info("[gametest] reverse off: {}", info);
                    helper.assertTrue(m1.isAssembled() && m2.isAssembled(), "both rotors should be assembled, " + info);
                    helper.assertTrue(Math.abs(m1.getRotorRpm() - 32) < 3 && Math.abs(m2.getRotorRpm() - 32) < 3,
                            "without the reverse both rotors turn the same way, " + info);
                    helper.assertTrue(Math.abs(m1.getAxialTorque() + m2.getAxialTorque())
                                    > 0.9 * (Math.abs(m1.getAxialTorque()) + Math.abs(m2.getAxialTorque())) && Math.abs(m1.getAxialTorque()) > 1.0,
                            "turning the same way, the torques add up, " + info);
                    repeater.setReversing(true);
                })
                .thenExecuteAfter(60, () -> {
                    final RotorMountBlockEntity m1 = helper.getBlockEntity(mount1);
                    final RotorMountBlockEntity m2 = helper.getBlockEntity(mount2);
                    final String info = coaxialInfo(m1, m2);
                    AeroSwashplate.LOGGER.info("[gametest] reverse on: {}", info);
                    helper.assertTrue(m1.isAssembled() && m2.isAssembled(), "both rotors should stay assembled, " + info);
                    helper.assertTrue(Math.abs(m1.getRotorRpm() - 32) < 3 && Math.abs(m2.getRotorRpm() + 32) < 3,
                            "with the reverse the upper rotor turns the other way, " + info);
                    helper.assertTrue(m2.isMirrored() && !m1.isMirrored(), "the upper rotor should be mirrored, " + info);
                    helper.assertTrue(m1.getRotorThrust() > 50 && Math.abs(m2.getRotorThrust() - m1.getRotorThrust()) < 0.05 * m1.getRotorThrust(),
                            "the mirrored rotor pushes like the other one, " + info);
                    helper.assertTrue(Math.abs(m1.getAxialTorque() + m2.getAxialTorque()) < 0.05 * Math.abs(m1.getAxialTorque()),
                            "the torques should cancel, " + info);
                    thrust[0] = m1.getRotorThrust();
                    thrust[1] = m2.getRotorThrust();
                    upper.setPitchRange(15);
                })
                .thenExecuteAfter(40, () -> {
                    final RotorMountBlockEntity m1 = helper.getBlockEntity(mount1);
                    final RotorMountBlockEntity m2 = helper.getBlockEntity(mount2);
                    final String info = String.format(Locale.ROOT, "thrust %.1f -> %.1f / %.1f -> %.1f, %s", thrust[0], m1.getRotorThrust(),
                            thrust[1], m2.getRotorThrust(), coaxialInfo(m1, m2));
                    AeroSwashplate.LOGGER.info("[gametest] reverse on, collective: {}", info);
                    helper.assertTrue(m1.getRotorThrust() > thrust[0] * 1.2 && m2.getRotorThrust() > thrust[1] * 1.2,
                            "the collective should raise the thrust of both rotors, " + info);
                    helper.assertTrue(Math.abs(m1.getAxialTorque() + m2.getAxialTorque()) < 0.05 * Math.abs(m1.getAxialTorque()),
                            "the torques should still cancel, " + info);
                    // the tie rods keep the repeater parallel to the ring of the lower rotor
                    final Vector3d side = new Vector3d(1, 0, 0);
                    final double expected = upper.ringLift(side) - RingBlockEntity.RING_ARM * Math.toRadians(upper.getFollowerOffset())
                            + RingBlockEntity.RING_ARM * Math.toRadians(repeater.getDifferentialDegrees() / 2.0);
                    helper.assertTrue(upper.ringLift(side) > 0.05 && Math.abs(repeater.ringLift(side) - expected) < 1.0e-6,
                            "the repeater should rise with the ring of the lower rotor, " + repeater.ringLift(side) + " / " + upper.ringLift(side));
                    for (final BladeHinge hinge : m2.getHub().getHinges()) {
                        helper.assertTrue(hinge.edge() > 0, "the upper rotor should be linked on its leading edge, " + hinge.side());
                    }
                    thrust[2] = m1.getRotorThrust();
                    thrust[3] = m2.getRotorThrust();
                    helper.setBlock(repeaterPos.north(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(40, () -> {
                    final RotorMountBlockEntity m1 = helper.getBlockEntity(mount1);
                    final RotorMountBlockEntity m2 = helper.getBlockEntity(mount2);
                    final String info = String.format(Locale.ROOT, "thrust %.1f -> %.1f / %.1f -> %.1f, %s", thrust[2], m1.getRotorThrust(),
                            thrust[3], m2.getRotorThrust(), coaxialInfo(m1, m2));
                    AeroSwashplate.LOGGER.info("[gametest] reverse on, differential: {}", info);
                    helper.assertTrue(m2.getRotorThrust() > thrust[3] * 1.05 && m1.getRotorThrust() < thrust[2] * 0.95,
                            "the upper rotor should get more and the lower one less, " + info);
                    helper.assertTrue(Math.abs(m1.getAxialTorque() + m2.getAxialTorque()) > 0.05 * Math.abs(m1.getAxialTorque()),
                            "the differential should leave a torque to turn the body with, " + info);
                })
                .thenSucceed();
    }

    /**
     * A ring is placed along the face clicked on (like the rotor mount), sneaking takes the looking direction, and a
     * wrench turns it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void ringsArePlacedAlongTheClickedFace(final GameTestHelper helper) {
        final Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        final BlockPos support = helper.absolutePos(new BlockPos(4, 2, 4));
        helper.setBlock(new BlockPos(4, 2, 4), Blocks.STONE);
        for (final Block block : List.of(AeroRegistry.SWASHPLATE.get(), AeroRegistry.UPPER_RING.get(),
                AeroRegistry.REPEATER_RING.get())) {
            final ItemStack stack = new ItemStack(block);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            for (final Direction face : Direction.values()) {
                final BlockHitResult hit = new BlockHitResult(
                        Vec3.atCenterOf(support).add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5)),
                        face, support, false);
                final BlockPlaceContext context = new BlockPlaceContext(
                        player, InteractionHand.MAIN_HAND, stack, hit);
                final BlockState state = block.getStateForPlacement(context);
                helper.assertTrue(state != null && AbstractRingBlock.rotorSide(state) == face,
                        block.getDescriptionId() + " clicked on " + face + " should face its rotor side " + face + ", got " + state);
            }
        }
        // the wrench turns a ring about the face it is used on
        final BlockState vertical = AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y);
        final BlockState turned = ((IWrenchable) AeroRegistry.SWASHPLATE.get())
                .getRotatedBlockState(vertical, Direction.NORTH);
        helper.assertTrue(turned.getValue(RotatedPillarKineticBlock.AXIS) != Direction.Axis.Y, "the wrench should lay the ring on its side, got " + turned);
        helper.succeed();
    }

    /**
     * The tilt ring and the thrust ring on it work as one swashplate: both rings always have the same height and tilt
     * (the collective of the thrust ring raises both, the tilt ring tilts both).
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void tiltAndThrustRingsMoveTogether(final GameTestHelper helper) {
        final BlockPos lowerPos = new BlockPos(3, 2, 3);
        final BlockPos upperPos = lowerPos.above();
        helper.setBlock(lowerPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(upperPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        addMotor(helper, lowerPos.below(), 16);
        ((InputRingBlockEntity) helper.getBlockEntity(upperPos)).setPlusSide(Direction.EAST);
        helper.setBlock(upperPos.east(), Blocks.REDSTONE_BLOCK);
        helper.setBlock(lowerPos.north(), Blocks.REDSTONE_BLOCK);
        helper.startSequence()
                .thenExecuteAfter(40, () -> {
                    final SwashplateBlockEntity lower = helper.getBlockEntity(lowerPos);
                    final UpperRingBlockEntity upper = helper.getBlockEntity(upperPos);
                    double min = Double.POSITIVE_INFINITY;
                    double max = Double.NEGATIVE_INFINITY;
                    double sum = 0.0;
                    for (int i = 0; i < 8; i++) {
                        final Vector3d direction = upper.ringDirection(i * Math.PI / 4.0);
                        helper.assertTrue(Math.abs(lower.ringLift(direction) - upper.ringLift(direction)) < 1.0e-9,
                                "both rings should have the same height at " + i + ": " + lower.ringLift(direction) + " / " + upper.ringLift(direction));
                        min = Math.min(min, upper.ringLift(direction));
                        max = Math.max(max, upper.ringLift(direction));
                        sum += upper.ringLift(direction);
                    }
                    helper.assertTrue(sum / 8 > 0.05 && max - min > 0.05, "the rings should be raised and tilted, " + min + ".." + max);
                    // the turning ring sits at the bottom of the thrust ring, the still one at the top of the tilt ring
                    helper.assertTrue(upper.restOffset() < 0 && lower.restOffset() > 0, "the rings should meet at the joint");
                })
                .thenSucceed();
    }

    /**
     * Rings stacked for a rotor under them turn their casing to it by themselves.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void ringsTurnTheirCasingToTheRotor(final GameTestHelper helper) {
        final BlockPos mountPos = new BlockPos(3, 2, 3);
        final BlockPos upperPos = mountPos.above();
        final BlockPos lowerPos = upperPos.above();
        helper.setBlock(mountPos, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.DOWN));
        helper.setBlock(upperPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(lowerPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.startSequence()
                .thenExecuteAfter(25, () -> {
                    for (final BlockPos pos : List.of(upperPos, lowerPos)) {
                        final BlockState state = helper.getBlockState(pos);
                        helper.assertTrue(AbstractRingBlock.rotorSide(state) == Direction.DOWN,
                                "the ring at " + pos + " should face the rotor under it, " + state);
                    }
                })
                .thenSucceed();
    }

    /**
     * A link to a ring made by an older version (joint in the middle of the ring block) is fitted once to the joint on
     * the visible ring, so the blade keeps its pitch.
     */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void oldRingLinksAreFitted(final GameTestHelper helper) {
        final BlockPos ringPos = new BlockPos(3, 2, 3);
        helper.setBlock(ringPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(new BlockPos(5, 2, 3), Blocks.OAK_PLANKS);
        helper.setBlock(new BlockPos(5, 3, 3), connector(Direction.UP));
        final double[] lengths = new double[1];
        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    final LinkConnectorBlockEntity connector = helper.getBlockEntity(new BlockPos(5, 3, 3));
                    final UpperRingBlockEntity ring = helper.getBlockEntity(ringPos);
                    helper.assertTrue(LinkManager.connect(connector, ring) == LinkManager.Result.OK, "link");
                    final Link link = connector.getLinks().get(0);
                    lengths[0] = link.length();
                    // as saved by the older version: measured to the middle of the block, without a geometry
                    final double old = LinkManager.connectorWorld(connector, false).distance(ring.legacyRingPointWorld(link.other().azimuth()));
                    helper.assertTrue(Math.abs(old - lengths[0]) > 0.05, "the joint should have moved, " + old + " / " + lengths[0]);
                    final HolderLookup.Provider registries = helper.getLevel().registryAccess();
                    final CompoundTag tag = connector.saveWithoutMetadata(registries);
                    final CompoundTag saved = tag.getList("Links", Tag.TAG_COMPOUND).getCompound(0);
                    saved.putDouble("Length", old);
                    saved.remove("Geometry");
                    connector.loadWithComponents(tag, registries);
                    helper.assertTrue(connector.getLinks().get(0).geometry() < Link.GEOMETRY, "the link should be old now");
                })
                .thenExecuteAfter(3, () -> {
                    final LinkConnectorBlockEntity connector = helper.getBlockEntity(new BlockPos(5, 3, 3));
                    final Link link = connector.getLinks().get(0);
                    helper.assertTrue(link.geometry() == Link.GEOMETRY && Math.abs(link.length() - lengths[0]) < 1.0e-6,
                            "the old link should be fitted to the new joint, " + link.length() + " / " + lengths[0]);
                })
                .thenSucceed();
    }

    /**
     * Only symmetric sails are blades: blades of Create sails make no thrust. Symmetric blades make none without pitch,
     * push with the thrust ring raised and push the other way with it lowered (reverse thrust): in the down-and-up mode
     * no signal lowers the ring by the full pitch.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void symmetricSailsPushBothWays(final GameTestHelper helper) {
        final double[][] thrust = new double[2][3];
        final BlockPos[] mounts = {new BlockPos(2, 3, 2), new BlockPos(6, 3, 6)};
        for (int k = 0; k < 2; k++) {
            final BlockPos mountPos = mounts[k];
            helper.setBlock(mountPos.below(2), AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
            helper.setBlock(mountPos.below(), AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
            helper.setBlock(mountPos, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
            final BlockState blade = k == 0 ? AllBlocks.SAIL.getDefaultState().setValue(SailBlock.FACING, Direction.UP) : sail();
            for (final Direction side : Direction.Plane.HORIZONTAL) {
                helper.setBlock(mountPos.relative(side), blade);
                final BlockPos c = mountPos.relative(side).relative(side.getCounterClockWise());
                helper.setBlock(c, connector(side.getCounterClockWise()));
                helper.assertTrue(LinkManager.connect(helper.getBlockEntity(c), helper.getBlockEntity(mountPos.below())) == LinkManager.Result.OK, "link");
            }
        }
        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    for (final BlockPos mountPos : mounts) {
                        addMotor(helper, mountPos.below(3), 32);
                    }
                })
                .thenExecuteAfter(60, () -> {
                    for (int k = 0; k < 2; k++) {
                        final RotorMountBlockEntity mount = helper.getBlockEntity(mounts[k]);
                        helper.assertTrue(mount.isAssembled() && mount.getHub() != null && mount.getHub().getHinges().size() == 4,
                                (k == 0 ? "Create" : "symmetric") + " sails should make four blades");
                        thrust[k][0] = mount.getRotorThrust();
                        final UpperRingBlockEntity ring = helper.getBlockEntity(mounts[k].below());
                        ring.setRangeMode(UpperRingBlockEntity.RangeMode.BOTH);
                    }
                })
                .thenExecuteAfter(40, () -> {
                    for (int k = 0; k < 2; k++) {
                        thrust[k][1] = ((RotorMountBlockEntity) helper.getBlockEntity(mounts[k])).getRotorThrust();
                        ((InputRingBlockEntity) helper.getBlockEntity(mounts[k].below())).setPlusSide(Direction.EAST);
                        helper.setBlock(mounts[k].below().east(), Blocks.REDSTONE_BLOCK);
                    }
                })
                .thenExecuteAfter(40, () -> {
                    final RotorMountBlockEntity create = helper.getBlockEntity(mounts[0]);
                    final RotorMountBlockEntity symmetric = helper.getBlockEntity(mounts[1]);
                    for (int k = 0; k < 2; k++) {
                        thrust[k][2] = ((RotorMountBlockEntity) helper.getBlockEntity(mounts[k])).getRotorThrust();
                    }
                    final String info = String.format(Locale.ROOT, "Create sails %.1f / %.1f / %.1f (%d working), symmetric sails %.1f / %.1f / %.1f (%d working)",
                            thrust[0][0], thrust[0][1], thrust[0][2], create.getWorkingSails(), thrust[1][0], thrust[1][1], thrust[1][2],
                            symmetric.getWorkingSails());
                    AeroSwashplate.LOGGER.info("[gametest] sails (flat / lowered / raised): {}", info);
                    helper.assertTrue(create.getWorkingSails() == 0 && Math.abs(thrust[0][1]) < 1 && Math.abs(thrust[0][2]) < 1,
                            "Create sails should not be blades, " + info);
                    helper.assertTrue(symmetric.getWorkingSails() == 4 && Math.abs(thrust[1][0]) < 5, "flat symmetric blades should make no thrust, " + info);
                    helper.assertTrue(thrust[1][1] < -20, "the lowered ring should reverse the thrust, " + info);
                    helper.assertTrue(thrust[1][2] > 20 && Math.abs(thrust[1][2] + thrust[1][1]) < 0.15 * thrust[1][2],
                            "the raised ring should push as hard the other way, " + info);
                })
                .thenSucceed();
    }

    /**
     * The same rings lying on their side: a rotor on a horizontal shaft (a pusher or a tail rotor). The upper ring
     * raises the pitch of every blade and the thrust, the lower ring tilts it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void horizontalRingsWork(final GameTestHelper helper) {
        final BlockPos lowerPos = new BlockPos(2, 4, 4);
        final BlockPos upperPos = lowerPos.east();
        final BlockPos mountPos = upperPos.east();
        helper.setBlock(lowerPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.X));
        helper.setBlock(upperPos, InputRingBlock.withPlusSide(
                AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.X), Direction.NORTH));
        helper.setBlock(mountPos, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.EAST));
        final UpperRingBlockEntity upper = helper.getBlockEntity(upperPos);
        for (final Direction side : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.UP, Direction.DOWN}) {
            for (int r = 1; r <= 2; r++) {
                helper.setBlock(mountPos.relative(side, r), SimBlocks.WHITE_SYMMETRIC_SAIL.getDefaultState()
                        .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
            }
            // the leading edge: the blades turn right-handed about +X
            final Vector3d motion = new Vector3d(1, 0, 0).cross(side.getStepX(), side.getStepY(), side.getStepZ());
            final Direction edge = Direction.getNearest(motion.x, motion.y, motion.z);
            final BlockPos connector = mountPos.relative(side, 2).relative(edge);
            helper.setBlock(connector, connector(edge));
            helper.assertTrue(LinkManager.connect(helper.getBlockEntity(connector), upper) == LinkManager.Result.OK, "linking " + side);
        }
        final double[] thrust = new double[2];

        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    helper.setBlock(lowerPos.west(), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.EAST));
                    final SmartBlockEntity motor = helper.getBlockEntity(lowerPos.west());
                    motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(32);
                })
                .thenExecuteAfter(60, () -> {
                    final RotorMountBlockEntity mount = helper.getBlockEntity(mountPos);
                    final String info = String.format(Locale.ROOT, "rpm %.1f thrust %.1f hinges %s", mount.getRotorRpm(), mount.getRotorThrust(),
                            mount.getHub() != null ? hinges(mount.getHub()) : "-");
                    AeroSwashplate.LOGGER.info("[gametest] horizontal (neutral): {}", info);
                    helper.assertTrue(mount.isAssembled() && mount.getHub() != null && mount.getHub().getHinges().size() == 4,
                            "the mount should be assembled with four blades, " + info);
                    helper.assertTrue(mount.getUpperRing() == upper && mount.getSwashplate() != null && upper.findBearing() == mount,
                            "the mount should find both rings on its shaft, " + info);
                    helper.assertTrue(Math.abs(mount.getRotorRpm() - 32) < 3, "the rotor should turn, " + info);
                    thrust[0] = mount.getRotorThrust();
                    helper.setBlock(upperPos.north(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(40, () -> {
                    final RotorMountBlockEntity mount = helper.getBlockEntity(mountPos);
                    final String info = String.format(Locale.ROOT, "collective %.1f thrust %.1f -> %.1f%s", upper.getCollectiveDegrees(),
                            thrust[0], mount.getRotorThrust(), hinges(mount.getHub()));
                    AeroSwashplate.LOGGER.info("[gametest] horizontal (collective): {}", info);
                    helper.assertTrue(mount.getRotorThrust() > thrust[0] * 1.2, "the upper ring should raise the thrust, " + info);
                    double min = Double.POSITIVE_INFINITY;
                    double max = Double.NEGATIVE_INFINITY;
                    for (final BladeHinge hinge : mount.getHub().getHinges()) {
                        min = Math.min(min, Math.toDegrees(hinge.angle()));
                        max = Math.max(max, Math.toDegrees(hinge.angle()));
                    }
                    helper.assertTrue(Math.abs(min) > 2.0 && Math.signum(min) == Math.signum(max) && max - min < 1.0,
                            "every blade should get the same pitch, " + info);
                    thrust[1] = mount.getRotorThrust();
                    helper.setBlock(upperPos.north(), Blocks.AIR);
                    helper.setBlock(lowerPos.north(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(40, () -> {
                    final RotorMountBlockEntity mount = helper.getBlockEntity(mountPos);
                    final String info = String.format(Locale.ROOT, "cyclic %.1f° side %s thrust tilt %.1f° %s%s", mount.getCyclicPitchDegrees(),
                            mount.getCyclicSide(), mount.getThrustTiltDegrees(), mount.getThrustTiltSide(), hinges(mount.getHub()));
                    AeroSwashplate.LOGGER.info("[gametest] horizontal (cyclic): {}", info);
                    helper.assertTrue(mount.getCyclicPitchDegrees() > 2.0, "the lower ring should give cyclic pitch, " + info);
                    helper.assertTrue(mount.getCyclicSide() != null && mount.getCyclicSide().getAxis() != Direction.Axis.X,
                            "the cyclic pitch should lie across the shaft, " + info);
                })
                .thenSucceed();
    }

    /**
     * Assembling and disassembling a craft (with a Simulated swivel bearing) and its rotor mount keeps the links and
     * drops no link items: blocks in a sub-level live in its plot, far away, so the plots are searched as well.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void assemblyDropsNoLinkItems(final GameTestHelper helper) {
        final BlockPos bearingPos = new BlockPos(4, 1, 4);
        final BlockPos motorPos = bearingPos.above();
        final BlockPos lowerPos = motorPos.above();
        final BlockPos upperPos = lowerPos.above();
        final BlockPos mountPos = upperPos.above();
        helper.setBlock(bearingPos, SimBlocks.SWIVEL_BEARING.getDefaultState()
                .setValue(SwivelBearingBlock.FACING, Direction.UP));
        addMotor(helper, motorPos, 0);
        helper.setBlock(lowerPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(upperPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(mountPos, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        final UpperRingBlockEntity upper = helper.getBlockEntity(upperPos);
        glue(helper, motorPos, mountPos);
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 2; r++) {
                helper.setBlock(mountPos.relative(side, r), sail());
            }
            final BlockPos c = mountPos.relative(side, 2).relative(side.getCounterClockWise());
            helper.setBlock(c, connector(side.getCounterClockWise()));
            helper.assertTrue(LinkManager.connect(helper.getBlockEntity(c), upper) == LinkManager.Result.OK, "link");
            glue(helper, mountPos, mountPos.relative(side, 2));
        }
        final SwivelBearingBlockEntity bearing = helper.getBlockEntity(bearingPos);
        final java.util.UUID ringId = upper.linkPointId();
        final List<RotorMountBlockEntity> mount = new ArrayList<>();

        helper.startSequence()
                .thenExecuteAfter(2, () -> bearing.assembleNextTick = true)
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(bearing.isAssembled(), "the craft should be assembled");
                    assertNoLinkItems(helper, "assembling the craft");
                    SmartBlockEntity motor = null;
                    final ServerSubLevel body = (ServerSubLevel)
                            SubLevelContainer.getContainer(helper.getLevel()).getSubLevel(bearing.getSubLevelID());
                    for (final PlotChunkHolder holder : body.getPlot().getLoadedChunks()) {
                        for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                            if (blockEntity instanceof final RotorMountBlockEntity found) {
                                mount.add(found);
                            } else if (blockEntity instanceof final CreativeMotorBlockEntity found) {
                                motor = found;
                            }
                        }
                    }
                    helper.assertTrue(motor != null && mount.size() == 1, "the motor and the mount should be on the craft");
                    helper.assertTrue(linkCount(helper, ringId) == 4, "the links should be kept, " + linkCount(helper, ringId));
                    motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(16);
                })
                .thenExecuteAfter(20, () -> {
                    helper.assertTrue(mount.get(0).isAssembled(), "the rotor mount should be assembled");
                    assertNoLinkItems(helper, "assembling the rotor mount");
                    helper.assertTrue(linkCount(helper, ringId) == 4, "the links should be kept, " + linkCount(helper, ringId));
                    mount.get(0).assembleNextTick = true;
                })
                .thenExecuteAfter(10, () -> {
                    helper.assertTrue(!mount.get(0).isAssembled(), "the rotor mount should be disassembled");
                    assertNoLinkItems(helper, "disassembling the rotor mount");
                    helper.assertTrue(linkCount(helper, ringId) == 4, "the links should be kept, " + linkCount(helper, ringId));
                    bearing.assembleNextTick = true;
                })
                .thenExecuteAfter(10, () -> {
                    helper.assertTrue(!bearing.isAssembled(), "the craft should be disassembled");
                    assertNoLinkItems(helper, "disassembling the craft");
                    helper.assertTrue(linkCount(helper, ringId) == 4, "the links should be kept, " + linkCount(helper, ringId));
                })
                .thenSucceed();
    }

    private static void assertNoLinkItems(final GameTestHelper helper, final String when) {
        // around this test, or in the plots of the sub-levels far away (other tests drop links on purpose)
        final AABB around = helper.getBounds().inflate(8.0);
        final List<? extends ItemEntity> items = helper.getLevel().getEntities(EntityType.ITEM, e ->
                (e.getItem().is(AeroRegistry.LINK_ITEM.get()) || e.getItem().is(AeroRegistry.LINK_CONNECTOR.get().asItem()))
                        && (around.contains(e.position()) || Math.abs(e.getX()) > 1.0e6 || Math.abs(e.getZ()) > 1.0e6));
        final StringBuilder where = new StringBuilder();
        for (final ItemEntity item : items) {
            where.append(' ').append(item.getItem()).append('@').append(item.blockPosition().toShortString());
        }
        helper.assertTrue(items.isEmpty(), when + " should drop no link items, dropped" + where);
    }

    /**
     * @return the links of the loaded connectors of the level that end on the given ring
     */
    private static int linkCount(final GameTestHelper helper, final java.util.UUID ring) {
        int links = 0;
        for (final LinkConnectorBlockEntity connector : LinkRegistry.connectors(helper.getLevel())) {
            for (final Link link : connector.getLinks()) {
                if (link.other().id().equals(ring)) {
                    links++;
                }
            }
        }
        return links;
    }

    /**
     * The whole coaxial craft on a free turntable (an unlocked swivel bearing): built like a flying craft with its
     * motor inside, it is free to turn about the shaft. Two rotors turning the same way turn the body; with the
     * repeater reversing the upper rotor it stays put.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void coaxialBodyTurnsWithoutReverse(final GameTestHelper helper) {
        coaxialOnTurntable(helper, false, false);
    }

    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void coaxialBodyStaysWithReverse(final GameTestHelper helper) {
        coaxialOnTurntable(helper, true, false);
    }

    /**
     * The reverse switched on while the craft flies: the upper rotor turns round, and the craft stays.
     */
    @GameTest(template = EMPTY, timeoutTicks = 700)
    public static void reverseSwitchedOnAFlyingCraft(final GameTestHelper helper) {
        coaxialOnTurntable(helper, true, true);
    }

    /**
     * The thrust ring in its "down and up" mode without a signal: both rotors push back (reverse thrust), and their
     * torques still cancel.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void coaxialStaysWithReverseThrust(final GameTestHelper helper) {
        coaxialOnTurntable(helper, true, false, false, true, null);
    }

    /**
     * The repeater right on the lower rotor mount, the rotors two blocks apart: such a stack turned the craft a few
     * degrees a second, until the hubs carried their blades along themselves.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void coaxialStaysWithRotorsClose(final GameTestHelper helper) {
        coaxialOnTurntable(helper, true, false, true, false, null, 96, true);
    }

    /**
     * Builds the coaxial craft of the turntable tests on a swivel bearing (not yet assembled): a plate with the motor,
     * the tilt and thrust rings, the lower rotor mount, shafts, the repeater ring and the upper rotor mount, four blades
     * of two sails on each rotor linked to their ring.
     *
     * @return the swivel bearing under the craft
     */
    static SwivelBearingBlockEntity buildCoaxialCraft(
            final GameTestHelper helper, final boolean reverse, final boolean switchLater, final boolean collective,
            final boolean both, @Nullable final Direction cyclic, final boolean tight, final boolean single) {
        final BlockPos turntablePos = new BlockPos(4, 1, 4);
        final BlockPos motorPos = turntablePos.above();
        final BlockPos lowerPos = motorPos.above();
        final BlockPos upperPos = lowerPos.above();
        final BlockPos mount1 = upperPos.above();
        // two shafts between the lower rotor mount and the repeater (the rotors four blocks apart), or none
        final BlockPos repeaterPos = mount1.above(tight ? 1 : 3);
        final BlockPos mount2 = repeaterPos.above();
        if (!tight && !single) {
            helper.setBlock(mount1.above(), AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
            helper.setBlock(mount1.above(2), AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        }
        helper.setBlock(turntablePos, SimBlocks.SWIVEL_BEARING.getDefaultState()
                .setValue(SwivelBearingBlock.FACING, Direction.UP));
        // the body: a plate with the motor in its middle, the stack of rings and rotors on it
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx != 0 || dz != 0) {
                    helper.setBlock(motorPos.offset(dx, 0, dz), Blocks.SMOOTH_STONE);
                }
            }
        }
        addMotor(helper, motorPos, 0);
        helper.setBlock(lowerPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(upperPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(mount1, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        if (!single) {
            helper.setBlock(repeaterPos, AeroRegistry.REPEATER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
            helper.setBlock(mount2, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        }
        final UpperRingBlockEntity upper = helper.getBlockEntity(upperPos);
        final RepeaterRingBlockEntity repeater = single ? null : helper.getBlockEntity(repeaterPos);
        if (repeater != null) {
            repeater.setReversing(reverse && !switchLater);
        }
        // the collective up (symmetric blades push only with pitch), from redstone on the craft right under the blades:
        // the pitched blades must not brush against it
        helper.setBlock(upperPos.north(), collective ? Blocks.REDSTONE_BLOCK : Blocks.OAK_PLANKS);
        if (both) {
            upper.setRangeMode(UpperRingBlockEntity.RangeMode.BOTH);
        }
        if (cyclic != null) {
            helper.setBlock(lowerPos.relative(cyclic), Blocks.REDSTONE_BLOCK);
        }
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 2; r++) {
                helper.setBlock(mount1.relative(side, r), sail());
                if (!single) {
                    helper.setBlock(mount2.relative(side, r), sail());
                }
            }
            final BlockPos c1 = mount1.relative(side, 2).relative(side.getCounterClockWise());
            final BlockPos c2 = mount2.relative(side, 2).relative(reverse ? side.getClockWise() : side.getCounterClockWise());
            helper.setBlock(c1, connector(side.getCounterClockWise()));
            helper.assertTrue(LinkManager.connect(helper.getBlockEntity(c1), upper) == LinkManager.Result.OK, "link lower rotor");
            if (!single) {
                helper.setBlock(c2, connector(reverse ? side.getClockWise() : side.getCounterClockWise()));
                helper.assertTrue(LinkManager.connect(helper.getBlockEntity(c2), repeater) == LinkManager.Result.OK, "link upper rotor");
            }
        }
        // glued like a craft: the plate, the column, and every blade on its own (blades must not stick together)
        glue(helper, motorPos.offset(-1, 0, -1), motorPos.offset(1, 0, 1));
        glue(helper, motorPos, single ? mount1 : mount2);
        glue(helper, upperPos, upperPos.north());
        if (cyclic != null) {
            glue(helper, lowerPos, lowerPos.relative(cyclic));
        }
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (final BlockPos mount : single ? List.of(mount1) : List.of(mount1, mount2)) {
                glue(helper, mount, mount.relative(side, 2));
                final Direction edge = reverse && mount.equals(mount2) ? side.getClockWise() : side.getCounterClockWise();
                glue(helper, mount.relative(side, 2), mount.relative(side, 2).relative(edge));
            }
        }
        return helper.getBlockEntity(turntablePos);
    }

    private static void coaxialOnTurntable(final GameTestHelper helper, final boolean reverse, final boolean switchLater) {
        coaxialOnTurntable(helper, reverse, switchLater, true, false, null);
    }

    /**
     * @param collective whether a redstone block raises the thrust ring
     * @param both       the thrust ring in its "down and up" mode (no signal: reverse thrust)
     * @param cyclic     the side of the tilt ring a redstone block powers, null for none
     */
    private static void coaxialOnTurntable(final GameTestHelper helper, final boolean reverse, final boolean switchLater,
                                           final boolean collective, final boolean both, @Nullable final Direction cyclic) {
        coaxialOnTurntable(helper, reverse, switchLater, collective, both, cyclic, 32, false);
    }

    private static void coaxialOnTurntable(final GameTestHelper helper, final boolean reverse, final boolean switchLater,
                                           final boolean collective, final boolean both, @Nullable final Direction cyclic,
                                           final int rpm, final boolean tight) {
        coaxialOnTurntable(helper, reverse, switchLater, collective, both, cyclic, rpm, tight, false);
    }

    /**
     * @param rpm    speed of the motor
     * @param tight  the repeater right on the lower rotor mount, without the two shafts between them
     * @param single only the lower rotor (no repeater, no upper rotor)
     */
    private static void coaxialOnTurntable(final GameTestHelper helper, final boolean reverse, final boolean switchLater,
                                           final boolean collective, final boolean both, @Nullable final Direction cyclic,
                                           final int rpm, final boolean tight, final boolean single) {
        final SwivelBearingBlockEntity turntable =
                buildCoaxialCraft(helper, reverse, switchLater, collective, both, cyclic, tight, single);
        // free to turn
        turntable.getBehaviour(ScrollValueBehaviour.TYPE).setValue(3);
        turntable.assembleNextTick = true;

        final List<RotorMountBlockEntity> mounts = new ArrayList<>();
        final List<RepeaterRingBlockEntity> repeaters = new ArrayList<>();
        final double[] yaw = new double[3];
        final boolean[] tracking = new boolean[1];
        // torque balance over the window: sum of the two rotors and the torque of one rotor, summed per tick
        final double[] balance = new double[3];
        final boolean[] window = new boolean[1];
        helper.onEachTick(() -> {
            if (!tracking[0]) {
                return;
            }
            final double now = bodyYaw(helper, turntable);
            double delta = now - yaw[1];
            delta -= Math.round(delta / 360.0) * 360.0;
            yaw[0] += delta;
            yaw[1] = now;
            if (window[0] && mounts.size() == 2) {
                balance[0] += mounts.get(0).getAxialTorque() + mounts.get(1).getAxialTorque();
                balance[1] += Math.abs(mounts.get(0).getAxialTorque());
                balance[2]++;
            }
        });

        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(turntable.isAssembled(), "the craft should be on the turntable");
                    final ServerSubLevel body = (ServerSubLevel)
                            SubLevelContainer.getContainer(helper.getLevel()).getSubLevel(turntable.getSubLevelID());
                    SmartBlockEntity motor = null;
                    for (final PlotChunkHolder holder : body.getPlot().getLoadedChunks()) {
                        for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                            if (blockEntity instanceof final RotorMountBlockEntity mount) {
                                mounts.add(mount);
                            } else if (blockEntity instanceof final CreativeMotorBlockEntity found) {
                                motor = found;
                            } else if (blockEntity instanceof final RepeaterRingBlockEntity found) {
                                repeaters.add(found);
                            }
                        }
                    }
                    mounts.sort(java.util.Comparator.comparingInt(m -> m.getBlockPos().getY()));
                    helper.assertTrue(motor != null && mounts.size() == (single ? 1 : 2), "the motor and both rotor mounts should be on the body");
                    motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
                    yaw[1] = bodyYaw(helper, turntable);
                    tracking[0] = true;
                })
                .thenExecuteAfter(40, () -> {
                    if (switchLater) {
                        final RotorMountBlockEntity m1 = mounts.get(0);
                        final RotorMountBlockEntity m2 = mounts.get(1);
                        final String info = coaxialInfo(m1, m2);
                        AeroSwashplate.LOGGER.info("[gametest] turntable, before the reverse: {}", info);
                        helper.assertTrue(Math.abs(m1.getRotorRpm() - m2.getRotorRpm()) < 3 && m1.isAssembled() && m2.isAssembled(),
                                "before the reverse both rotors turn the same way, " + info);
                        helper.assertTrue(repeaters.size() == 1, "the repeater should be on the craft");
                        // as the value panel does it
                        repeaters.get(0).setReversing(true);
                    }
                })
                // the kick of the spin-up (or of the upper rotor turning round) is over
                .thenExecuteAfter(switchLater ? 200 : 100, () -> {
                    yaw[2] = yaw[0];
                    window[0] = true;
                })
                .thenExecuteAfter(100, () -> {
                    if (single) {
                        final RotorMountBlockEntity m = mounts.get(0);
                        final String info = String.format(Locale.ROOT, "body turned %.1f° in 5 s (%.1f° since the start), rpm %.1f thrust %.1f torque %.2f",
                                yaw[0] - yaw[2], yaw[0], m.getRotorRpm(), m.getRotorThrust(), m.getAxialTorque());
                        AeroSwashplate.LOGGER.info("[gametest] turntable, one rotor: {}", info);
                        // The rotor turns about +Y and the air holds it back: the craft takes that torque and turns the
                        // other way, on a free turntable until the rotor all but stands still in the air (32 RPM is
                        // 192°/s).
                        helper.assertTrue(yaw[0] - yaw[2] < -300.0, "one rotor should turn the craft against it, " + info);
                        return;
                    }
                    final RotorMountBlockEntity m1 = mounts.get(0);
                    final RotorMountBlockEntity m2 = mounts.get(1);
                    final double turned = yaw[0] - yaw[2];
                    final double imbalance = balance[0] / Math.max(1.0e-9, balance[1]);
                    final String info = String.format(Locale.ROOT, "body turned %.1f° in 5 s (%.1f° since the start), torques off by %.2f%%, %s",
                            turned, yaw[0], 100.0 * imbalance, coaxialInfo(m1, m2));
                    AeroSwashplate.LOGGER.info("[gametest] turntable, reverse {}{}: {}", reverse ? "on" : "off",
                            (collective ? "" : ", no collective") + ", " + rpm + " rpm" + (tight ? ", rotors close" : "") + (both ? ", down and up" : "") + (cyclic != null ? ", cyclic " + cyclic : ""), info);
                    helper.assertTrue(m1.isAssembled() && m2.isAssembled(), "both rotors should be assembled, " + info);
                    if (reverse) {
                        if (collective) {
                            helper.assertTrue(m1.getRotorThrust() > 50 && m2.getRotorThrust() > 50, "both rotors should push, " + info);
                        } else if (both) {
                            helper.assertTrue(m1.getRotorThrust() < -50 && m2.getRotorThrust() < -50, "both rotors should push back, " + info);
                        }
                        helper.assertTrue(Math.signum(m1.getRotorRpm()) == -Math.signum(m2.getRotorRpm()) && Math.abs(m2.getRotorRpm()) > 25,
                                "with the reverse the rotors should turn opposite ways, " + info);
                        // The physics cancels the torques of the two rotors (switched on in flight, once the body has
                        // been slowed down again); without the reverse it spins hundreds of degrees.
                        helper.assertTrue(Math.abs(imbalance) < 0.02, "the torques of the rotors should cancel, " + info);
                        helper.assertTrue(Math.abs(turned) < 1.0, "with the reverse the body should stay where it is, " + info);
                    } else {
                        // The body turns against the rotors (they turn about +Y), faster and faster: on a free turntable
                        // until the rotors stand still in the air.
                        helper.assertTrue(turned < -3.0, "two rotors turning the same way should turn the body against them, " + info);
                    }
                })
                .thenSucceed();
    }

    /**
     * The upper rotor turned the other way by a gearshift between the rotors (the reverse of the repeater is off), with
     * its connectors on its own leading edge or built exactly like the lower rotor: the torques cancel through the
     * physics, and the craft stays put.
     */
    @GameTest(template = EMPTY, timeoutTicks = 700)
    public static void coaxialWithGearshiftMirrored(final GameTestHelper helper) {
        coaxialWithGearshift(helper, true);
    }

    @GameTest(template = EMPTY, timeoutTicks = 700)
    public static void coaxialWithGearshiftBuiltAlike(final GameTestHelper helper) {
        coaxialWithGearshift(helper, false);
    }

    /**
     * The coaxial craft with a gearshift at the top speed of Create and no pitch: the blades hinged on the hubs spun
     * the craft a turn and more every second, at low pitch most of all (the air hardly damps the turning).
     */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void coaxialStaysAtTopSpeedWithoutPitch(final GameTestHelper helper) {
        coaxialWithGearshift(helper, false, false, false, null, 256);
    }

    /**
     * The same with cyclic pitch from the tilt ring.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void coaxialStaysAtTopSpeedWithCyclic(final GameTestHelper helper) {
        coaxialWithGearshift(helper, true, false, false, Direction.EAST, 256);
    }

    private static void coaxialWithGearshift(final GameTestHelper helper, final boolean mirroredConnectors) {
        coaxialWithGearshift(helper, mirroredConnectors, true, false, null, 32);
    }

    private static void coaxialWithGearshift(final GameTestHelper helper, final boolean mirroredConnectors, final boolean collective,
                                             final boolean both, @Nullable final Direction cyclic, final int rpm) {

        final BlockPos turntablePos = new BlockPos(4, 1, 4);
        final BlockPos motorPos = turntablePos.above();
        final BlockPos lowerPos = motorPos.above();
        final BlockPos upperPos = lowerPos.above();
        final BlockPos mount1 = upperPos.above();
        final BlockPos shaftPos = mount1.above();
        final BlockPos gearshiftPos = shaftPos.above();
        final BlockPos repeaterPos = gearshiftPos.above();
        final BlockPos mount2 = repeaterPos.above();
        helper.setBlock(turntablePos, SimBlocks.SWIVEL_BEARING.getDefaultState()
                .setValue(SwivelBearingBlock.FACING, Direction.UP));
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx != 0 || dz != 0) {
                    helper.setBlock(motorPos.offset(dx, 0, dz), Blocks.SMOOTH_STONE);
                }
            }
        }
        addMotor(helper, motorPos, 0);
        helper.setBlock(lowerPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(upperPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(mount1, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        helper.setBlock(shaftPos, AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        // a powered gearshift turns the shaft beyond it the other way
        helper.setBlock(gearshiftPos.east(), Blocks.REDSTONE_BLOCK);
        helper.setBlock(gearshiftPos, AllBlocks.GEARSHIFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y)
                .setValue(BlockStateProperties.POWERED, true));
        helper.setBlock(repeaterPos, AeroRegistry.REPEATER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(mount2, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        final UpperRingBlockEntity upper = helper.getBlockEntity(upperPos);
        final RepeaterRingBlockEntity repeater = helper.getBlockEntity(repeaterPos);
        repeater.setReversing(false);
        // the collective up: symmetric blades push only with pitch
        helper.setBlock(upperPos.north(), collective ? Blocks.REDSTONE_BLOCK : Blocks.OAK_PLANKS);
        if (both) {
            upper.setRangeMode(UpperRingBlockEntity.RangeMode.BOTH);
        }
        if (cyclic != null) {
            helper.setBlock(lowerPos.relative(cyclic), Blocks.REDSTONE_BLOCK);
        }
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 2; r++) {
                helper.setBlock(mount1.relative(side, r), sail());
                helper.setBlock(mount2.relative(side, r), sail());
            }
            final Direction upperEdge = mirroredConnectors ? side.getClockWise() : side.getCounterClockWise();
            final BlockPos c1 = mount1.relative(side, 2).relative(side.getCounterClockWise());
            final BlockPos c2 = mount2.relative(side, 2).relative(upperEdge);
            helper.setBlock(c1, connector(side.getCounterClockWise()));
            helper.setBlock(c2, connector(upperEdge));
            helper.assertTrue(LinkManager.connect(helper.getBlockEntity(c1), upper) == LinkManager.Result.OK, "link lower rotor");
            helper.assertTrue(LinkManager.connect(helper.getBlockEntity(c2), repeater) == LinkManager.Result.OK, "link upper rotor");
        }
        glue(helper, motorPos.offset(-1, 0, -1), motorPos.offset(1, 0, 1));
        glue(helper, motorPos, mount2);
        glue(helper, gearshiftPos, gearshiftPos.east());
        glue(helper, upperPos, upperPos.north());
        if (cyclic != null) {
            glue(helper, lowerPos, lowerPos.relative(cyclic));
        }
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (final BlockPos mount : List.of(mount1, mount2)) {
                glue(helper, mount, mount.relative(side, 2));
                final Direction edge = mirroredConnectors && mount.equals(mount2) ? side.getClockWise() : side.getCounterClockWise();
                glue(helper, mount.relative(side, 2), mount.relative(side, 2).relative(edge));
            }
        }
        final SwivelBearingBlockEntity turntable = helper.getBlockEntity(turntablePos);
        turntable.getBehaviour(ScrollValueBehaviour.TYPE).setValue(3);
        turntable.assembleNextTick = true;

        final List<RotorMountBlockEntity> mounts = new ArrayList<>();
        final List<RepeaterRingBlockEntity> repeaters = new ArrayList<>();
        final double[] yaw = new double[3];
        final boolean[] tracking = new boolean[1];
        final double[] balance = new double[3];
        final boolean[] window = new boolean[1];
        helper.onEachTick(() -> {
            if (!tracking[0]) {
                return;
            }
            final double now = bodyYaw(helper, turntable);
            double delta = now - yaw[1];
            delta -= Math.round(delta / 360.0) * 360.0;
            yaw[0] += delta;
            yaw[1] = now;
            if (window[0] && mounts.size() == 2) {
                balance[0] += mounts.get(0).getAxialTorque() + mounts.get(1).getAxialTorque();
                balance[1] += Math.abs(mounts.get(0).getAxialTorque());
                balance[2]++;
            }
        });

        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(turntable.isAssembled(), "the craft should be on the turntable");
                    final ServerSubLevel body = (ServerSubLevel)
                            SubLevelContainer.getContainer(helper.getLevel()).getSubLevel(turntable.getSubLevelID());
                    SmartBlockEntity motor = null;
                    for (final PlotChunkHolder holder : body.getPlot().getLoadedChunks()) {
                        for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                            if (blockEntity instanceof final RotorMountBlockEntity mount) {
                                mounts.add(mount);
                            } else if (blockEntity instanceof final CreativeMotorBlockEntity found) {
                                motor = found;
                            } else if (blockEntity instanceof final RepeaterRingBlockEntity found) {
                                repeaters.add(found);
                            }
                        }
                    }
                    mounts.sort(java.util.Comparator.comparingInt(m -> m.getBlockPos().getY()));
                    helper.assertTrue(motor != null && mounts.size() == 2 && repeaters.size() == 1, "the motor, both mounts and the repeater should be on the body");
                    motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
                    yaw[1] = bodyYaw(helper, turntable);
                    tracking[0] = true;
                })
                .thenExecuteAfter(100, () -> {
                    yaw[2] = yaw[0];
                    window[0] = true;
                })
                .thenExecuteAfter(200, () -> {
                    final RotorMountBlockEntity m1 = mounts.get(0);
                    final RotorMountBlockEntity m2 = mounts.get(1);
                    final double turned = yaw[0] - yaw[2];
                    final double imbalance = balance[0] / Math.max(1.0e-9, balance[1]);
                    final String info = String.format(Locale.ROOT, "body turned %.1f° in 10 s (%.1f° since the start), torques off by %.2f%%, differential %.2f°, %s",
                            turned, yaw[0], 100.0 * imbalance, repeaters.get(0).getDifferentialDegrees(), coaxialInfo(m1, m2));
                    AeroSwashplate.LOGGER.info("[gametest] gearshift ({}{}): {}", mirroredConnectors ? "mirrored" : "alike",
                            (collective ? "" : ", no collective") + (both ? ", down and up" : "") + (cyclic != null ? ", cyclic " + cyclic : "") + ", " + rpm + " rpm", info);
                    helper.assertTrue(Math.signum(m1.getRotorRpm()) == -Math.signum(m2.getRotorRpm()) && Math.abs(m2.getRotorRpm()) > 25,
                            "the gearshift should turn the upper rotor the other way, " + info);
                    if (collective) {
                        helper.assertTrue(m1.getRotorThrust() > 50 && m2.getRotorThrust() > 50, "both rotors should push, " + info);
                    } else if (both) {
                        helper.assertTrue(m1.getRotorThrust() < -50 && m2.getRotorThrust() < -50, "both rotors should push back, " + info);
                    }
                    helper.assertTrue(Math.abs(imbalance) < 0.02, "the torques of the rotors should cancel, " + info);
                    // At top speed with no pitch the blades hinged on the hubs used to spin it a turn and more every second
                    helper.assertTrue(Math.abs(turned) < 1.0, "the body should stay where it is, " + info);
                    // one air for the whole craft: Sable's air pressure at the upper rotor (see LiftGameTests for what is above)
                    final SubLevel craft = SubLevelContainer.getContainer(helper.getLevel()).getSubLevel(turntable.getSubLevelID());
                    final double air = DimensionPhysicsData.getAirPressure(helper.getLevel(),
                            craft.logicalPose().transformPosition(new Vector3d(m2.getBlockPos().getX() + 0.5, m2.getBlockPos().getY() + 0.5, m2.getBlockPos().getZ() + 0.5)));
                    helper.assertTrue(m1.getAirDensity() == m2.getAirDensity() && Math.abs(m2.getAirDensity() - air) < 1.0e-3,
                            "both rotors should work in the air at the upper one, " + air + " / " + m1.getAirDensity() + " / " + m2.getAirDensity());
                    helper.assertTrue(repeaters.get(0).getDifferentialDegrees() == 0.0, "nothing but the pilot sets a differential, " + info);
                })
                .thenSucceed();
    }

    /**
     * Super glue over the box between two blocks (relative positions).
     */
    static void glue(final GameTestHelper helper, final BlockPos a, final BlockPos b) {
        final BlockPos from = helper.absolutePos(a);
        final BlockPos to = helper.absolutePos(b);
        helper.getLevel().addFreshEntity(new SuperGlueEntity(helper.getLevel(),
                new AABB(Math.min(from.getX(), to.getX()), Math.min(from.getY(), to.getY()), Math.min(from.getZ(), to.getZ()),
                        Math.max(from.getX(), to.getX()) + 1, Math.max(from.getY(), to.getY()) + 1, Math.max(from.getZ(), to.getZ()) + 1).deflate(0.05)));
    }

    /**
     * @return how far the craft on the turntable is turned about the vertical [deg]
     */
    /**
     * One rotor on a craft that is free to turn: the craft takes the torque the air puts on the rotor and turns the other
     * way.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void singleRotorTurnsTheCraftAgainstIt(final GameTestHelper helper) {
        coaxialOnTurntable(helper, false, false, true, false, null, 32, false, true);
    }

    /**
     * The coaxial craft let go with its rotors up to speed and the collective up: it rises. With the reverse its rotors
     * cancel each other's torque and gyroscopic torque, and it rises level and keeps its heading.
     */
    @GameTest(template = TALL, timeoutTicks = 500)
    public static void coaxialCraftRisesLevel(final GameTestHelper helper) {
        coaxialFlight(helper, true, 128, false);
    }

    /**
     * The same craft without the reverse: it turns against its rotors as it rises.
     */
    @GameTest(template = TALL, timeoutTicks = 500)
    public static void coaxialCraftTurnsWithoutReverse(final GameTestHelper helper) {
        coaxialFlight(helper, false, 128, false);
    }

    private static void coaxialFlight(final GameTestHelper helper, final boolean reverse, final int rpm, final boolean lopsided) {
        final BlockPos turntablePos = new BlockPos(4, 1, 4);
        final SwivelBearingBlockEntity turntable =
                buildCoaxialCraft(helper, reverse, false, true, false, null, false, false);
        // the redstone block on the north side of the thrust ring balanced by a block as heavy on the south: the rotors
        // push along their axis, through the center of mass of the craft
        final BlockPos thrustRing = turntablePos.above(3);
        if (!lopsided) {
            helper.setBlock(thrustRing.south(), Blocks.IRON_BLOCK);
            glue(helper, thrustRing, thrustRing.south());
        }
        // held still while the rotors spin up
        turntable.getBehaviour(ScrollValueBehaviour.TYPE).setValue(0);
        turntable.assembleNextTick = true;

        final ServerSubLevel[] body = new ServerSubLevel[1];
        final List<RotorMountBlockEntity> mounts = new ArrayList<>();
        // height and heading when let go, heading now, and over the flight: the largest tilt and turn
        final double[] track = new double[6];
        final boolean[] flying = new boolean[1];
        helper.onEachTick(() -> {
            if (!flying[0] || body[0] == null || body[0].isRemoved()) {
                return;
            }
            final Quaterniondc q = body[0].logicalPose().orientation();
            final Vector3d up = q.transform(new Vector3d(0.0, 1.0, 0.0), new Vector3d());
            final Vector3d forward = q.transform(new Vector3d(1.0, 0.0, 0.0), new Vector3d());
            final double heading = Math.toDegrees(Math.atan2(-forward.z, forward.x));
            double delta = heading - track[2];
            delta -= Math.round(delta / 360.0) * 360.0;
            track[2] = heading;
            track[3] += delta;
            track[4] = Math.max(track[4], Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, up.y)))));
        });

        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(turntable.isAssembled(), "the craft should be on the swivel bearing");
                    body[0] = (ServerSubLevel)
                            SubLevelContainer.getContainer(helper.getLevel()).getSubLevel(turntable.getSubLevelID());
                    SmartBlockEntity motor = null;
                    for (final PlotChunkHolder holder : body[0].getPlot().getLoadedChunks()) {
                        for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                            if (blockEntity instanceof final RotorMountBlockEntity mount) {
                                mounts.add(mount);
                            } else if (blockEntity instanceof final CreativeMotorBlockEntity found) {
                                motor = found;
                            }
                        }
                    }
                    mounts.sort(java.util.Comparator.comparingInt(m -> m.getBlockPos().getY()));
                    helper.assertTrue(motor != null && mounts.size() == 2, "the motor and both rotor mounts should be on the craft");
                    motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
                })
                // the rotors up to speed: let the craft go
                .thenExecuteAfter(80, () -> {
                    track[0] = body[0].logicalPose().position().y();
                    final Vector3d forward = body[0].logicalPose().orientation().transform(new Vector3d(1.0, 0.0, 0.0), new Vector3d());
                    track[2] = Math.toDegrees(Math.atan2(-forward.z, forward.x));
                    final var handle = ((SwivelBearingBlockEntityAccessor) turntable).aeroswashplate$getHandle();
                    if (handle != null) {
                        handle.remove();
                    }
                    helper.setBlock(turntablePos, Blocks.AIR);
                    flying[0] = true;
                })
                .thenExecuteAfter(60, () -> {
                    final RotorMountBlockEntity m1 = mounts.get(0);
                    final RotorMountBlockEntity m2 = mounts.get(1);
                    final double risen = body[0].logicalPose().position().y() - track[0];
                    final double weight = body[0].getMassTracker().getMass()
                            * -DimensionPhysicsData.getGravity(helper.getLevel()).y();
                    final String info = String.format(Locale.ROOT, "rose %.1f blocks in 3 s, tilted %.1f° at most, turned %.1f° (%.1f° at most), weight %.0f, %s",
                            risen, track[4], track[3], track[5], weight, coaxialInfo(m1, m2));
                    AeroSwashplate.LOGGER.info("[gametest] flight, reverse {}, {} rpm: {}", reverse ? "on" : "off", rpm, info);
                    helper.assertTrue(risen > 1.0, "the craft should rise, " + info);
                    if (reverse) {
                        helper.assertTrue(track[4] < 5.0, "the craft should rise level, " + info);
                        helper.assertTrue(track[5] < 5.0, "the craft should keep its heading, " + info);
                    } else {
                        helper.assertTrue(track[3] < -20.0, "the craft should turn against its rotors, " + info);
                    }
                })
                .thenSucceed();
    }

    private static double bodyYaw(final GameTestHelper helper,
                                  final SwivelBearingBlockEntity turntable) {
        final SubLevel body =
                SubLevelContainer.getContainer(helper.getLevel()).getSubLevel(turntable.getSubLevelID());
        if (body == null) {
            return 0.0;
        }
        final Quaterniondc q = body.logicalPose().orientation();
        return Math.toDegrees(2.0 * Math.atan2(q.y(), q.w()));
    }

    /**
     * Both rotors built exactly alike (connectors on the same edge, the trailing one of the reversed upper rotor): the
     * repeater moves opposite to its source, so the collective still raises the pitch of both rotors and the torques
     * stay balanced.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void reverseWithRotorsBuiltAlike(final GameTestHelper helper) {
        final BlockPos lowerPos = new BlockPos(4, 1, 4);
        final BlockPos upperPos = lowerPos.above();
        final BlockPos mount1 = upperPos.above();
        final BlockPos repeaterPos = mount1.above();
        final BlockPos mount2 = repeaterPos.above();
        helper.setBlock(lowerPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(upperPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(mount1, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        helper.setBlock(repeaterPos, AeroRegistry.REPEATER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(mount2, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        final UpperRingBlockEntity upper = helper.getBlockEntity(upperPos);
        final RepeaterRingBlockEntity repeater = helper.getBlockEntity(repeaterPos);
        repeater.setReversing(true);
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 2; r++) {
                helper.setBlock(mount1.relative(side, r), sail());
                helper.setBlock(mount2.relative(side, r), sail());
            }
            for (final BlockPos mount : List.of(mount1, mount2)) {
                final BlockPos c = mount.relative(side, 2).relative(side.getCounterClockWise());
                helper.setBlock(c, connector(side.getCounterClockWise()));
                helper.assertTrue(LinkManager.connect(helper.getBlockEntity(c), mount.equals(mount1) ? upper : repeater) == LinkManager.Result.OK, "link");
            }
        }
        final double[] thrust = new double[2];
        helper.startSequence()
                .thenExecuteAfter(2, () -> addMotor(helper, lowerPos.below(), 32))
                .thenExecuteAfter(60, () -> {
                    final RotorMountBlockEntity m1 = helper.getBlockEntity(mount1);
                    final RotorMountBlockEntity m2 = helper.getBlockEntity(mount2);
                    final String info = coaxialInfo(m1, m2) + " repeater mirrored " + repeater.isMirrored();
                    AeroSwashplate.LOGGER.info("[gametest] built alike: {}", info);
                    helper.assertTrue(Math.abs(m1.getRotorRpm() - 32) < 3 && Math.abs(m2.getRotorRpm() + 32) < 3, "the rotors should turn opposite ways, " + info);
                    helper.assertTrue(repeater.isMirrored(), "the repeater should see the trailing edge links, " + info);
                    thrust[0] = m1.getRotorThrust();
                    thrust[1] = m2.getRotorThrust();
                    helper.setBlock(upperPos.north(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(40, () -> {
                    final RotorMountBlockEntity m1 = helper.getBlockEntity(mount1);
                    final RotorMountBlockEntity m2 = helper.getBlockEntity(mount2);
                    final String info = String.format(Locale.ROOT, "thrust %.1f -> %.1f / %.1f -> %.1f, %s", thrust[0], m1.getRotorThrust(),
                            thrust[1], m2.getRotorThrust(), coaxialInfo(m1, m2));
                    AeroSwashplate.LOGGER.info("[gametest] built alike, collective: {} |{} |{}", info, hinges(m1.getHub()), hinges(m2.getHub()));
                    helper.assertTrue(m1.getRotorThrust() > thrust[0] * 1.2 && m2.getRotorThrust() > thrust[1] * 1.2,
                            "the collective should raise the thrust of both rotors, " + info);
                    helper.assertTrue(Math.abs(m1.getAxialTorque() + m2.getAxialTorque()) < 0.05 * Math.abs(m1.getAxialTorque()),
                            "the torques should cancel, " + info);
                })
                .thenSucceed();
    }

    private static String coaxialInfo(final RotorMountBlockEntity m1,
                                      final RotorMountBlockEntity m2) {
        return String.format(Locale.ROOT, "rpm %.1f / %.1f thrust %.1f / %.1f torque %.2f / %.2f (sum %.2f) mirrored %s / %s",
                m1.getRotorRpm(), m2.getRotorRpm(), m1.getRotorThrust(), m2.getRotorThrust(),
                m1.getAxialTorque(), m2.getAxialTorque(), m1.getAxialTorque() + m2.getAxialTorque(), m1.isMirrored(), m2.isMirrored());
    }

    /**
     * A rotor under a redstone signal is unloaded with its chunk (Sable saves the rotor and its blades) and loaded
     * again: the blades keep their pitch, and without the signal they come back to where they were built.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200)
    public static void rotorKeepsItsPitchAcrossUnload(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final BlockPos near = helper.absolutePos(new BlockPos(4, 2, 4));
        // far from every test, in the middle of a chunk of its own
        final int cx = (near.getX() >> 4);
        final int cz = (near.getZ() >> 4) + 40;
        final BlockPos lowerPos = new BlockPos(cx * 16 + 8, near.getY(), cz * 16 + 8);
        final BlockPos upperPos = lowerPos.above();
        final BlockPos mountPos = upperPos.above();
        final int[] state = new int[1];
        final int[] timer = new int[1];
        final int[] waited = new int[1];
        final double[][] angles = new double[4][];
        final java.util.UUID[] rotorId = new java.util.UUID[1];
        helper.onEachTick(() -> {
            timer[0]++;
            switch (state[0]) {
                case 0 -> {
                    level.setChunkForced(cx, cz, true);
                    level.getChunk(cx, cz);
                    level.setBlock(lowerPos.below(), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP), 3);
                    level.setBlock(lowerPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
                    level.setBlock(upperPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
                    level.setBlock(mountPos, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP), 3);
                    for (final Direction side : Direction.Plane.HORIZONTAL) {
                        for (int r = 1; r <= 2; r++) {
                            level.setBlock(mountPos.relative(side, r), sail(), 3);
                        }
                        final Direction edge = side.getCounterClockWise();
                        final BlockPos connectorPos = mountPos.relative(side, 2).relative(edge);
                        level.setBlock(connectorPos, connector(edge), 3);
                        helper.assertTrue(LinkManager.connect((LinkConnectorBlockEntity) level.getBlockEntity(connectorPos),
                                (RingBlockEntity) level.getBlockEntity(upperPos)) == LinkManager.Result.OK, "linking " + connectorPos);
                    }
                    ((SmartBlockEntity) level.getBlockEntity(lowerPos.below())).getBehaviour(ScrollValueBehaviour.TYPE).setValue(32);
                    state[0] = 1;
                    timer[0] = 0;
                }
                case 1 -> {
                    final RotorMountBlockEntity mount = (RotorMountBlockEntity) level.getBlockEntity(mountPos);
                    if (mount == null || !mount.isAssembled() || mount.getHub() == null) {
                        // it takes a while until something happens in a chunk that was not there before
                        timer[0] = 0;
                        helper.assertTrue(++waited[0] < 400, "the mount should be assembled");
                    } else if (timer[0] == 80) {
                        rotorId[0] = mount.getSubLevelID();
                        angles[0] = measuredAngles(mount.getHub());
                        AeroSwashplate.LOGGER.info("[gametest] unload: built {}", hinges(mount.getHub()));
                        level.setBlock(upperPos.north(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
                        state[0] = 2;
                        timer[0] = 0;
                    }
                }
                case 2 -> {
                    if (timer[0] == 80) {
                        final RotorMountBlockEntity mount = (RotorMountBlockEntity) level.getBlockEntity(mountPos);
                        angles[1] = measuredAngles(mount.getHub());
                        AeroSwashplate.LOGGER.info("[gametest] unload: raised {} collective {}", hinges(mount.getHub()),
                                ((UpperRingBlockEntity) level.getBlockEntity(upperPos)).getCollectiveDegrees());
                        helper.assertTrue(Math.abs(angles[1][0] - angles[0][0]) > 3.0, "the signal should pitch the blades, " + hinges(mount.getHub()));
                        level.setChunkForced(cx, cz, false);
                        state[0] = 3;
                        timer[0] = 0;
                    }
                }
                case 3 -> {
                    final boolean gone = SubLevelContainer.getContainer(level).getSubLevel(rotorId[0]) == null
                            && !level.getChunkSource().hasChunk(cx, cz);
                    if (gone) {
                        AeroSwashplate.LOGGER.info("[gametest] unload: unloaded after {} ticks", timer[0]);
                        level.setChunkForced(cx, cz, true);
                        level.getChunk(cx, cz);
                        state[0] = 4;
                        timer[0] = 0;
                    } else if (timer[0] > 400) {
                        helper.fail("the chunk with the rotor did not unload");
                    }
                }
                case 4 -> {
                    final BlockEntity blockEntity = level.getBlockEntity(mountPos);
                    if (blockEntity instanceof final RotorMountBlockEntity mount && mount.isAssembled() && mount.getHub() != null
                            && SubLevelContainer.getContainer(level).getSubLevel(rotorId[0]) != null) {
                        if (timer[0] > 400) {
                            angles[2] = measuredAngles(mount.getHub());
                            AeroSwashplate.LOGGER.info("[gametest] unload: loaded again {} collective {} rpm {}", hinges(mount.getHub()),
                                    ((UpperRingBlockEntity) level.getBlockEntity(upperPos)).getCollectiveDegrees(),
                                    mount.getRotorRpm());
                            // the hub of a loaded rotor must drive it again (Sable forgot it as a physics actor)
                            if (Math.abs(mount.getRotorRpm() - 32) >= 3) {
                                // what the drive of the rotor is missing
                                final var rotor = SubLevelContainer.getContainer(level).getSubLevel(rotorId[0]);
                                boolean actor = false;
                                if (rotor != null) {
                                    for (final var a : rotor.getPlot().getBlockEntityActors()) {
                                        actor |= a == mount.getHub();
                                    }
                                }
                                helper.fail("the rotor should turn again after loading, rpm " + mount.getRotorRpm() + ", joint "
                                        + (((SwivelBearingBlockEntityAccessor) mount).aeroswashplate$getHandle() != null)
                                        + ", hub in the physics " + actor + ", shaft " + mount.getSpeed());
                            }
                            level.setBlock(upperPos.north(), Blocks.AIR.defaultBlockState(), 3);
                            state[0] = 5;
                            timer[0] = 0;
                        }
                    } else if (timer[0] > 600) {
                        helper.fail("the rotor did not come back");
                    }
                }
                case 5 -> {
                    if (timer[0] == 80) {
                        final RotorMountBlockEntity mount = (RotorMountBlockEntity) level.getBlockEntity(mountPos);
                        angles[3] = measuredAngles(mount.getHub());
                        final String info = String.format(Locale.ROOT, "built %s raised %s loaded %s lowered %s", java.util.Arrays.toString(angles[0]),
                                java.util.Arrays.toString(angles[1]), java.util.Arrays.toString(angles[2]), java.util.Arrays.toString(angles[3]));
                        AeroSwashplate.LOGGER.info("[gametest] unload: {}", info);
                        for (int i = 0; i < angles[0].length; i++) {
                            helper.assertTrue(Math.abs(angles[2][i] - angles[1][i]) < 1.0, "the blades should keep their pitch, " + info);
                            helper.assertTrue(Math.abs(angles[3][i] - angles[0][i]) < 1.0, "without the signal the blades should come back, " + info);
                        }
                        level.setChunkForced(cx, cz, false);
                        state[0] = 6;
                        helper.succeed();
                    }
                }
                default -> {
                }
            }
        });
    }

    /**
     * The same on a craft: rings, rotor mount and the redstone that raises the ring are on a body of their own (on a
     * free turntable), the rotor and every blade on theirs. Sable saves all of them with the chunk.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1400)
    public static void craftKeepsItsPitchAcrossUnload(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final BlockPos near = helper.absolutePos(new BlockPos(4, 1, 4));
        // (on the other side than the rotor test: a loaded chunk keeps its neighbours loaded)
        final int cx = (near.getX() >> 4) + 3;
        final int cz = (near.getZ() >> 4) - 60;
        final BlockPos turntablePos = new BlockPos(cx * 16 + 8, near.getY(), cz * 16 + 8);
        final BlockPos motorPos = turntablePos.above();
        final BlockPos lowerPos = motorPos.above();
        final BlockPos upperPos = lowerPos.above();
        final BlockPos mountPos = upperPos.above();
        final int[] state = new int[1];
        final int[] timer = new int[1];
        final double[][] angles = new double[4][];
        // positions in the plot of the body, found after assembly
        final BlockPos[] plot = new BlockPos[2];
        final int[] waited = new int[1];
        helper.onEachTick(() -> {
            timer[0]++;
            switch (state[0]) {
                case 0 -> {
                    level.setChunkForced(cx, cz, true);
                    level.getChunk(cx, cz);
                    level.setBlock(turntablePos, SimBlocks.SWIVEL_BEARING.getDefaultState()
                            .setValue(SwivelBearingBlock.FACING, Direction.UP), 3);
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx != 0 || dz != 0) {
                                level.setBlock(motorPos.offset(dx, 0, dz), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                            }
                        }
                    }
                    level.setBlock(motorPos, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP), 3);
                    level.setBlock(lowerPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
                    level.setBlock(upperPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
                    level.setBlock(mountPos, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP), 3);
                    for (final Direction side : Direction.Plane.HORIZONTAL) {
                        for (int r = 1; r <= 2; r++) {
                            level.setBlock(mountPos.relative(side, r), sail(), 3);
                        }
                        final Direction edge = side.getCounterClockWise();
                        final BlockPos connectorPos = mountPos.relative(side, 2).relative(edge);
                        level.setBlock(connectorPos, connector(edge), 3);
                        helper.assertTrue(LinkManager.connect((LinkConnectorBlockEntity) level.getBlockEntity(connectorPos),
                                (RingBlockEntity) level.getBlockEntity(upperPos)) == LinkManager.Result.OK, "linking " + connectorPos);
                        glueBlocks(level, mountPos, mountPos.relative(side, 2));
                        glueBlocks(level, mountPos.relative(side, 2), connectorPos);
                    }
                    // the redstone that will raise the ring is part of the craft
                    level.setBlock(upperPos.north(), Blocks.OAK_PLANKS.defaultBlockState(), 3);
                    glueBlocks(level, motorPos.offset(-1, 0, -1), motorPos.offset(1, 0, 1));
                    glueBlocks(level, motorPos, mountPos);
                    glueBlocks(level, upperPos, upperPos.north());
                    final SwivelBearingBlockEntity turntable =
                            (SwivelBearingBlockEntity) level.getBlockEntity(turntablePos);
                    turntable.getBehaviour(ScrollValueBehaviour.TYPE).setValue(3);
                    turntable.assembleNextTick = true;
                    state[0] = 1;
                    timer[0] = 0;
                }
                case 1 -> {
                    final SwivelBearingBlockEntity table =
                            (SwivelBearingBlockEntity) level.getBlockEntity(turntablePos);
                    if (plot[0] == null && !table.isAssembled()) {
                        if (++waited[0] > 300) {
                            helper.fail("the craft should be on the turntable");
                        }
                        timer[0] = 0;
                        return;
                    }
                    if (plot[0] == null) {
                        final SwivelBearingBlockEntity turntable = table;
                        final ServerSubLevel body = (ServerSubLevel)
                                SubLevelContainer.getContainer(level).getSubLevel(turntable.getSubLevelID());
                        for (final PlotChunkHolder holder : body.getPlot().getLoadedChunks()) {
                            for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                                if (blockEntity instanceof final RotorMountBlockEntity mount) {
                                    plot[0] = mount.getBlockPos();
                                } else if (blockEntity instanceof final CreativeMotorBlockEntity motor) {
                                    motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(32);
                                } else if (blockEntity instanceof final UpperRingBlockEntity ring) {
                                    plot[1] = ring.getBlockPos();
                                }
                            }
                        }
                        helper.assertTrue(plot[0] != null && plot[1] != null, "the mount and the ring should be on the craft");
                    }
                    if (timer[0] == 130) {
                        final RotorMountBlockEntity mount = (RotorMountBlockEntity) level.getBlockEntity(plot[0]);
                        helper.assertTrue(mount != null && mount.isAssembled() && mount.getHub() != null, "the mount should be assembled");
                        angles[0] = measuredAngles(mount.getHub());
                        AeroSwashplate.LOGGER.info("[gametest] craft unload: built {}", hinges(mount.getHub()));
                        level.setBlock(plot[1].north(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
                        state[0] = 2;
                        timer[0] = 0;
                    }
                }
                case 2 -> {
                    if (timer[0] == 80) {
                        final RotorMountBlockEntity mount = (RotorMountBlockEntity) level.getBlockEntity(plot[0]);
                        angles[1] = measuredAngles(mount.getHub());
                        AeroSwashplate.LOGGER.info("[gametest] craft unload: raised {} collective {}", hinges(mount.getHub()),
                                ((UpperRingBlockEntity) level.getBlockEntity(plot[1])).getCollectiveDegrees());
                        helper.assertTrue(Math.abs(angles[1][0] - angles[0][0]) > 3.0, "the signal should pitch the blades, " + hinges(mount.getHub()));
                        level.setChunkForced(cx, cz, false);
                        state[0] = 3;
                        timer[0] = 0;
                    }
                }
                case 3 -> {
                    if (!level.getChunkSource().hasChunk(cx, cz) && !(level.getBlockEntity(plot[0]) instanceof RotorMountBlockEntity)) {
                        AeroSwashplate.LOGGER.info("[gametest] craft unload: unloaded after {} ticks", timer[0]);
                        level.setChunkForced(cx, cz, true);
                        level.getChunk(cx, cz);
                        state[0] = 4;
                        timer[0] = 0;
                    } else if (timer[0] > 400) {
                        helper.fail("the chunk with the craft did not unload");
                    }
                }
                case 4 -> {
                    if (timer[0] == 300) {
                        final BlockEntity blockEntity = level.getBlockEntity(plot[0]);
                        helper.assertTrue(blockEntity instanceof final RotorMountBlockEntity mount && mount.isAssembled() && mount.getHub() != null,
                                "the craft should come back with its rotor");
                        final RotorMountBlockEntity mount = (RotorMountBlockEntity) blockEntity;
                        angles[2] = measuredAngles(mount.getHub());
                        AeroSwashplate.LOGGER.info("[gametest] craft unload: loaded again {} collective {} rpm {}", hinges(mount.getHub()),
                                ((UpperRingBlockEntity) level.getBlockEntity(plot[1])).getCollectiveDegrees(),
                                mount.getRotorRpm());
                        helper.assertTrue(Math.abs(mount.getRotorRpm() - 32) < 3, "the rotor should turn again after loading, rpm " + mount.getRotorRpm());
                        level.setBlock(plot[1].north(), Blocks.AIR.defaultBlockState(), 3);
                        state[0] = 5;
                        timer[0] = 0;
                    }
                }
                case 5 -> {
                    if (timer[0] == 80) {
                        final RotorMountBlockEntity mount = (RotorMountBlockEntity) level.getBlockEntity(plot[0]);
                        angles[3] = measuredAngles(mount.getHub());
                        final String info = String.format(Locale.ROOT, "built %s raised %s loaded %s lowered %s", java.util.Arrays.toString(angles[0]),
                                java.util.Arrays.toString(angles[1]), java.util.Arrays.toString(angles[2]), java.util.Arrays.toString(angles[3]));
                        AeroSwashplate.LOGGER.info("[gametest] craft unload: {}", info);
                        for (int i = 0; i < angles[0].length; i++) {
                            helper.assertTrue(Math.abs(angles[2][i] - angles[1][i]) < 1.0, "the blades should keep their pitch, " + info);
                            helper.assertTrue(Math.abs(angles[3][i] - angles[0][i]) < 1.0, "without the signal the blades should come back, " + info);
                        }
                        level.setChunkForced(cx, cz, false);
                        state[0] = 6;
                        helper.succeed();
                    }
                }
                default -> {
                }
            }
        });
    }

    /**
     * Leaving the world and coming back: two runs on the same world. {@code -PgametestPhase=save} builds the craft of
     * {@link #craftKeepsItsPitchAcrossUnload} in a forced chunk, raises its ring and lets the server save it on exit;
     * {@code -PgametestPhase=load} starts the server on that world again and checks the blades. Without a phase the
     * test does nothing.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1400)
    public static void craftKeepsItsPitchAcrossRelog(final GameTestHelper helper) {
        final String phase = System.getProperty("aeroswashplate.gametest.phase", "");
        if (!phase.equals("save") && !phase.equals("load")) {
            helper.succeed();
            return;
        }
        final ServerLevel level = helper.getLevel();
        final java.nio.file.Path file = level.getServer().getServerDirectory().resolve("relog-check.txt");
        final BlockPos near = helper.absolutePos(new BlockPos(4, 1, 4));
        final int cx = (near.getX() >> 4) + 5;
        final int cz = (near.getZ() >> 4) + 48;
        final BlockPos turntablePos = new BlockPos(cx * 16 + 8, near.getY(), cz * 16 + 8);
        final int[] timer = new int[1];
        final int[] state = new int[1];
        final BlockPos[] plot = new BlockPos[2];
        final double[][] angles = new double[2][];
        helper.onEachTick(() -> {
            timer[0]++;
            try {
                if (phase.equals("save")) {
                    switch (state[0]) {
                        case 0 -> {
                            level.setChunkForced(cx, cz, true);
                            level.getChunk(cx, cz);
                            buildCraftOnTurntable(helper, level, turntablePos);
                            state[0] = 1;
                            timer[0] = 0;
                        }
                        case 1 -> {
                            if (plot[0] == null) {
                                final BlockPos[] found = findOnCraft(level, turntablePos);
                                if (found == null) {
                                    if (timer[0] > 300) {
                                        helper.fail("the craft should be on the turntable");
                                    }
                                    return;
                                }
                                plot[0] = found[0];
                                plot[1] = found[1];
                                timer[0] = 0;
                            }
                            if (timer[0] == 130) {
                                final RotorMountBlockEntity mount = (RotorMountBlockEntity) level.getBlockEntity(plot[0]);
                                helper.assertTrue(mount.isAssembled() && mount.getHub() != null, "the mount should be assembled");
                                angles[0] = measuredAngles(mount.getHub());
                                level.setBlock(plot[1].north(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
                                state[0] = 2;
                                timer[0] = 0;
                            }
                        }
                        case 2 -> {
                            if (timer[0] == 80) {
                                final RotorMountBlockEntity mount = (RotorMountBlockEntity) level.getBlockEntity(plot[0]);
                                angles[1] = measuredAngles(mount.getHub());
                                AeroSwashplate.LOGGER.info("[gametest] relog save: built {} raised {}", java.util.Arrays.toString(angles[0]),
                                        java.util.Arrays.toString(angles[1]));
                                java.nio.file.Files.writeString(file, plot[0].asLong() + " " + plot[1].asLong() + "\n"
                                        + join(angles[0]) + "\n" + join(angles[1]) + "\n");
                                state[0] = 3;
                                helper.succeed();
                            }
                        }
                        default -> {
                        }
                    }
                } else {
                    switch (state[0]) {
                        case 0 -> {
                            final List<String> lines = java.nio.file.Files.readAllLines(file);
                            final String[] positions = lines.get(0).split(" ");
                            plot[0] = BlockPos.of(Long.parseLong(positions[0]));
                            plot[1] = BlockPos.of(Long.parseLong(positions[1]));
                            angles[0] = split(lines.get(1));
                            angles[1] = split(lines.get(2));
                            level.setChunkForced(cx, cz, true);
                            level.getChunk(cx, cz);
                            state[0] = 1;
                            timer[0] = 0;
                        }
                        case 1 -> {
                            if (timer[0] == 300) {
                                final BlockEntity blockEntity = level.getBlockEntity(plot[0]);
                                helper.assertTrue(blockEntity instanceof final RotorMountBlockEntity mount && mount.isAssembled() && mount.getHub() != null,
                                        "the craft should come back with its rotor");
                                final double[] loaded = measuredAngles(((RotorMountBlockEntity) blockEntity).getHub());
                                AeroSwashplate.LOGGER.info("[gametest] relog load: raised {} loaded {} collective {}", java.util.Arrays.toString(angles[1]),
                                        java.util.Arrays.toString(loaded),
                                        ((UpperRingBlockEntity) level.getBlockEntity(plot[1])).getCollectiveDegrees());
                                for (int i = 0; i < loaded.length; i++) {
                                    helper.assertTrue(Math.abs(loaded[i] - angles[1][i]) < 1.0, "the blades should keep their pitch, raised "
                                            + java.util.Arrays.toString(angles[1]) + " loaded " + java.util.Arrays.toString(loaded));
                                }
                                level.setBlock(plot[1].north(), Blocks.AIR.defaultBlockState(), 3);
                                state[0] = 2;
                                timer[0] = 0;
                            }
                        }
                        case 2 -> {
                            if (timer[0] == 80) {
                                final double[] lowered = measuredAngles(((RotorMountBlockEntity) level.getBlockEntity(plot[0])).getHub());
                                final String info = "built " + java.util.Arrays.toString(angles[0]) + " lowered " + java.util.Arrays.toString(lowered);
                                AeroSwashplate.LOGGER.info("[gametest] relog load: {}", info);
                                for (int i = 0; i < lowered.length; i++) {
                                    helper.assertTrue(Math.abs(lowered[i] - angles[0][i]) < 1.0, "without the signal the blades should come back, " + info);
                                }
                                state[0] = 3;
                                helper.succeed();
                            }
                        }
                        default -> {
                        }
                    }
                }
            } catch (final java.io.IOException e) {
                helper.fail("relog file: " + e);
            }
        });
    }

    private static String join(final double[] values) {
        final StringBuilder out = new StringBuilder();
        for (final double value : values) {
            out.append(out.isEmpty() ? "" : " ").append(value);
        }
        return out.toString();
    }

    private static double[] split(final String line) {
        return Arrays.stream(line.trim().split(" ")).mapToDouble(Double::parseDouble).toArray();
    }

    /**
     * The craft of the unload tests: a plate with the motor, the tilt and thrust rings and a rotor mount with four
     * linked blades, glued, on a free turntable at {@code turntablePos} (absolute).
     */
    private static void buildCraftOnTurntable(final GameTestHelper helper, final ServerLevel level,
                                              final BlockPos turntablePos) {
        final BlockPos motorPos = turntablePos.above();
        final BlockPos lowerPos = motorPos.above();
        final BlockPos upperPos = lowerPos.above();
        final BlockPos mountPos = upperPos.above();
        level.setBlock(turntablePos, SimBlocks.SWIVEL_BEARING.getDefaultState()
                .setValue(SwivelBearingBlock.FACING, Direction.UP), 3);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx != 0 || dz != 0) {
                    level.setBlock(motorPos.offset(dx, 0, dz), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                }
            }
        }
        level.setBlock(motorPos, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP), 3);
        level.setBlock(lowerPos, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(upperPos, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(mountPos, AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP), 3);
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int r = 1; r <= 2; r++) {
                level.setBlock(mountPos.relative(side, r), sail(), 3);
            }
            final Direction edge = side.getCounterClockWise();
            final BlockPos connectorPos = mountPos.relative(side, 2).relative(edge);
            level.setBlock(connectorPos, connector(edge), 3);
            helper.assertTrue(LinkManager.connect((LinkConnectorBlockEntity) level.getBlockEntity(connectorPos),
                    (RingBlockEntity) level.getBlockEntity(upperPos)) == LinkManager.Result.OK, "linking " + connectorPos);
            glueBlocks(level, mountPos, mountPos.relative(side, 2));
            glueBlocks(level, mountPos.relative(side, 2), connectorPos);
        }
        // where the redstone that raises the ring will go, glued to the craft
        level.setBlock(upperPos.north(), Blocks.OAK_PLANKS.defaultBlockState(), 3);
        glueBlocks(level, motorPos.offset(-1, 0, -1), motorPos.offset(1, 0, 1));
        glueBlocks(level, motorPos, mountPos);
        glueBlocks(level, upperPos, upperPos.north());
        final SwivelBearingBlockEntity turntable =
                (SwivelBearingBlockEntity) level.getBlockEntity(turntablePos);
        turntable.getBehaviour(ScrollValueBehaviour.TYPE).setValue(3);
        turntable.assembleNextTick = true;
    }

    /**
     * @return the rotor mount and the thrust ring in the plot of the craft on the turntable (and the motor started),
     * {@code null} before the craft is assembled
     */
    private static @Nullable BlockPos[] findOnCraft(final ServerLevel level,
                                                                               final BlockPos turntablePos) {
        if (!(level.getBlockEntity(turntablePos) instanceof final SwivelBearingBlockEntity turntable)
                || !turntable.isAssembled()
                || !(SubLevelContainer.getContainer(level).getSubLevel(turntable.getSubLevelID()) instanceof final ServerSubLevel body)) {
            return null;
        }
        final BlockPos[] found = new BlockPos[2];
        for (final PlotChunkHolder holder : body.getPlot().getLoadedChunks()) {
            for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                if (blockEntity instanceof final RotorMountBlockEntity mount) {
                    found[0] = mount.getBlockPos();
                } else if (blockEntity instanceof final CreativeMotorBlockEntity motor) {
                    motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(32);
                } else if (blockEntity instanceof final UpperRingBlockEntity ring) {
                    found[1] = ring.getBlockPos();
                }
            }
        }
        return found[0] != null && found[1] != null ? found : null;
    }

    /**
     * Super glue over the box between two blocks, in the world or in the plot of a craft (absolute positions).
     */
    static void glueBlocks(final ServerLevel level, final BlockPos from, final BlockPos to) {
        level.addFreshEntity(new SuperGlueEntity(level,
                new AABB(Math.min(from.getX(), to.getX()), Math.min(from.getY(), to.getY()), Math.min(from.getZ(), to.getZ()),
                        Math.max(from.getX(), to.getX()) + 1, Math.max(from.getY(), to.getY()) + 1, Math.max(from.getZ(), to.getZ()) + 1).deflate(0.05)));
    }

    private static double[] measuredAngles(final RotorMountHubBlockEntity hub) {
        final double[] out = new double[hub.getHinges().size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = Math.round(Math.toDegrees(hub.measuredAngle(hub.getHinges().get(i))) * 100.0) / 100.0;
        }
        return out;
    }

    /**
     * A connector takes at most four links.
     */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void connectorTakesFourLinks(final GameTestHelper helper) {
        helper.setBlock(new BlockPos(4, 2, 4), Blocks.OAK_PLANKS);
        helper.setBlock(new BlockPos(4, 3, 4), connector(Direction.UP));
        final LinkConnectorBlockEntity hub = helper.getBlockEntity(new BlockPos(4, 3, 4));
        final BlockPos[] around = {new BlockPos(2, 2, 4), new BlockPos(6, 2, 4), new BlockPos(4, 2, 2), new BlockPos(4, 2, 6), new BlockPos(2, 2, 2)};
        for (int i = 0; i < around.length; i++) {
            helper.setBlock(around[i], Blocks.OAK_PLANKS);
            helper.setBlock(around[i].above(), connector(Direction.UP));
            final LinkManager.Result result = LinkManager.connect(hub, helper.getBlockEntity(around[i].above()));
            helper.assertTrue(result == (i < 4 ? LinkManager.Result.OK : LinkManager.Result.FULL), "link " + i + ": " + result);
        }
        helper.assertTrue(hub.getLinks().size() == 4, "four links");
        helper.succeed();
    }

    /**
     * A connector longer than 3 blocks away can not be linked.
     */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void linksAreAtMostThreeBlocks(final GameTestHelper helper) {
        helper.setBlock(new BlockPos(0, 2, 0), Blocks.OAK_PLANKS);
        helper.setBlock(new BlockPos(0, 3, 0), connector(Direction.UP));
        helper.setBlock(new BlockPos(4, 2, 0), Blocks.OAK_PLANKS);
        helper.setBlock(new BlockPos(4, 3, 0), connector(Direction.UP));
        final LinkConnectorBlockEntity a = helper.getBlockEntity(new BlockPos(0, 3, 0));
        final LinkConnectorBlockEntity b = helper.getBlockEntity(new BlockPos(4, 3, 0));
        helper.assertTrue(LinkManager.connect(a, b) == LinkManager.Result.TOO_LONG, "4 blocks is too long");
        helper.succeed();
    }

    static boolean inSubLevel(final BlockEntity blockEntity) {
        return Sable.HELPER.getContaining(blockEntity) != null;
    }
}
