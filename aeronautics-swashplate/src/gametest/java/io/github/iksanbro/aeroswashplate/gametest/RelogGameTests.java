package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlock;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.InputRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Leaving the world and coming back, for what goes by the difference of two signals: two runs on the same world, see
 * {@link LinkageGameTests#craftKeepsItsPitchAcrossRelog}. Without a phase the test does nothing.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RelogGameTests {
    private static final String EMPTY = "empty";
    /**
     * What a thrust ring, a repeater, a bearing on the ground and one on a craft get on their first and on their second face
     */
    private static final int[][] SIGNALS = {{0, 9}, {2, 12}, {12, 2}, {3, 12}};
    /**
     * Where they stand with these signals [deg]. The thrust ring is down, so the rotors would push the other way: there the
     * repeater goes the other way as well, for the same turn of the craft.
     */
    private static final double[] PLACES = {-10.0 * 9 / 15, 5.0 * 10 / 15, 60.0, -54.0};

    /**
     * The same in percent, from a controller that is not there any more after the relog: the values are kept until it gives others
     */
    private static final double[] PERCENTAGES = {0.43, 0.27, -0.33, 0.61};
    private static final double[] PERCENT_PLACES = {4.3, 1.35, -29.7, 54.9};

    private RelogGameTests() {
    }

    private record Parts(UpperRingBlockEntity thrust, RepeaterRingBlockEntity repeater, AnalogBearingBlockEntity ground, AnalogBearingBlockEntity craft) {
        double[] places() {
            return new double[]{this.thrust.getCollectiveDegrees(), this.repeater.getDifferentialDegrees(), this.ground.standingAngle(), this.craft.standingAngle()};
        }

        int[][] signals() {
            return new int[][]{{this.thrust.getPlusSignal(), this.thrust.getMinusSignal()}, {this.repeater.getPlusSignal(), this.repeater.getMinusSignal()},
                    {this.ground.getSignal(0), this.ground.getSignal(1)}, {this.craft.getSignal(0), this.craft.getSignal(1)}};
        }

        PercentInputs[] blocks() {
            return new PercentInputs[]{this.thrust, this.repeater, this.ground, this.craft};
        }

        double[] percentages() {
            // (the first input of all of them is the one a positive value goes to)
            return Arrays.stream(this.blocks()).mapToDouble(block -> block.controllerLevels().get(0) - block.controllerLevels().get(1)).toArray();
        }
    }

    @GameTest(template = EMPTY, timeoutTicks = 900)
    public static void differencesHoldTheirPlaceAcrossRelog(final GameTestHelper helper) {
        relog(helper, "differences", 112, PLACES, parts -> signals(helper.getLevel(), parts, SIGNALS), parts -> {
                },
                parts -> helper.assertTrue(Arrays.deepEquals(parts.signals(), SIGNALS), "the signals should be back, " + Arrays.deepToString(parts.signals())),
                parts -> signals(helper.getLevel(), parts, new int[4][2]));
    }

    /**
     * The controller that gave the percentages comes back a little later than the rings, and gives them again.
     */
    @GameTest(template = EMPTY, timeoutTicks = 900)
    public static void percentagesHoldTheirPlaceAcrossRelog(final GameTestHelper helper) {
        final Consumer<Parts> give = parts -> {
            for (int i = 0; i < PERCENTAGES.length; i++) {
                parts.blocks()[i].give(PercentGameTests.REMOTE, 0, PERCENTAGES[i]);
            }
        };
        relog(helper, "percentages", 118, PERCENT_PLACES, give, give, parts -> {
            for (int i = 0; i < PERCENTAGES.length; i++) {
                helper.assertTrue(Math.abs(parts.percentages()[i] - PERCENTAGES[i]) < 1.0e-9, "the percentages should be back, " + Arrays.toString(parts.percentages()));
            }
        }, parts -> Arrays.stream(parts.blocks()).forEach(block -> block.release(PercentGameTests.REMOTE)));
    }

    /**
     * @param give    sets the inputs, before the server stops
     * @param again   whatever sets them again after it has started, three seconds later
     * @param after   checks the inputs after that
     * @param release takes them back
     */
    private static void relog(final GameTestHelper helper, final String name, final int chunksAway, final double[] wanted, final Consumer<Parts> give,
                              final Consumer<Parts> again, final Consumer<Parts> after, final Consumer<Parts> release) {
        final String phase = System.getProperty("aeroswashplate.gametest.phase", "");
        if (!phase.equals("save") && !phase.equals("load")) {
            helper.succeed();
            return;
        }
        final ServerLevel level = helper.getLevel();
        final BlockPos near = helper.absolutePos(new BlockPos(4, 1, 4));
        // far from every test, in a chunk of its own
        final int cx = (near.getX() >> 4) + 9;
        final int cz = (near.getZ() >> 4) + chunksAway;
        final BlockPos corner = new BlockPos(cx * 16, near.getY(), cz * 16);
        final int[] timer = new int[1];
        level.setChunkForced(cx, cz, true);
        level.getChunk(cx, cz);
        if (phase.equals("save")) {
            build(level, corner);
            helper.onEachTick(() -> {
                timer[0]++;
                final Parts parts = find(level, corner);
                if (timer[0] == 20) {
                    helper.assertTrue(parts != null, "everything should be there");
                    give.accept(parts);
                }
                if (timer[0] == 160) {
                    check(helper, name + " save", parts.places(), wanted, parts);
                    helper.succeed();
                }
            });
            return;
        }
        final double[] lowest = {90.0, 90.0, 180.0, 180.0};
        final double[] highest = {-90.0, -90.0, -180.0, -180.0};
        final int[] missing = new int[1];
        helper.onEachTick(() -> {
            timer[0]++;
            final Parts parts = find(level, corner);
            if (parts == null || !parts.ground.isAssembled() || !parts.craft.isAssembled()
                    || Double.isNaN(parts.ground.standingAngle()) || Double.isNaN(parts.craft.standingAngle())) {
                missing[0]++;
                helper.assertTrue(timer[0] < 200, "everything should come back");
                return;
            }
            if (timer[0] == missing[0] + 60) {
                again.accept(parts);
            }
            if (timer[0] < 200) {
                final double[] places = parts.places();
                for (int i = 0; i < places.length; i++) {
                    lowest[i] = Math.min(lowest[i], places[i]);
                    highest[i] = Math.max(highest[i], places[i]);
                }
            } else if (timer[0] == 200) {
                AeroSwashplate.LOGGER.info("[gametest] relog {}: from {} to {}, there after {} ticks", name, Arrays.toString(lowest), Arrays.toString(highest), missing[0]);
                check(helper, name + " load", lowest, wanted, parts);
                check(helper, name + " load", highest, wanted, parts);
                after.accept(parts);
                release.accept(parts);
            } else if (timer[0] == 320) {
                check(helper, name + " without signals", parts.places(), new double[4], parts);
                helper.succeed();
            }
        });
    }

    private static void check(final GameTestHelper helper, final String when, final double[] places, final double[] wanted, final Parts parts) {
        final StringBuilder text = new StringBuilder(when).append(':');
        double worst = 0.0;
        for (int i = 0; i < places.length; i++) {
            text.append(String.format(Locale.ROOT, " %.2f/%.2f", places[i], wanted[i]));
            worst = Math.max(worst, Math.abs(places[i] - wanted[i]));
        }
        text.append(", signals ").append(Arrays.deepToString(parts.signals())).append(", percentages ").append(Arrays.toString(parts.percentages()));
        AeroSwashplate.LOGGER.info("[gametest] relog {}", text);
        helper.assertTrue(worst < 0.5, "everything should stand where its signals want it, " + text);
    }

    private static void build(final ServerLevel level, final BlockPos corner) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                level.setBlock(corner.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
            }
        }
        final BlockPos thrust = corner.offset(3, 1, 3);
        level.setBlock(thrust.below(), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP), 3);
        ((SmartBlockEntity) level.getBlockEntity(thrust.below())).getBehaviour(ScrollValueBehaviour.TYPE).setValue(32);
        level.setBlock(thrust, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(thrust.above(), AllBlocks.SHAFT.getDefaultState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        level.setBlock(thrust.above(2), AeroRegistry.REPEATER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);

        final BlockPos ground = corner.offset(4, 4, 10);
        level.setBlock(ground, AnalogBearingBlock.withMark(AeroRegistry.COMPACT_ANALOG_BEARING.get().defaultBlockState(), Direction.NORTH, Direction.UP), 3);
        arm(level, ground, Direction.NORTH, Direction.UP);

        // a craft that stands on the ground, with its levers
        final BlockPos craft = corner.offset(11, 1, 8);
        final List<BlockPos> blocks = new ArrayList<>();
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                level.setBlock(craft.offset(x, -1, z), Blocks.IRON_BLOCK.defaultBlockState(), 3);
                blocks.add(craft.offset(x, -1, z));
            }
        }
        level.setBlock(craft, AnalogBearingBlock.withMark(AeroRegistry.COMPACT_ANALOG_BEARING.get().defaultBlockState(), Direction.UP, Direction.EAST), 3);
        blocks.add(craft);
        for (final Direction side : new Direction[]{Direction.NORTH, Direction.SOUTH}) {
            AnalogBearingGameTests.lever(level, craft.relative(side), side, 0);
            blocks.add(craft.relative(side));
        }
        for (int i = 0; i < 3; i++) {
            level.setBlock(craft.above().relative(Direction.EAST, i), Blocks.OAK_PLANKS.defaultBlockState(), 3);
            blocks.add(craft.above().relative(Direction.EAST, i));
        }
        final ServerSubLevel body = SubLevelAssemblyHelper.assembleBlocks(level, craft, blocks, BoundingBox3i.from(blocks));
        for (final BlockPos pos : DupeGameTests.blocksOf(level, body)) {
            if (level.getBlockEntity(pos) instanceof final AnalogBearingBlockEntity bearing) {
                final Direction mark = AnalogBearingBlock.mark(bearing.getBlockState());
                LinkageGameTests.glueBlocks(level, pos.above(), pos.above().relative(mark, 2));
            }
        }
    }

    private static void arm(final ServerLevel level, final BlockPos bearing, final Direction facing, final Direction mark) {
        final BlockPos front = bearing.relative(facing);
        for (int i = 0; i < 3; i++) {
            level.setBlock(front.relative(mark, i), Blocks.IRON_BLOCK.defaultBlockState(), 3);
        }
        LinkageGameTests.glueBlocks(level, front, front.relative(mark, 2));
    }

    private static @Nullable Parts find(final ServerLevel level, final BlockPos corner) {
        final BlockPos thrust = corner.offset(3, 1, 3);
        if (!(level.getBlockEntity(thrust) instanceof final UpperRingBlockEntity upper) || !(level.getBlockEntity(thrust.above(2)) instanceof final RepeaterRingBlockEntity repeater)
                || !(level.getBlockEntity(corner.offset(4, 4, 10)) instanceof final AnalogBearingBlockEntity ground)) {
            return null;
        }
        for (final SubLevel subLevel : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            if (!subLevel.isRemoved() && subLevel.logicalPose().position().distance(corner.getX() + 11.5, corner.getY() + 1.0, corner.getZ() + 8.5) < 6.0) {
                for (final BlockPos pos : DupeGameTests.blocksOf(level, subLevel)) {
                    if (level.getBlockEntity(pos) instanceof final AnalogBearingBlockEntity bearing) {
                        return new Parts(upper, repeater, ground, bearing);
                    }
                }
            }
        }
        return null;
    }

    private static void signals(final ServerLevel level, final Parts parts, final int[][] signals) {
        int part = 0;
        for (final InputRingBlockEntity ring : new InputRingBlockEntity[]{parts.thrust, parts.repeater}) {
            for (int minus = 0; minus < 2; minus++) {
                // on a block next to it
                final Direction side = ring.inputSide(minus == 0);
                final BlockPos block = ring.getBlockPos().relative(side);
                if (!level.getBlockState(block).is(Blocks.STONE)) {
                    level.setBlock(block, Blocks.STONE.defaultBlockState(), 3);
                }
                AnalogBearingGameTests.lever(level, block.relative(side), side, signals[part][minus]);
            }
            part++;
        }
        for (final AnalogBearingBlockEntity bearing : new AnalogBearingBlockEntity[]{parts.ground, parts.craft}) {
            for (int port = 0; port < 2; port++) {
                final Direction side = bearing.inputSide(port);
                AnalogBearingGameTests.lever(level, bearing.getBlockPos().relative(side), side, signals[part][port]);
            }
            part++;
        }
    }
}
