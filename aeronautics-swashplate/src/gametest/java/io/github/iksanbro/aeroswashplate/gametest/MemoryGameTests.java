package io.github.iksanbro.aeroswashplate.gametest;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkRegistry;
import io.github.iksanbro.aeroswashplate.content.linkage.MovingBlocks;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import net.createmod.catnip.levelWrappers.SchematicLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * What the mod remembers about levels and blocks goes when they go.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MemoryGameTests {
    private static final String EMPTY = "empty";

    private MemoryGameTests() {
    }

    /**
     * The scenes of Ponder and the previews of schematics are levels of their own. Nobody unloads them, they are just dropped.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void theLevelOfASceneIsForgotten(final GameTestHelper helper) {
        final WeakReference<Level> scene = showScene(helper.getLevel());
        for (int i = 0; i < 40 && scene.get() != null; i++) {
            System.gc();
            try {
                Thread.sleep(25);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        helper.assertTrue(scene.get() == null, "nothing should hold the level of a scene that nobody shows any more");
        helper.succeed();
    }

    private static WeakReference<Level> showScene(final ServerLevel level) {
        final SchematicLevel scene = new SchematicLevel(level);
        final BlockPos ring = new BlockPos(1, 1, 1);
        final BlockPos connector = ring.offset(2, 1, 0);
        scene.setBlock(ring, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        scene.setBlock(connector.below(), Blocks.OAK_PLANKS.defaultBlockState(), 3);
        scene.setBlock(connector, LinkageGameTests.connector(Direction.UP), 3);
        final LinkConnectorBlockEntity end = (LinkConnectorBlockEntity) scene.getBlockEntity(connector);
        end.tick();
        if (!LinkRegistry.connectors(scene).contains(end)) {
            throw new IllegalStateException("the connector of the scene should be known");
        }
        return new WeakReference<>(scene);
    }

    /**
     * Blocks that an assembly moves are marked for the moment. The marks do not pile up.
     */
    @GameTest(template = EMPTY, batch = "memory_marks", timeoutTicks = 200)
    public static void theMarksOfMovedBlocksGo(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final BlockPos block = new BlockPos(4, 2, 4);
        final int[] marked = new int[2];
        final List<SubLevel> bodies = new ArrayList<>();
        final Runnable move = () -> {
            helper.setBlock(block, Blocks.OAK_PLANKS);
            helper.setBlock(block.above(), LinkageGameTests.connector(Direction.UP));
            final List<BlockPos> blocks = List.of(helper.absolutePos(block), helper.absolutePos(block.above()));
            bodies.add(SubLevelAssemblyHelper.assembleBlocks(level, blocks.getFirst(), blocks, BoundingBox3i.from(blocks)));
        };
        helper.startSequence()
                .thenExecuteAfter(1, () -> {
                    move.run();
                    marked[0] = MovingBlocks.marked(level);
                })
                .thenExecuteAfter(5, move)
                .thenExecuteAfter(5, move)
                .thenExecuteAfter(5, move)
                .thenExecuteAfter(5, () -> {
                    move.run();
                    marked[1] = MovingBlocks.marked(level);
                    bodies.forEach(body -> SubLevelContainer.getContainer(level).removeSubLevel(body, SubLevelRemovalReason.REMOVED));
                    AeroSwashplate.LOGGER.info("[gametest] marks of moved blocks: {} after one move, {} after five", marked[0], marked[1]);
                    helper.assertTrue(marked[1] <= marked[0], "only the blocks of the last move should be marked, got " + marked[1] + " after five moves, "
                            + marked[0] + " after one");
                })
                .thenSucceed();
    }

    /**
     * A connector is not held by what remembers it either: a link that was made in a chunk that is gone.
     */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void aConnectorThatIsGoneIsForgotten(final GameTestHelper helper) {
        final BlockPos block = new BlockPos(4, 2, 4);
        helper.setBlock(block, Blocks.OAK_PLANKS);
        helper.setBlock(block.above(), LinkageGameTests.connector(Direction.UP));
        helper.startSequence().thenExecuteAfter(2, () -> {
            final LinkConnectorBlockEntity connector = helper.getBlockEntity(block.above());
            helper.assertTrue(LinkRegistry.connectors(helper.getLevel()).contains(connector), "the connector should be known");
            helper.assertTrue(helper.getLevel().getBlockEntity(helper.absolutePos(block.above())) == connector, "at its place");
            helper.setBlock(block.above(), Blocks.AIR);
            helper.assertFalse(LinkRegistry.connectors(helper.getLevel()).contains(connector), "the connector should be forgotten");
            helper.assertTrue(LinkRegistry.get(helper.getLevel(), connector.linkPointId()) == null, "and its place");
            helper.assertTrue(LinkManager.connectorWorld(connector, false) != null, "its own place is still known to itself");
        }).thenSucceed();
    }
}
