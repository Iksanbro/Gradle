package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.content.redstone.link.LinkBehaviour;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.swashplate.AbstractRingBlock;
import io.github.iksanbro.aeroswashplate.content.swashplate.InputRingBlock;
import io.github.iksanbro.aeroswashplate.content.swashplate.InputRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.joml.Vector3d;

/**
 * The "+" and "−" inputs of the thrust ring and the repeater ring: on opposite side faces, the difference counts.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RingInputGameTests {
    private static final String EMPTY = "empty";

    private RingInputGameTests() {
    }

    private static List<Block> rings() {
        return List.of(AeroRegistry.UPPER_RING.get(), AeroRegistry.REPEATER_RING.get());
    }

    /**
     * A signal for a side face of a ring: a stone block next to it with an analog lever on its far side
     */
    private static void signal(final GameTestHelper helper, final BlockPos ring, final Direction side, final int signal) {
        if (!helper.getBlockState(ring.relative(side)).is(Blocks.STONE)) {
            helper.setBlock(ring.relative(side), Blocks.STONE);
        }
        AnalogBearingGameTests.lever(helper, ring.relative(side, 2), side, signal);
    }

    /**
     * What the ring has been moved by, and what the signals ask for, each as a part of its full stroke
     */
    private static double[] stroke(final InputRingBlockEntity ring) {
        if (ring instanceof final UpperRingBlockEntity thrust) {
            return new double[]{thrust.getCollectiveDegrees() / 10.0, thrust.getTargetDegrees() / 10.0};
        }
        final RepeaterRingBlockEntity repeater = (RepeaterRingBlockEntity) ring;
        return new double[]{repeater.getDifferentialDegrees() / 5.0, repeater.getTargetDegrees() / 5.0};
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * Every way a ring can stand, with another signal on each of its six neighbours: only the "+" and the "−" face count.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void ringInputsInEveryOrientation(final GameTestHelper helper) {
        final BlockPos pos = new BlockPos(4, 4, 4);
        final int[] strength = {3, 5, 7, 11, 13, 2};
        for (final Direction side : Direction.values()) {
            signal(helper, pos, side, strength[side.ordinal()]);
        }
        final List<BlockState> states = new ArrayList<>();
        for (final Block block : rings()) {
            for (final Direction towards : Direction.values()) {
                for (final Direction plus : Direction.values()) {
                    if (plus.getAxis() != towards.getAxis()) {
                        final BlockState state = InputRingBlock.withPlusSide(AbstractRingBlock.withRotorSide(block.defaultBlockState(), towards), plus);
                        helper.assertTrue(InputRingBlock.plusSide(state) == plus && AbstractRingBlock.rotorSide(state) == towards, "state " + state);
                        states.add(state);
                    }
                }
            }
        }
        helper.assertTrue(states.size() == 48, "two rings, 24 ways each, got " + states.size());
        final int[] at = {0};
        final var sequence = helper.startSequence().thenIdle(3);
        for (int i = 0; i < states.size(); i++) {
            final BlockState state = states.get(i);
            sequence.thenExecute(() -> helper.setBlock(pos, state)).thenExecuteAfter(2, () -> {
                final InputRingBlockEntity ring = helper.getBlockEntity(pos);
                final Direction plus = InputRingBlock.plusSide(state);
                final int wantedPlus = strength[plus.ordinal()];
                final int wantedMinus = strength[plus.getOpposite().ordinal()];
                final String info = state + ": plus " + ring.getPlusSignal() + " of " + wantedPlus + ", minus " + ring.getMinusSignal() + " of " + wantedMinus
                        + ", target " + stroke(ring)[1];
                helper.assertTrue(InputRingBlock.plusSide(helper.getBlockState(pos)) == plus && !ring.takesAnySide(), "the inputs should stay, " + info);
                helper.assertTrue(ring.getPlusSignal() == wantedPlus && ring.getMinusSignal() == wantedMinus
                        && Math.abs(ring.balance() - (wantedPlus - wantedMinus) / 15.0) < 1.0e-9, info);
                helper.assertTrue(Math.abs(stroke(ring)[1] - (wantedPlus - wantedMinus) / 15.0) < 1.0e-9, info);
                at[0]++;
            });
        }
        sequence.thenExecute(() -> helper.assertTrue(at[0] == 48, "all states")).thenSucceed();
    }

    /**
     * Driven rings: "+" moves them one way, "−" the other, both together by the difference.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void ringInputsAreSubtracted(final GameTestHelper helper) {
        final BlockPos[] places = {new BlockPos(2, 3, 4), new BlockPos(6, 3, 4)};
        final List<InputRingBlockEntity> found = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            helper.setBlock(places[i], rings().get(i).defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
            LinkageGameTests.addMotor(helper, places[i].below(), 32);
            found.add(helper.getBlockEntity(places[i]));
            // the faces between the inputs take nothing
            helper.setBlock(places[i].west(), Blocks.REDSTONE_BLOCK);
        }
        final int[][] steps = {{15, 0}, {0, 15}, {15, 15}, {12, 3}, {3, 12}, {1, 0}, {0, 1}, {0, 0}};
        final var sequence = helper.startSequence().thenIdle(3);
        for (final int[] step : steps) {
            sequence.thenExecute(() -> {
                for (final BlockPos place : places) {
                    signal(helper, place, Direction.NORTH, step[0]);
                    signal(helper, place, Direction.SOUTH, step[1]);
                }
            }).thenExecuteAfter(50, () -> {
                final StringBuilder report = new StringBuilder();
                double worst = 0.0;
                for (final InputRingBlockEntity ring : found) {
                    final double[] stroke = stroke(ring);
                    report.append(String.format(Locale.ROOT, " %.3f", stroke[0]));
                    worst = Math.max(worst, Math.abs(stroke[0] - (step[0] - step[1]) / 15.0));
                }
                AeroSwashplate.LOGGER.info("[gametest] ring inputs {} / {}:{}", step[0], step[1], report);
                helper.assertTrue(worst < 0.005, "the rings should go by the difference of " + step[0] + " and " + step[1] + "," + report);
            });
        }
        // one signal for both ways: 7 is the middle
        sequence.thenExecute(() -> {
            ((UpperRingBlockEntity) found.get(0)).setRangeMode(UpperRingBlockEntity.RangeMode.BOTH);
            signal(helper, places[0], Direction.NORTH, 7);
        }).thenExecuteAfter(30, () -> {
            helper.assertTrue(Math.abs(stroke(found.get(0))[0]) < 0.005, "7 should be the middle, " + stroke(found.get(0))[0]);
            signal(helper, places[0], Direction.NORTH, 0);
        }).thenExecuteAfter(30, () -> helper.assertTrue(Math.abs(stroke(found.get(0))[0] + 1.0) < 0.005,
                "0 should be the full stroke down, " + stroke(found.get(0))[0])).thenSucceed();
    }

    /**
     * Each input has a frequency of its own, for Create's redstone links, which carry the strength of the signal.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void ringInputsHaveTheirOwnFrequencies(final GameTestHelper helper) {
        final BlockPos[] places = {new BlockPos(2, 3, 2), new BlockPos(6, 3, 2)};
        final ItemStack[] marks = {new ItemStack(Items.AMETHYST_SHARD), new ItemStack(Items.HONEYCOMB)};
        final BlockPos[] links = {new BlockPos(2, 3, 6), new BlockPos(6, 3, 6)};
        for (int i = 0; i < 2; i++) {
            helper.setBlock(places[i], rings().get(i).defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
            helper.setBlock(links[i].below(), Blocks.STONE);
            helper.setBlock(links[i], AllBlocks.REDSTONE_LINK.getDefaultState().setValue(BlockStateProperties.FACING, Direction.UP));
        }
        final int[][] steps = {{15, 0}, {4, 11}, {0, 6}, {0, 0}};
        final var sequence = helper.startSequence().thenExecuteAfter(3, () -> {
            for (int i = 0; i < 2; i++) {
                final LinkBehaviour transmitter = ((SmartBlockEntity) helper.getBlockEntity(links[i])).getBehaviour(LinkBehaviour.TYPE);
                transmitter.setFrequency(true, marks[i]);
                final InputRingBlockEntity ring = helper.getBlockEntity(places[i]);
                ring.getPlus().setFrequency(true, marks[0]);
                ring.getMinus().setFrequency(true, marks[1]);
            }
        });
        for (final int[] step : steps) {
            sequence.thenExecute(() -> {
                for (int i = 0; i < 2; i++) {
                    // (a lever on a block next to the link)
                    helper.setBlock(links[i].east(), Blocks.STONE);
                    AnalogBearingGameTests.lever(helper, links[i].east().above(), Direction.UP, step[i]);
                }
            }).thenExecuteAfter(25, () -> {
                for (int i = 0; i < 2; i++) {
                    final InputRingBlockEntity ring = helper.getBlockEntity(places[i]);
                    helper.assertTrue(ring.getPlusSignal() == step[0] && ring.getMinusSignal() == step[1] && Math.abs(ring.balance() - (step[0] - step[1]) / 15.0) < 1.0e-9,
                            "ring " + i + " should get " + step[0] + " and " + step[1] + ", got " + ring.getPlusSignal() + " and " + ring.getMinusSignal());
                }
            });
        }
        sequence.thenSucceed();
    }

    /**
     * The wrench moves the "+" to the face it is used on, or swaps the two; on an end it turns them. The shaft stays.
     */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void wrenchMovesTheInputs(final GameTestHelper helper) {
        final Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        final ItemStack wrench = com.simibubi.create.AllItems.WRENCH.asStack();
        player.setItemInHand(InteractionHand.MAIN_HAND, wrench);
        final BlockPos pos = new BlockPos(4, 3, 4);
        for (final Block block : rings()) {
            for (final Direction towards : Direction.values()) {
                helper.setBlock(pos, Blocks.AIR);
                helper.setBlock(pos, AbstractRingBlock.withRotorSide(block.defaultBlockState(), towards));
                for (final Direction face : Direction.values()) {
                    for (int twice = 0; twice < 2; twice++) {
                        final BlockState before = helper.getBlockState(pos);
                        final BlockPos at = helper.absolutePos(pos);
                        final BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at).add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5)), face, at, false);
                        ((InputRingBlock<?>) block).onWrenched(before, new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
                        final BlockState after = helper.getBlockState(pos);
                        final Direction was = InputRingBlock.plusSide(before);
                        final Direction is = InputRingBlock.plusSide(after);
                        final String info = block.getDescriptionId() + " towards " + towards + ", wrench on " + face + ": + " + was + " -> " + is;
                        helper.assertTrue(after.is(block) && AbstractRingBlock.rotorSide(after) == towards, "the shaft should stay, " + info);
                        if (face.getAxis() == towards.getAxis()) {
                            helper.assertTrue(is.getAxis() != was.getAxis() && is.getAxis() != towards.getAxis(), "a quarter turn, " + info);
                        } else {
                            helper.assertTrue(is == (was == face ? face.getOpposite() : face), "the + should go to the face, " + info);
                        }
                    }
                }
            }
        }
        helper.succeed();
    }

    /**
     * A ring placed by hand has its "+" to the right of the player, or ahead if the shaft runs to the right.
     */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void ringsArePlacedWithThePlusToTheRight(final GameTestHelper helper) {
        final Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        final BlockPos support = helper.absolutePos(new BlockPos(4, 3, 4));
        helper.setBlock(new BlockPos(4, 3, 4), Blocks.STONE);
        for (final Block block : rings()) {
            final ItemStack stack = new ItemStack(block);
            for (final Direction ahead : Direction.Plane.HORIZONTAL) {
                player.setYRot(ahead.toYRot());
                for (final Direction face : Direction.values()) {
                    final BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(support).add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5)), face, support, false);
                    final BlockState state = block.getStateForPlacement(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit));
                    final Direction right = ahead.getClockWise();
                    final Direction wanted = right.getAxis() == face.getAxis() ? ahead : right;
                    helper.assertTrue(state != null && InputRingBlock.plusSide(state) == wanted && AbstractRingBlock.rotorSide(state) == face,
                            "looking " + ahead + ", clicked on " + face + ": + should be " + wanted + ", got " + state);
                }
            }
        }
        helper.succeed();
    }

    /**
     * Turned or mirrored with a structure, a ring keeps its inputs on the same sides of it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void ringInputsTurnWithTheStructure(final GameTestHelper helper) {
        for (final Block block : rings()) {
            for (final Direction towards : Direction.values()) {
                for (final Direction plus : Direction.values()) {
                    if (plus.getAxis() == towards.getAxis()) {
                        continue;
                    }
                    final BlockState state = InputRingBlock.withPlusSide(AbstractRingBlock.withRotorSide(block.defaultBlockState(), towards), plus);
                    for (final Rotation rotation : Rotation.values()) {
                        final BlockState turned = state.rotate(helper.getLevel(), helper.absolutePos(BlockPos.ZERO), rotation);
                        helper.assertTrue(InputRingBlock.plusSide(turned) == rotation.rotate(plus) && AbstractRingBlock.rotorSide(turned) == rotation.rotate(towards),
                                state + " " + rotation + " -> " + turned);
                    }
                    for (final Mirror mirror : Mirror.values()) {
                        final BlockState mirrored = state.mirror(mirror);
                        helper.assertTrue(InputRingBlock.plusSide(mirrored) == mirror.mirror(plus) && AbstractRingBlock.rotorSide(mirrored) == mirror.mirror(towards),
                                state + " " + mirror + " -> " + mirrored);
                    }
                }
            }
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------------------------------------------------
    // rings from older versions

    /**
     * Saved by a version in which redstone on any side face was a "+": the ring puts its "+" where its signal comes from.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void oldRingsFindTheirInput(final GameTestHelper helper) {
        final BlockPos[] places = {new BlockPos(1, 2, 1), new BlockPos(6, 2, 1), new BlockPos(1, 2, 6), new BlockPos(6, 2, 6), new BlockPos(4, 6, 4)};
        for (int k = 0; k < places.length; k++) {
            helper.setBlock(places[k], rings().get(k % 2).defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        }
        // 0: a signal from the east; 1: a lever that is off, on a block in the west; 2: redstone on opposite sides; 3: nothing;
        // 4: a signal from the south that is only there later
        helper.setBlock(places[0].east(), Blocks.REDSTONE_BLOCK);
        helper.setBlock(places[1].west(), Blocks.STONE);
        AnalogBearingGameTests.lever(helper, places[1].west().above(), Direction.UP, 0);
        helper.setBlock(places[2].east(), Blocks.REDSTONE_BLOCK);
        helper.setBlock(places[2].west(), Blocks.REDSTONE_BLOCK);
        helper.setBlock(places[4].south(), Blocks.STONE);
        helper.setBlock(places[4].north(), Blocks.STONE);
        AnalogBearingGameTests.lever(helper, places[4].south().above(), Direction.UP, 0);
        AnalogBearingGameTests.lever(helper, places[4].north().above(), Direction.UP, 0);
        final InputRingBlockEntity[] rings = new InputRingBlockEntity[places.length];
        helper.startSequence()
                .thenExecuteAfter(2, () -> {
                    for (int k = 0; k < places.length; k++) {
                        rings[k] = helper.getBlockEntity(places[k]);
                        final CompoundTag old = rings[k].saveWithoutMetadata(helper.getLevel().registryAccess());
                        helper.assertTrue(old.contains("AnySide"), "the mark of a ring that knows its inputs");
                        old.remove("AnySide");
                        rings[k].loadWithComponents(old, helper.getLevel().registryAccess());
                        helper.assertTrue(rings[k].takesAnySide(), "an old ring takes a signal from any side");
                    }
                    helper.assertTrue(rings[0].getPlusSignal() == 15 && rings[2].getPlusSignal() == 15, "right from the start");
                })
                .thenExecuteAfter(30, () -> {
                    final String info = java.util.Arrays.stream(rings).map(r -> r.inputSide(true) + (r.takesAnySide() ? " (any)" : "")).toList().toString();
                    AeroSwashplate.LOGGER.info("[gametest] old rings: {}", info);
                    helper.assertTrue(rings[0].inputSide(true) == Direction.EAST && !rings[0].takesAnySide() && rings[0].balance() == 1.0, "where the signal is, " + info);
                    helper.assertTrue(rings[1].inputSide(true) == Direction.WEST && !rings[1].takesAnySide(), "where the lever is, " + info);
                    helper.assertTrue(rings[2].takesAnySide() && rings[2].balance() == 1.0, "a signal on opposite sides must not cancel, " + info);
                    helper.assertTrue(!rings[3].takesAnySide(), "without any redstone it is like a new one, " + info);
                    helper.assertTrue(rings[4].takesAnySide(), "two levers that are off, " + info);
                    AnalogBearingGameTests.lever(helper, places[4].south().above(), Direction.UP, 9);
                })
                .thenExecuteAfter(30, () -> {
                    helper.assertTrue(rings[4].inputSide(true) == Direction.SOUTH && !rings[4].takesAnySide() && rings[4].balance() == 0.6,
                            "the first signal should show where the + is, " + rings[4].inputSide(true) + " " + rings[4].balance());
                    // one of the two redstone blocks taken away
                    helper.setBlock(places[2].west(), Blocks.AIR);
                })
                .thenExecuteAfter(5, () -> helper.assertTrue(rings[2].inputSide(true) == Direction.EAST && !rings[2].takesAnySide() && rings[2].balance() == 1.0,
                        "what is left of the redstone, " + rings[2].inputSide(true)))
                .thenSucceed();
    }

    /**
     * Two repeater rings back to back between two rotors: neither has a ring to repeat, and they do not ask each other for one without end.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void repeatersBackToBackHaveNoSource(final GameTestHelper helper) {
        final BlockPos lower = new BlockPos(4, 4, 4);
        helper.setBlock(lower.below(), AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.DOWN));
        helper.setBlock(lower, AbstractRingBlock.withRotorSide(AeroRegistry.REPEATER_RING.get().defaultBlockState(), Direction.DOWN));
        helper.setBlock(lower.above(), AbstractRingBlock.withRotorSide(AeroRegistry.REPEATER_RING.get().defaultBlockState(), Direction.UP));
        helper.setBlock(lower.above(2), AeroRegistry.ROTOR_MOUNT.get().defaultBlockState().setValue(SwivelBearingBlock.FACING, Direction.UP));
        helper.startSequence().thenIdle(5).thenExecuteFor(40, () -> {
            for (final BlockPos pos : List.of(lower, lower.above())) {
                final RepeaterRingBlockEntity ring = helper.getBlockEntity(pos);
                helper.assertTrue(ring.towardsRotor() == (pos.equals(lower) ? Direction.DOWN : Direction.UP), "the ring should face its rotor, " + ring.towardsRotor());
                helper.assertTrue(ring.findSource() == null && ring.thrustRing() == null && ring.tiltRing() == null && ring.headRing() == null, "the ring at " + pos + " has nothing to repeat");
                helper.assertTrue(ring.basePlane(1.0f).at(new Vector3d(1.0, 0.0, 0.0)) == 0.0, "the ring at " + pos + " should stand level");
            }
        }).thenSucceed();
    }
}
