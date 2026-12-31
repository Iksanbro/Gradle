package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllItems;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.index.SimBlocks;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.linkage.Link;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkEnd;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.mount.BladeHinge;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountBlockEntity;
import io.github.iksanbro.aeroswashplate.content.mount.RotorMountHubBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Items must never come out of nothing. A coaxial craft with its rotors spinning is broken in every way a player can
 * break it (blocks one by one, an explosion, the wrench, taking it apart) and the items are counted before and after:
 * the blocks in the world and on every sub-level of the test, the links (one item each), the items lying about and those
 * in the player's inventory. Each test runs in a batch of its own, so that the items lying about are its own.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DupeGameTests {
    private static final String TALL = "tall";
    private static final ResourceLocation SWIVEL_BEARING = ResourceLocation.fromNamespaceAndPath("simulated", "swivel_bearing");

    private DupeGameTests() {
    }

    // ------------------------------------------------------------------------------------------------------------
    // the tests

    @GameTest(template = TALL, batch = "dupe_mounts", timeoutTicks = 400)
    public static void breakingTheRotorMountsWhileSpinning(final GameTestHelper helper) {
        spinning(helper, "breakingTheRotorMountsWhileSpinning", 128, (parts, level) -> {
            for (final RotorMountBlockEntity mount : parts.mounts) {
                level.destroyBlock(mount.getBlockPos(), true);
            }
        });
    }

    @GameTest(template = TALL, batch = "dupe_hubs", timeoutTicks = 400)
    public static void breakingTheHubsWhileSpinning(final GameTestHelper helper) {
        spinning(helper, "breakingTheHubsWhileSpinning", 128, (parts, level) -> {
            for (final BlockPos hub : parts.hubs) {
                level.destroyBlock(hub, true);
            }
        });
    }

    @GameTest(template = TALL, batch = "dupe_blades", timeoutTicks = 400)
    public static void breakingTheBladesWhileSpinning(final GameTestHelper helper) {
        spinning(helper, "breakingTheBladesWhileSpinning", 256, (parts, level) -> {
            // every block of every blade, the connectors with their links first on some, last on others
            for (final SubLevel blade : parts.blades) {
                for (final BlockPos pos : blocksOf(level, blade)) {
                    level.destroyBlock(pos, true);
                }
            }
        });
    }

    @GameTest(template = TALL, batch = "dupe_rings", timeoutTicks = 400)
    public static void breakingTheRingsWhileSpinning(final GameTestHelper helper) {
        spinning(helper, "breakingTheRingsWhileSpinning", 128, (parts, level) -> {
            for (final BlockPos ring : parts.rings) {
                level.destroyBlock(ring, true);
            }
        });
    }

    @GameTest(template = TALL, batch = "dupe_everything", timeoutTicks = 400)
    public static void breakingEverythingWhileSpinning(final GameTestHelper helper) {
        spinning(helper, "breakingEverythingWhileSpinning", 256, (parts, level) -> {
            // the craft from the top down, whatever is on it: blades, rotors, rings, motor
            final List<BlockPos> all = new ArrayList<>();
            all.addAll(blocksOf(level, parts.body));
            for (final SubLevel blade : parts.blades) {
                all.addAll(blocksOf(level, blade));
            }
            all.sort(Comparator.comparingInt((BlockPos p) -> p.getY()).reversed());
            for (final BlockPos pos : all) {
                level.destroyBlock(pos, true);
            }
        });
    }

    @GameTest(template = TALL, batch = "dupe_explosion", timeoutTicks = 400)
    public static void explodingTheCraftWhileSpinning(final GameTestHelper helper) {
        spinning(helper, "explodingTheCraftWhileSpinning", 256, (parts, level) -> {
            // one explosion between the rotors (a second one would blow up what the first one dropped)
            final Vector3d lower = worldOf(level, parts.mounts.get(0).getBlockPos());
            final Vector3d upper = worldOf(level, parts.mounts.get(1).getBlockPos());
            final Vector3d at = lower.add(upper).mul(0.5);
            level.explode(null, at.x, at.y, at.z, 6.0f, Level.ExplosionInteraction.TNT);
        });
    }

    @GameTest(template = TALL, batch = "dupe_wrench", timeoutTicks = 400)
    public static void wrenchingEverythingWhileSpinning(final GameTestHelper helper) {
        spinning(helper, "wrenchingEverythingWhileSpinning", 128, (parts, level) -> {
            // not a server player: Simulated sends packets to those, which a mock connection cannot take
            final net.minecraft.world.entity.player.Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, AllItems.WRENCH.asStack());
            parts.player = player;
            final List<BlockPos> order = new ArrayList<>();
            for (final SubLevel blade : parts.blades) {
                for (final BlockPos pos : blocksOf(level, blade)) {
                    if (level.getBlockEntity(pos) instanceof LinkConnectorBlockEntity) {
                        order.add(pos);
                    }
                }
            }
            order.addAll(parts.hubs.subList(0, 1));
            for (final RotorMountBlockEntity mount : parts.mounts) {
                order.add(mount.getBlockPos());
            }
            order.addAll(parts.rings);
            for (final BlockPos pos : order) {
                final BlockState state = level.getBlockState(pos);
                if (state.getBlock() instanceof final IWrenchable wrenchable) {
                    wrenchable.onSneakWrenched(state, new UseOnContext(player, InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)));
                }
            }
        });
    }

    @GameTest(template = TALL, batch = "dupe_rotor_apart", timeoutTicks = 400)
    public static void takingTheRotorsApartWhileSpinning(final GameTestHelper helper) {
        spinning(helper, "takingTheRotorsApartWhileSpinning", 256, (parts, level) -> {
            // a block where a blade goes back to: the blade cannot go home
            final RotorMountBlockEntity lower = parts.mounts.get(0);
            level.setBlockAndUpdate(lower.getBlockPos().north(2), net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
            for (final RotorMountBlockEntity mount : parts.mounts) {
                mount.disassemble();
            }
        });
    }

    @GameTest(template = TALL, batch = "dupe_craft_apart", timeoutTicks = 400)
    public static void takingTheCraftApartWhileSpinning(final GameTestHelper helper) {
        spinning(helper, "takingTheCraftApartWhileSpinning", 256, (parts, level) -> parts.turntable.disassemble());
    }

    /**
     * A rotor on the ground, spinning, with its rings and links, broken block by block from the top
     */
    @GameTest(template = TALL, batch = "dupe_ground_break", timeoutTicks = 300)
    public static void breakingARotorOnTheGroundWhileSpinning(final GameTestHelper helper) {
        onTheGround(helper, "breakingARotorOnTheGroundWhileSpinning", (census, level) -> {
            final List<BlockPos> all = new ArrayList<>(census.blocks());
            all.sort(Comparator.comparingInt((BlockPos p) -> p.getY()).reversed());
            for (final BlockPos pos : all) {
                level.destroyBlock(pos, true);
            }
        });
    }

    @GameTest(template = TALL, batch = "dupe_ground_explosion", timeoutTicks = 300)
    public static void explodingARotorOnTheGroundWhileSpinning(final GameTestHelper helper) {
        onTheGround(helper, "explodingARotorOnTheGroundWhileSpinning", (census, level) -> {
            final Vec3 at = helper.absoluteVec(new Vec3(5.5, 4.5, 4.5));
            level.explode(null, at.x, at.y, at.z, 5.0f, Level.ExplosionInteraction.TNT);
        });
    }

    private static void onTheGround(final GameTestHelper helper, final String name, final BiConsumer<Census, ServerLevel> damage) {
        final ServerLevel level = helper.getLevel();
        final Census census = new Census(helper);
        final BlockPos motor = new BlockPos(4, 1, 4);
        final BlockPos mountPos = HighSpeedGameTests.buildRotor(helper, level, helper.absolutePos(motor.above()));
        final RotorMountBlockEntity mount = (RotorMountBlockEntity) level.getBlockEntity(mountPos);
        final Map<String, Integer>[] before = new Map[1];
        helper.startSequence()
                .thenExecuteAfter(2, () -> LinkageGameTests.addMotor(helper, motor, 128))
                .thenExecuteAfter(40, () -> {
                    helper.assertTrue(mount.isAssembled() && mount.getHub() != null && mount.getHub().getHinges().size() == 4, "the rotor should be assembled");
                    before[0] = census.take(null);
                    damage.accept(census, level);
                })
                .thenExecuteAfter(40, () -> {
                    final Map<String, Integer> after = census.take(null);
                    AeroSwashplate.LOGGER.info("[gametest] dupes, {}: {} items lying about, 0 in the inventory; before {}, after {}", name,
                            census.loose, before[0], after);
                    check(helper, "the damage", before[0], after);
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------------------------------------------------------

    static final class Parts {
        SwivelBearingBlockEntity turntable;
        ServerSubLevel body;
        final List<RotorMountBlockEntity> mounts = new ArrayList<>();
        final List<BlockPos> hubs = new ArrayList<>();
        final List<BlockPos> rings = new ArrayList<>();
        final List<SubLevel> blades = new ArrayList<>();
        @Nullable net.minecraft.world.entity.player.Player player;
    }

    /**
     * A link between two connectors is kept by both of them. When one of them flies away with its blade, the other cannot tell it any more that
     * the link is gone, but its item is there only once.
     */
    @GameTest(template = TALL, batch = "dupe_far_link", timeoutTicks = 200)
    public static void aLinkToWhatFlewAwayIsOneItem(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final StringBuilder report = new StringBuilder();
        final Census census = new Census(helper);
        // whose block is broken first, and how far the other one is away then
        final int[][] cases = {{0, 30}, {1, 30}, {0, 2}, {1, 2}};
        for (int i = 0; i < cases.length; i++) {
            final BlockPos stays = new BlockPos(2, 2, 1 + 2 * i);
            final BlockPos flies = new BlockPos(4, 2, 1 + 2 * i);
            for (final BlockPos block : new BlockPos[]{stays, flies}) {
                helper.setBlock(block, net.minecraft.world.level.block.Blocks.OAK_PLANKS);
                helper.setBlock(block.above(), LinkageGameTests.connector(Direction.UP));
            }
        }
        final BlockPos[][] ends = new BlockPos[cases.length][];
        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    for (int i = 0; i < cases.length; i++) {
                        final BlockPos stays = helper.absolutePos(new BlockPos(2, 3, 1 + 2 * i));
                        final BlockPos flies = helper.absolutePos(new BlockPos(4, 3, 1 + 2 * i));
                        helper.assertTrue(LinkManager.connect((LinkConnectorBlockEntity) level.getBlockEntity(stays), level.getBlockEntity(flies))
                                == LinkManager.Result.OK, "the connectors should be linked");
                        final List<BlockPos> blocks = List.of(flies.below(), flies);
                        final ServerSubLevel body = SubLevelAssemblyHelper.assembleBlocks(level, flies.below(), blocks, BoundingBox3i.from(blocks));
                        final BlockPos moved = blocksOf(level, body).stream().filter(pos -> level.getBlockEntity(pos) instanceof LinkConnectorBlockEntity)
                                .findFirst().orElseThrow();
                        RigidBodyHandle.of(body).teleport(new Vector3d(body.logicalPose().position()).add(0.0, cases[i][1], 0.0), new Quaterniond());
                        ends[i] = new BlockPos[]{stays, moved};
                    }
                })
                .thenExecuteAfter(6, () -> {
                    final int links = census.take(null).getOrDefault("aeroswashplate:link", 0);
                    helper.assertTrue(links == cases.length, "there should be one link in each case, got " + links);
                    for (int i = 0; i < cases.length; i++) {
                        for (final BlockPos end : cases[i][0] == 0 ? List.of(ends[i][0], ends[i][1]) : List.of(ends[i][1], ends[i][0])) {
                            level.destroyBlock(end, true);
                            report.append(String.format(java.util.Locale.ROOT, " | case %d: %d", i, census.take(null).getOrDefault("aeroswashplate:link", 0)));
                        }
                    }
                })
                .thenExecuteAfter(2, () -> {
                    final int links = census.take(null).getOrDefault("aeroswashplate:link", 0);
                    AeroSwashplate.LOGGER.info("[gametest] dupes, far links: {} of {} left{}", links, cases.length, report);
                    helper.assertTrue(links == cases.length, "every link should be one item, " + cases.length + " links gave " + links + report);
                })
                .thenSucceed();
    }

    /**
     * Builds the coaxial craft, spins its rotors up, counts, does the damage, lets things settle and counts again.
     */
    private static void spinning(final GameTestHelper helper, final String name, final int rpm, final BiConsumer<Parts, ServerLevel> damage) {
        final ServerLevel level = helper.getLevel();
        final Census census = new Census(helper);
        final Parts parts = new Parts();
        parts.turntable = LinkageGameTests.buildCoaxialCraft(helper, true, false, true, false, null, false, false);
        parts.turntable.getBehaviour(ScrollValueBehaviour.TYPE).setValue(0);
        final Map<String, Integer>[] built = new Map[1];
        final Map<String, Integer>[] before = new Map[1];
        helper.startSequence()
                .thenExecuteAfter(1, () -> {
                    built[0] = census.take(null);
                    parts.turntable.assembleNextTick = true;
                })
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(parts.turntable.isAssembled(), "the craft should be on the swivel bearing");
                    parts.body = (ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel(parts.turntable.getSubLevelID());
                    SmartBlockEntity motor = null;
                    for (final PlotChunkHolder holder : parts.body.getPlot().getLoadedChunks()) {
                        for (final BlockEntity blockEntity : holder.getChunk().getBlockEntities().values()) {
                            if (blockEntity instanceof final RotorMountBlockEntity mount) {
                                parts.mounts.add(mount);
                            } else if (blockEntity instanceof RingBlockEntity) {
                                parts.rings.add(blockEntity.getBlockPos());
                            } else if (blockEntity instanceof final com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity found) {
                                motor = found;
                            }
                        }
                    }
                    parts.mounts.sort(Comparator.comparingInt(m -> m.getBlockPos().getY()));
                    parts.rings.sort(Comparator.comparingInt(BlockPos::getY));
                    helper.assertTrue(motor != null && parts.mounts.size() == 2 && parts.rings.size() == 3,
                            "the motor, two rotor mounts and three rings should be on the craft");
                    motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
                })
                .thenExecuteAfter(60, () -> {
                    for (final RotorMountBlockEntity mount : parts.mounts) {
                        final RotorMountHubBlockEntity hub = mount.getHub();
                        helper.assertTrue(mount.isAssembled() && hub != null, "the rotors should be assembled");
                        parts.hubs.add(hub.getBlockPos());
                        for (final BladeHinge hinge : hub.getHinges()) {
                            final SubLevel blade = SubLevelContainer.getContainer(level).getSubLevel(hinge.blade());
                            if (blade != null) {
                                parts.blades.add(blade);
                            }
                        }
                    }
                    helper.assertTrue(parts.blades.size() == 8, "eight blades should be on their hinges, got " + parts.blades.size());
                    before[0] = census.take(null);
                    check(helper, "assembling the craft and its rotors", built[0], before[0]);
                    damage.accept(parts, level);
                })
                .thenExecuteAfter(40, () -> {
                    final Map<String, Integer> after = census.take(parts.player);
                    AeroSwashplate.LOGGER.info("[gametest] dupes, {}: {} items lying about, {} in the inventory; before {}, after {}", name,
                            census.loose, parts.player != null ? parts.player.getInventory().items.stream().mapToInt(ItemStack::getCount).sum() - 1 : 0,
                            before[0], after);
                    check(helper, "the damage", before[0], after);
                })
                .thenSucceed();
    }

    static void check(final GameTestHelper helper, final String what, final Map<String, Integer> before, final Map<String, Integer> after) {
        final List<String> gained = new ArrayList<>();
        for (final Map.Entry<String, Integer> entry : after.entrySet()) {
            final int had = before.getOrDefault(entry.getKey(), 0);
            if (entry.getValue() > had) {
                gained.add(entry.getKey() + " " + had + " -> " + entry.getValue());
            }
        }
        helper.assertTrue(gained.isEmpty(), "items came out of nothing in " + what + ": " + gained + " (before " + before + ", after " + after + ")");
    }

    // ------------------------------------------------------------------------------------------------------------
    // counting

    /**
     * What there is of each item: blocks of the test (in the world and on every sub-level made during it), links (one
     * item each), items lying about that were dropped during it, and those in the inventory of the player.
     */
    static final class Census {
        private final GameTestHelper helper;
        private final Set<UUID> oldSubLevels = new HashSet<>();
        /** items lying about at the last count, of any kind */
        int loose;

        Census(final GameTestHelper helper) {
            this.helper = helper;
            final ServerLevel level = helper.getLevel();
            Dropped.begin(level);
            for (final SubLevel subLevel : SubLevelContainer.getContainer(level).getAllSubLevels()) {
                this.oldSubLevels.add(subLevel.getUniqueId());
            }
        }

        /**
         * @return every block of the test, in the world and on its sub-levels
         */
        List<BlockPos> blocks() {
            final ServerLevel level = this.helper.getLevel();
            final List<BlockPos> blocks = new ArrayList<>();
            final AABB bounds = this.helper.getBounds();
            for (final BlockPos pos : BlockPos.betweenClosed((int) Math.floor(bounds.minX), (int) Math.floor(bounds.minY) + 1, (int) Math.floor(bounds.minZ),
                    (int) Math.ceil(bounds.maxX) - 1, (int) Math.ceil(bounds.maxY) - 1, (int) Math.ceil(bounds.maxZ) - 1)) {
                if (!level.getBlockState(pos).isAir() && !level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.BARRIER)) {
                    blocks.add(pos.immutable());
                }
            }
            for (final SubLevel subLevel : SubLevelContainer.getContainer(level).getAllSubLevels()) {
                if (!subLevel.isRemoved() && !this.oldSubLevels.contains(subLevel.getUniqueId())) {
                    blocks.addAll(blocksOf(level, subLevel));
                }
            }
            return blocks;
        }

        Map<String, Integer> take(@Nullable final net.minecraft.world.entity.player.Player player) {
            final ServerLevel level = this.helper.getLevel();
            final Map<String, Integer> count = new TreeMap<>();
            final AABB bounds = this.helper.getBounds();
            for (final BlockPos pos : BlockPos.betweenClosed((int) Math.floor(bounds.minX), (int) Math.floor(bounds.minY), (int) Math.floor(bounds.minZ),
                    (int) Math.ceil(bounds.maxX) - 1, (int) Math.ceil(bounds.maxY) - 1, (int) Math.ceil(bounds.maxZ) - 1)) {
                countBlock(level, pos, count);
            }
            for (final SubLevel subLevel : SubLevelContainer.getContainer(level).getAllSubLevels()) {
                if (!subLevel.isRemoved() && !this.oldSubLevels.contains(subLevel.getUniqueId())) {
                    for (final BlockPos pos : blocksOf(level, subLevel)) {
                        countBlock(level, pos, count);
                    }
                }
            }
            int loose = 0;
            for (final ItemEntity item : Dropped.items(level)) {
                countItem(item.getItem(), count);
                loose += item.getItem().getCount();
            }
            this.loose = loose;
            if (player != null) {
                for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                    final ItemStack stack = player.getInventory().getItem(i);
                    if (!stack.is(AllItems.WRENCH.get())) {
                        countItem(stack, count);
                    }
                }
            }
            return count;
        }
    }

    private static void countBlock(final ServerLevel level, final BlockPos pos, final Map<String, Integer> count) {
        final BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return;
        }
        final Block block = state.getBlock();
        // the plates of the rotors are part of their bearings and drop nothing of their own
        if (!state.is(AeroRegistry.ROTOR_MOUNT_HUB.get()) && !state.is(SimBlocks.SWIVEL_BEARING_LINK_BLOCK.get())) {
            countItem(new ItemStack(block.asItem()), count);
        }
        if (level.getBlockEntity(pos) instanceof final LinkConnectorBlockEntity connector) {
            for (final Link link : connector.getLinks()) {
                if (link.other().kind() == LinkEnd.Kind.RING || link.owner()) {
                    countItem(new ItemStack(AeroRegistry.LINK_ITEM.get()), count);
                }
            }
        }
    }

    private static void countItem(final ItemStack stack, final Map<String, Integer> count) {
        if (stack.isEmpty()) {
            return;
        }
        final Item item = stack.getItem();
        final ResourceLocation key = BuiltInRegistries.ITEM.getKey(item);
        // the items of this mod and of the mods it builds on; not the swivel bearing that holds the craft: Simulated
        // drops one from its plate as well as from the bearing when both go at once (not ours to change)
        final String namespace = key.getNamespace();
        if (key.equals(SWIVEL_BEARING) || !(namespace.equals(AeroSwashplate.MOD_ID) || namespace.equals("simulated")
                || namespace.equals("create") || namespace.equals("aeronautics"))) {
            return;
        }
        count.merge(key.toString(), stack.getCount(), Integer::sum);
    }

    /**
     * @return the positions of the blocks of a sub-level, in its plot
     */
    static List<BlockPos> blocksOf(final Level level, final SubLevel subLevel) {
        final List<BlockPos> blocks = new ArrayList<>();
        for (final PlotChunkHolder chunk : subLevel.getPlot().getLoadedChunks()) {
            final var box = chunk.getBoundingBox();
            if (box == null || box == dev.ryanhcode.sable.companion.math.BoundingBox3i.EMPTY) {
                continue;
            }
            for (int x = box.minX(); x <= box.maxX(); x++) {
                for (int y = box.minY(); y <= box.maxY(); y++) {
                    for (int z = box.minZ(); z <= box.maxZ(); z++) {
                        final BlockPos pos = new BlockPos(x + chunk.getPos().getMinBlockX(), y, z + chunk.getPos().getMinBlockZ());
                        if (!level.getBlockState(pos).isAir()) {
                            blocks.add(pos);
                        }
                    }
                }
            }
        }
        return blocks;
    }

    private static Vector3d worldOf(final Level level, final BlockPos pos) {
        final Vector3d at = new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        final SubLevel subLevel = dev.ryanhcode.sable.Sable.HELPER.getContaining(level, pos);
        if (subLevel != null) {
            subLevel.logicalPose().transformPosition(at);
        }
        return at;
    }
}
