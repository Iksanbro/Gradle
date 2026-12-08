package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.bearing.SailBlock;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.ryanhcode.sable.Sable;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.linkage.Link;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlock;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkInteractions;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkRegistry;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountHubBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.core.Vec3i;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The multiblock swashplate: ring, rotor mount with free blade bearings, connectors and pitch links.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LinkageGameTests {
    private static final String EMPTY = "empty";

    private LinkageGameTests() {
    }

    private static BlockState sail() {
        return AllBlocks.SAIL.getDefaultState().setValue(SailBlock.FACING, Direction.UP);
    }

    private static BlockState connector(final Direction facing) {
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

    private static void addMotor(final GameTestHelper helper, final BlockPos below, final int rpm) {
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
                            helper.assertBlockPresent(AllBlocks.SAIL.get(), mountPos.relative(side, r));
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
                    a.transform(a, new com.simibubi.create.content.contraptions.StructureTransform(BlockPos.ZERO, Direction.Axis.Y,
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
        final net.minecraft.world.entity.player.Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(AeroRegistry.LINK_ITEM.get(), 2));

        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    use(helper, player, new BlockPos(4, 3, 3));
                    helper.assertTrue(io.github.iksanbro.aeroswashplate.content.linkage.LinkItem.getStart(player.getMainHandItem()) != null,
                            "the first click should select the connector");
                    use(helper, player, ringPos);
                    final LinkConnectorBlockEntity connector = helper.getBlockEntity(new BlockPos(4, 3, 3));
                    final SwashplateBlockEntity ring = helper.getBlockEntity(ringPos);
                    helper.assertTrue(connector.getLinks().size() == 1 && connector.resolve(connector.getLinks().get(0)) == ring,
                            "the second click should link the connector to the ring");
                    helper.assertTrue(player.getMainHandItem().getCount() == 1, "one link item should be used up");
                    helper.assertTrue(io.github.iksanbro.aeroswashplate.content.linkage.LinkItem.getStart(player.getMainHandItem()) == null,
                            "the selection should be cleared");
                })
                .thenSucceed();
    }

    private static void use(final GameTestHelper helper, final net.minecraft.world.entity.player.Player player, final BlockPos relative) {
        final BlockPos pos = helper.absolutePos(relative);
        final net.minecraft.world.phys.BlockHitResult hit = new net.minecraft.world.phys.BlockHitResult(
                net.minecraft.world.phys.Vec3.atCenterOf(pos), Direction.UP, pos, false);
        player.getMainHandItem().useOn(new net.minecraft.world.item.context.UseOnContext(player,
                net.minecraft.world.InteractionHand.MAIN_HAND, hit));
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
