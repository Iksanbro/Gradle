package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import dev.simulated_team.simulated.index.SimBlocks;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlock;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The compact analog bearing in the hands of a player: placing it, the wrench, redstone next to it, putting it together and
 * taking it apart, breaking it.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AnalogBearingUseGameTests {
    private static final String EMPTY = "empty";

    private AnalogBearingUseGameTests() {
    }

    /**
     * Every way the bearing can stand
     */
    private static List<BlockState> states() {
        final List<BlockState> states = new ArrayList<>();
        for (final Direction facing : Direction.values()) {
            for (final Direction mark : Direction.values()) {
                if (mark.getAxis() != facing.getAxis()) {
                    states.add(AnalogBearingBlock.withMark(AeroRegistry.COMPACT_ANALOG_BEARING.get().defaultBlockState(), facing, mark));
                }
            }
        }
        return states;
    }

    private static BlockHitResult hit(final BlockPos pos, final Direction face) {
        return new BlockHitResult(Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5)), face, pos, false);
    }

    /**
     * A click with an empty hand
     */
    private static void click(final GameTestHelper helper, final AnalogBearingBlockEntity bearing) {
        final Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        final BlockPos pos = bearing.getBlockPos();
        bearing.getBlockState().useItemOn(ItemStack.EMPTY, helper.getLevel(), player, InteractionHand.MAIN_HAND, hit(pos, Direction.NORTH));
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * Placed on the floor, a wall or the ceiling it faces away from it, with Shift towards it. The signals come from the left
     * and from the right of the player.
     */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void analogIsPlacedFacingAway(final GameTestHelper helper) {
        final Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        final BlockPos support = helper.absolutePos(new BlockPos(4, 3, 4));
        helper.setBlock(new BlockPos(4, 3, 4), Blocks.STONE);
        final AnalogBearingBlock block = AeroRegistry.COMPACT_ANALOG_BEARING.get();
        for (final boolean shift : new boolean[]{false, true}) {
            player.setShiftKeyDown(shift);
            for (final Direction ahead : Direction.Plane.HORIZONTAL) {
                player.setYRot(ahead.toYRot());
                for (final Direction face : Direction.values()) {
                    final BlockState state = block.getStateForPlacement(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, new ItemStack(block), hit(support, face)));
                    final Direction facing = shift ? face.getOpposite() : face;
                    final Direction mark = face.getAxis() == Direction.Axis.Y ? ahead : Direction.UP;
                    helper.assertTrue(state != null && state.getValue(AnalogBearingBlock.FACING) == facing && AnalogBearingBlock.mark(state) == mark,
                            "looking " + ahead + (shift ? " with Shift" : "") + ", clicked on " + face + ": " + state);
                }
            }
        }
        helper.succeed();
    }

    /**
     * Turned with a structure it keeps its inputs, in a mirrored one it still turns to the stronger of the same two faces.
     */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void analogTurnsWithTheStructure(final GameTestHelper helper) {
        helper.assertTrue(states().size() == 24, "24 ways to stand");
        for (final BlockState state : states()) {
            final Direction facing = state.getValue(AnalogBearingBlock.FACING);
            final Direction mark = AnalogBearingBlock.mark(state);
            final Direction positive = AnalogBearingBlock.positiveSide(state);
            for (final Rotation rotation : Rotation.values()) {
                final BlockState turned = state.rotate(helper.getLevel(), helper.absolutePos(BlockPos.ZERO), rotation);
                helper.assertTrue(turned.getValue(AnalogBearingBlock.FACING) == rotation.rotate(facing) && AnalogBearingBlock.mark(turned) == rotation.rotate(mark)
                        && AnalogBearingBlock.positiveSide(turned) == rotation.rotate(positive), state + " " + rotation + " -> " + turned);
            }
            for (final Mirror mirror : Mirror.values()) {
                final BlockState mirrored = state.mirror(mirror);
                helper.assertTrue(mirrored.getValue(AnalogBearingBlock.FACING) == mirror.mirror(facing) && AnalogBearingBlock.mark(mirrored) == mirror.mirror(mark)
                        && AnalogBearingBlock.isInput(mirrored, mirror.mirror(positive)), state + " " + mirror + " -> " + mirrored);
            }
        }
        helper.succeed();
    }

    /**
     * The wrench turns it about the face it is used on, the mark along with it. One with something on it is taken apart first.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void wrenchTurnsTheAnalogBearing(final GameTestHelper helper) {
        final Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, AllItems.WRENCH.asStack());
        final BlockPos pos = new BlockPos(6, 3, 6);
        final BlockPos at = helper.absolutePos(pos);
        for (final BlockState state : states()) {
            for (final Direction face : Direction.values()) {
                helper.setBlock(pos, Blocks.AIR);
                helper.setBlock(pos, state);
                ((IWrenchable) state.getBlock()).onWrenched(state, new UseOnContext(player, InteractionHand.MAIN_HAND, hit(at, face)));
                final BlockState after = helper.getBlockState(pos);
                helper.assertTrue(after.is(state.getBlock())
                        && after.getValue(AnalogBearingBlock.FACING) == state.getValue(AnalogBearingBlock.FACING).getClockWise(face.getAxis())
                        && AnalogBearingBlock.mark(after) == AnalogBearingBlock.mark(state).getClockWise(face.getAxis()), state + ", wrench on " + face + " -> " + after);
            }
        }
        helper.setBlock(pos, Blocks.AIR);

        final AnalogBearingGameTests.Rig rig = new AnalogBearingGameTests.Rig(helper, new BlockPos(3, 3, 3), Direction.UP, Direction.NORTH);
        final BlockPos front = rig.pos.above();
        final BlockState sail = helper.getBlockState(front);
        helper.startSequence().thenExecuteAfter(3, () -> rig.signals(7, 0)).thenExecuteAfter(40, () -> {
            helper.assertTrue(rig.bearing().isAssembled() && Math.abs(rig.bearing().standingAngle() - 42.0) < 0.5, "it should be turned, " + rig.bearing().standingAngle());
            final BlockPos bearing = helper.absolutePos(rig.pos);
            final BlockState state = helper.getBlockState(rig.pos);
            ((IWrenchable) state.getBlock()).onWrenched(state, new UseOnContext(player, InteractionHand.MAIN_HAND, hit(bearing, Direction.UP)));
        }).thenExecuteAfter(3, () -> {
            final BlockState after = helper.getBlockState(rig.pos);
            helper.assertTrue(!rig.bearing().isAssembled() && !after.getValue(SwivelBearingBlock.ASSEMBLED) && after.getValue(AnalogBearingBlock.FACING) == Direction.UP
                    && AnalogBearingBlock.mark(after) == Direction.EAST, "taken apart and turned, " + after);
            helper.assertTrue(helper.getBlockState(front).equals(sail) && helper.getBlockState(front.north()).equals(sail), "the sails should be back as they were built");
        }).thenSucceed();
    }

    /**
     * Wire next to one of the two input faces turns to it and gives it its signal, wire next to the other faces does neither.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void analogTakesWireOnTwoFaces(final GameTestHelper helper) {
        final BlockPos pos = new BlockPos(4, 2, 4);
        helper.setBlock(pos, AnalogBearingBlock.withMark(AeroRegistry.COMPACT_ANALOG_BEARING.get().defaultBlockState(), Direction.UP, Direction.NORTH));
        for (final Direction side : Direction.Plane.HORIZONTAL) {
            for (int i = 1; i <= 2; i++) {
                helper.setBlock(pos.relative(side, i).below(), Blocks.STONE);
                helper.setBlock(pos.relative(side, i), Blocks.REDSTONE_WIRE);
            }
            helper.setBlock(pos.relative(side, 3).below(), Blocks.STONE);
            AnalogBearingGameTests.lever(helper, pos.relative(side, 3), Direction.UP, 5 + side.get2DDataValue());
        }
        // (an analog lever gives its new signal after 15 ticks)
        helper.startSequence().thenExecuteAfter(25, () -> {
            final AnalogBearingBlockEntity bearing = helper.getBlockEntity(pos);
            for (int port = 0; port < 2; port++) {
                final Direction side = bearing.inputSide(port);
                final BlockState wire = helper.getBlockState(pos.relative(side));
                helper.assertTrue(bearing.getSignal(port) == 5 + side.get2DDataValue() - 1 && wire.getValue(RedStoneWireBlock.POWER) == bearing.getSignal(port),
                        side + " should get " + (4 + side.get2DDataValue()) + ", got " + bearing.getSignal(port) + ", wire " + wire);
                helper.assertTrue(wire.getValue(RedStoneWireBlock.PROPERTY_BY_DIRECTION.get(side.getOpposite())) == RedstoneSide.SIDE, "the wire should turn to it, " + wire);
            }
            helper.assertTrue(!bearing.isAssembled(), "with nothing on it there is nothing to assemble");
        }).thenSucceed();
    }

    /**
     * It assembles by itself when the signals start to differ and something is on it, and only then. Taken apart by hand it
     * stays apart until a signal changes. Levers stay on its casing all the while.
     */
    @GameTest(template = EMPTY, timeoutTicks = 500)
    public static void analogAssemblesByItsSignals(final GameTestHelper helper) {
        final AnalogBearingGameTests.Rig rig = new AnalogBearingGameTests.Rig(helper, new BlockPos(4, 3, 4), Direction.UP, Direction.NORTH);
        final BlockPos front = rig.pos.above();
        final BlockState sail = helper.getBlockState(front);
        helper.setBlock(front.north(), Blocks.AIR);
        helper.setBlock(front, Blocks.AIR);
        // on the faces without a signal as well: a lever and a torch
        helper.setBlock(rig.pos.north(), Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACING, Direction.NORTH));
        helper.setBlock(rig.pos.south(), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.SOUTH));
        final Consumer<String> casing = when -> {
            helper.assertTrue(helper.getBlockState(rig.pos.north()).is(Blocks.LEVER) && helper.getBlockState(rig.pos.south()).is(Blocks.WALL_TORCH)
                    && AllBlocks.ANALOG_LEVER.has(helper.getBlockState(rig.pos.east()))
                    && AllBlocks.ANALOG_LEVER.has(helper.getBlockState(rig.pos.west())), when + ": what is on the casing should stay there");
        };
        helper.startSequence()
                .thenExecuteAfter(3, () -> rig.signals(9, 2))
                .thenExecuteAfter(20, () -> {
                    helper.assertTrue(!rig.bearing().isAssembled(), "nothing is on it");
                    rig.signals(4, 4);
                    helper.setBlock(front, sail);
                    helper.setBlock(front.north(), sail);
                })
                .thenExecuteAfter(20, () -> {
                    helper.assertTrue(!rig.bearing().isAssembled(), "equal signals do not turn it");
                    rig.signals(9, 4);
                })
                .thenExecuteAfter(40, () -> {
                    helper.assertTrue(rig.bearing().isAssembled() && Math.abs(rig.bearing().standingAngle() - 30.0) < 0.5, "it should turn by itself, " + rig.bearing().standingAngle());
                    casing.accept("assembled");
                    click(helper, rig.bearing());
                })
                .thenExecuteAfter(40, () -> {
                    helper.assertTrue(!rig.bearing().isAssembled() && helper.getBlockState(front).equals(sail) && helper.getBlockState(front.north()).equals(sail),
                            "a click takes it apart, with the signals still on it stays apart");
                    casing.accept("taken apart");
                    click(helper, rig.bearing());
                })
                .thenExecuteAfter(40, () -> {
                    helper.assertTrue(rig.bearing().isAssembled() && Math.abs(rig.bearing().standingAngle() - 30.0) < 0.5, "a click puts it together again, " + rig.bearing().standingAngle());
                    click(helper, rig.bearing());
                })
                .thenExecuteAfter(20, () -> {
                    helper.assertTrue(!rig.bearing().isAssembled(), "apart again");
                    rig.signals(9, 9);
                })
                .thenExecuteAfter(20, () -> {
                    helper.assertTrue(!rig.bearing().isAssembled(), "equal signals do not turn it");
                    rig.signals(8, 9);
                })
                .thenExecuteAfter(40, () -> {
                    helper.assertTrue(rig.bearing().isAssembled() && Math.abs(rig.bearing().standingAngle() + 6.0) < 0.5, "a new signal turns it, " + rig.bearing().standingAngle());
                    casing.accept("at the end");
                })
                .thenSucceed();
    }

    // ------------------------------------------------------------------------------------------------------------
    // items

    /**
     * Broken, taken along with the wrench, taken apart: every item is there once, none twice.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dupe_analog")
    public static void analogItemsStayTheSame(final GameTestHelper helper) {
        final ServerLevel level = helper.getLevel();
        final Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, AllItems.WRENCH.asStack());
        items(helper, "one by one", player, true, rigs -> {
            // the bearing, the plate, the wrench with Shift, by hand, by hand with something in the way, what is on it
            level.destroyBlock(rigs.get(0).bearing().getBlockPos(), true);
            level.destroyBlock(rigs.get(1).bearing().getPlatePos(), true);
            final BlockPos pos = rigs.get(2).bearing().getBlockPos();
            ((IWrenchable) level.getBlockState(pos).getBlock()).onSneakWrenched(level.getBlockState(pos),
                    new UseOnContext(player, InteractionHand.MAIN_HAND, hit(pos, Direction.NORTH)));
            click(helper, rigs.get(3).bearing());
            level.setBlockAndUpdate(helper.absolutePos(rigs.get(4).pos.above().north()), Blocks.STONE.defaultBlockState());
            click(helper, rigs.get(4).bearing());
            final AnalogBearingBlockEntity last = rigs.get(5).bearing();
            level.destroyBlock(last.getPlatePos().above(), true);
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dupe_analog_explosion")
    public static void explodingTheAnalogBearing(final GameTestHelper helper) {
        items(helper, "explosion", null, false, rigs -> {
            final Vec3 at = helper.absoluteVec(new Vec3(4.5, 3.5, 4.5));
            helper.getLevel().explode(null, at.x, at.y, at.z, 6.0f, Level.ExplosionInteraction.TNT);
        });
    }

    /**
     * @param exact nothing gets lost either
     */
    private static void items(final GameTestHelper helper, final String name, final @Nullable Player player, final boolean exact,
                              final Consumer<List<AnalogBearingGameTests.Rig>> damage) {
        final ServerLevel level = helper.getLevel();
        final DupeGameTests.Census census = new DupeGameTests.Census(helper);
        final List<AnalogBearingGameTests.Rig> rigs = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            rigs.add(new AnalogBearingGameTests.Rig(helper, new BlockPos(1 + 3 * (i % 3), 2, 2 + 4 * (i / 3)), Direction.UP, Direction.NORTH));
        }
        final Map<String, Integer>[] before = new Map[1];
        helper.startSequence()
                .thenExecuteAfter(3, () -> {
                    for (final AnalogBearingGameTests.Rig rig : rigs) {
                        rig.signals(8, 0);
                    }
                })
                .thenExecuteAfter(30, () -> {
                    for (final AnalogBearingGameTests.Rig rig : rigs) {
                        helper.assertTrue(rig.bearing().isAssembled(), "every bearing should be assembled");
                    }
                    before[0] = census.take(player);
                    damage.accept(rigs);
                })
                .thenExecuteAfter(40, () -> {
                    final Map<String, Integer> after = census.take(player);
                    AeroSwashplate.LOGGER.info(String.format(Locale.ROOT, "[gametest] analog items, %s: %d lying about; before %s, after %s", name, census.loose, before[0], after));
                    DupeGameTests.check(helper, name, before[0], after);
                    helper.assertTrue(before[0].getOrDefault("aeroswashplate:compact_analog_bearing", 0) == 6, "six bearings before, " + before[0]);
                    if (exact) {
                        helper.assertTrue(after.equals(before[0]), "nothing should get lost, before " + before[0] + ", after " + after);
                    }
                    // (the plate is that of a swivel bearing)
                    for (final ItemEntity item : level.getEntities(EntityType.ITEM, ItemEntity::isAlive)) {
                        helper.assertTrue(!item.getItem().is(SimBlocks.SWIVEL_BEARING.asItem()), "no swivel bearing should drop");
                    }
                    int left = 0;
                    for (final SubLevel subLevel : SubLevelContainer.getContainer(level).getAllSubLevels()) {
                        left += subLevel.isRemoved() ? 0 : 1;
                    }
                    AeroSwashplate.LOGGER.info("[gametest] analog items, {}: {} sub-levels in the world", name, left);
                })
                .thenSucceed();
    }
}
