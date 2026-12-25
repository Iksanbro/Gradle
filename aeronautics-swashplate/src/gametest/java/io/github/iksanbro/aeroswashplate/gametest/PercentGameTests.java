package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllItems;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.InputRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.RepeaterRingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.SwashplateBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleSupplier;

/**
 * The inputs in percent: controllers of other mods set them to any part of a full signal, finer than the 15 steps of redstone.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PercentGameTests {
    private static final String EMPTY = "empty";
    /**
     * Names of controllers (of a mod that is there: what others gave is not kept)
     */
    static final String REMOTE = AeroSwashplate.MOD_ID + ":remote";
    private static final String OTHER = AeroSwashplate.MOD_ID + ":other";

    private PercentGameTests() {
    }

    /**
     * A block with inputs, one of its pairs, and how far that has moved it, as a part of the full stroke.
     */
    record Mechanism(String name, BlockPos pos, SmartBlockEntity entity, int plus, DoubleSupplier stroke) {
        PercentInputs block() {
            return (PercentInputs) this.entity;
        }

        int minus() {
            return this.block().opposite(this.plus);
        }

        /**
         * @return the face with the input
         */
        Direction face(final int input) {
            for (final Direction side : Direction.values()) {
                if (this.block().inputOn(side) == input) {
                    return side;
                }
            }
            throw new IllegalStateException(this.name + " has no face for input " + input);
        }

        double balance() {
            return this.block().levelOf(this.plus) - this.block().levelOf(this.minus());
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%s: %.4f of the stroke, inputs %.4f and %.4f", this.name, this.stroke.getAsDouble(),
                    this.block().levelOf(this.plus), this.block().levelOf(this.minus()));
        }
    }

    /**
     * All blocks with inputs, driven where they need it: the three rings (a tilt ring for each of its two pairs, which share one
     * full stroke), and an analog bearing with something on it.
     */
    static List<Mechanism> build(final GameTestHelper helper) {
        final BlockPos thrustAt = new BlockPos(1, 3, 1);
        final BlockPos repeaterAt = new BlockPos(7, 3, 1);
        final BlockPos[] tiltAt = {new BlockPos(1, 3, 7), new BlockPos(4, 3, 4)};
        final BlockPos bearingAt = new BlockPos(6, 3, 6);
        helper.setBlock(thrustAt, AeroRegistry.UPPER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        helper.setBlock(repeaterAt, AeroRegistry.REPEATER_RING.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        LinkageGameTests.addMotor(helper, thrustAt.below(), 64);
        LinkageGameTests.addMotor(helper, repeaterAt.below(), 64);
        new AnalogBearingGameTests.Rig(helper, bearingAt, Direction.UP, Direction.NORTH);

        final UpperRingBlockEntity thrust = helper.getBlockEntity(thrustAt);
        final RepeaterRingBlockEntity repeater = helper.getBlockEntity(repeaterAt);
        final AnalogBearingBlockEntity bearing = helper.getBlockEntity(bearingAt);
        final List<Mechanism> all = new ArrayList<>();
        all.add(new Mechanism("thrust ring", thrustAt, thrust, InputRingBlockEntity.PLUS, () -> thrust.getCollectiveDegrees() / 10.0));
        all.add(new Mechanism("repeater ring", repeaterAt, repeater, InputRingBlockEntity.PLUS, () -> repeater.getDifferentialDegrees() / 5.0));
        for (final Direction side : new Direction[]{Direction.EAST, Direction.SOUTH}) {
            final BlockPos at = tiltAt[side == Direction.EAST ? 0 : 1];
            helper.setBlock(at, AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
            final SwashplateBlockEntity tilt = helper.getBlockEntity(at);
            tilt.setMixing(SwashplateBlockEntity.MixingMode.CYCLIC_ONLY);
            // (the ring leans, and the thrust with it, to the side with less pitch)
            all.add(new Mechanism("tilt ring, " + side.getName(), at, tilt, tilt.inputOn(side),
                    () -> -tilt.getState().cyclicDeg().get(side.getAxis().ordinal()) / 10.0));
        }
        all.add(new Mechanism("analog bearing", bearingAt, bearing, 0, () -> bearing.getAngle() / 90.0));
        return all;
    }

    static void near(final GameTestHelper helper, final Mechanism one, final double wanted, final double tolerance, final String when) {
        helper.assertTrue(Math.abs(one.stroke().getAsDouble() - wanted) <= tolerance,
                String.format(Locale.ROOT, "%s it should be at %.4f, %s", when, wanted, one));
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * From -100 to 100 percent and back in steps of one percent: every step moves every block by the same bit.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void everyPercentMovesTheBlocks(final GameTestHelper helper) {
        final List<Mechanism> all = build(helper);
        final double[][] stood = new double[all.size()][201];
        final int wait = 8;
        final int[] clock = {-90};
        helper.onEachTick(() -> {
            clock[0]++;
            if (clock[0] < 0) {
                all.forEach(one -> one.block().give(REMOTE + one.plus(), one.plus(), -1.0));
                return;
            }
            final int step = clock[0] / wait;
            final int percent = step - 100;
            if (clock[0] % wait == 0 && percent <= 100) {
                all.forEach(one -> one.block().give(REMOTE + one.plus(), one.plus(), percent / 100.0));
            }
            if (clock[0] % wait == wait - 1 && percent <= 100) {
                for (int i = 0; i < all.size(); i++) {
                    stood[i][step] = all.get(i).stroke().getAsDouble();
                }
            }
            if (percent > 100) {
                for (int i = 0; i < all.size(); i++) {
                    double least = Double.POSITIVE_INFINITY;
                    double most = 0.0;
                    double worst = 0.0;
                    for (int k = 0; k <= 200; k++) {
                        worst = Math.max(worst, Math.abs(stood[i][k] - (k - 100) / 100.0));
                        if (k > 0) {
                            least = Math.min(least, stood[i][k] - stood[i][k - 1]);
                            most = Math.max(most, stood[i][k] - stood[i][k - 1]);
                        }
                    }
                    final String report = String.format(Locale.ROOT, "%s: a percent moves it by %.3f to %.3f percent, off by %.3f at most",
                            all.get(i).name(), least * 100.0, most * 100.0, worst * 100.0);
                    AeroSwashplate.LOGGER.info("[gametest] percent {}", report);
                    // (a ring is there when it is within a hundredth of a degree)
                    helper.assertTrue(worst < 0.0025 && least > 0.0075 && most < 0.0125, report);
                }
                helper.succeed();
            }
        });
    }

    /**
     * The strongest signal of an input counts, whoever gives it; the two inputs of a pair are subtracted; a negative value is
     * one for the opposite input; what lets go no longer counts.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1600)
    public static void theStrongestSignalCounts(final GameTestHelper helper) {
        final List<Mechanism> all = build(helper);
        // redstone on the two faces (0..15), what the first controller gives to the "+" input, the second to the "-" input, wanted
        final double[][] steps = {
                {0, 0, 0.43, 0, 0.43},
                {6, 0, 0.43, 0, 0.43},
                {9, 0, 0.43, 0, 0.6},
                {9, 0, -0.35, 0, 0.6 - 0.35},
                {0, 0, -0.35, 0, -0.35},
                {0, 3, -0.35, 0.8, -0.8},
                {0, 3, 0.35, 0.8, 0.35 - 0.8},
                {15, 0, 1.7, 0.01, 0.99},
                {0, 0, -1.7, 0, -1.0},
                {0, 0, 0.005, 0, 0.005},
                {0, 0, Double.NaN, 0, 0},
        };
        final var sequence = helper.startSequence().thenIdle(3);
        for (final double[] step : steps) {
            sequence.thenExecute(() -> {
                for (final Mechanism one : all) {
                    redstone(helper, one, one.plus(), (int) step[0]);
                    redstone(helper, one, one.minus(), (int) step[1]);
                    one.block().give(REMOTE + one.plus(), one.plus(), step[2]);
                    one.block().give(OTHER + one.plus(), one.minus(), step[3]);
                }
            }).thenExecuteAfter(60, () -> {
                for (final Mechanism one : all) {
                    final String when = String.format(Locale.ROOT, "with redstone %.0f and %.0f, controllers %.3f and %.3f", step[0], step[1], step[2], step[3]);
                    helper.assertTrue(Math.abs(one.balance() - step[4]) < 1.0e-6, when + " the inputs should give " + step[4] + ", " + one);
                    near(helper, one, step[4], 0.0015, when);
                }
            });
        }
        // a controller that goes away takes all it gave with it, and only that
        sequence.thenExecute(() -> all.forEach(one -> {
            one.block().give(REMOTE + one.plus(), one.plus(), 0.5);
            one.block().give(OTHER + one.plus(), one.plus(), 0.25);
        })).thenExecuteAfter(2, () -> all.forEach(one -> {
            helper.assertTrue(Math.abs(one.balance() - 0.5) < 1.0e-9, "two controllers, " + one);
            one.block().release(REMOTE);
        })).thenExecuteAfter(2, () -> all.forEach(one -> {
            helper.assertTrue(Math.abs(one.balance() - 0.25) < 1.0e-9, "one left, " + one);
        })).thenSucceed();
    }

    /**
     * An analog lever right on the face, or as good as that where two blocks would share one.
     */
    private static void redstone(final GameTestHelper helper, final Mechanism one, final int input, final int signal) {
        final Direction side = one.face(input);
        final BlockPos next = one.pos().relative(side);
        AnalogBearingGameTests.lever(helper, next, side, signal);
    }

    /**
     * What controllers gave is kept when the block is saved and loaded, and the clients get it; not that of a mod that is no
     * longer there, which nobody could take back. The wrench takes all of it back. (Leaving the world and coming back:
     * {@link RelogGameTests}.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void percentagesAreKept(final GameTestHelper helper) {
        final List<Mechanism> all = build(helper);
        final Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, AllItems.WRENCH.asStack());
        final var registries = helper.getLevel().registryAccess();
        helper.startSequence().thenExecuteAfter(3, () -> all.forEach(one -> {
            one.block().give(REMOTE + one.plus(), one.plus(), 0.43);
            one.block().give(OTHER + one.plus(), one.plus(), -0.12);
            one.block().give("gone_mod:remote" + one.plus(), one.plus(), 0.9);
        })).thenExecuteAfter(40, () -> {
            for (final Mechanism one : all) {
                near(helper, one, 0.9 - 0.12, 0.0015, "before");
                final CompoundTag saved = one.entity().saveWithoutMetadata(registries);
                final CompoundTag sent = one.entity().getUpdateTag(registries);
                final PercentInputs copy = (PercentInputs) one.entity().getType().create(one.entity().getBlockPos(), one.entity().getBlockState());
                ((BlockEntity) copy).loadWithComponents(saved, registries);
                helper.assertTrue(Math.abs(copy.controllerLevels().get(one.plus()) - 0.43) < 1.0e-9
                        && Math.abs(copy.controllerLevels().get(one.minus()) - 0.12) < 1.0e-9, "loaded again it should have 0.43 and 0.12, has "
                        + copy.controllerLevels().get(one.plus()) + " and " + copy.controllerLevels().get(one.minus()) + ", " + one);
                final SmartBlockEntity seen = (SmartBlockEntity) one.entity().getType().create(one.entity().getBlockPos(), one.entity().getBlockState());
                seen.readClient(sent, registries);
                helper.assertTrue(Math.abs(((PercentInputs) seen).controllerLevels().get(one.plus()) - 0.9) < 1.0e-9, "the clients should see 0.9, " + one);
            }
        }).thenExecuteAfter(1, () -> all.forEach(one -> {
            final BlockPos at = helper.absolutePos(one.pos());
            final Direction face = one.name().startsWith("analog") ? Direction.DOWN : one.face(one.minus());
            final BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at).add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5)), face, at, false);
            ((IWrenchable) helper.getBlockState(one.pos()).getBlock()).onWrenched(helper.getBlockState(one.pos()), new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            final PercentInputs left = helper.getBlockEntity(one.pos());
            helper.assertTrue(left.controllerLevels().isEmpty(), "the wrench should take back what controllers gave, " + one);
        })).thenSucceed();
    }

    /**
     * One input for both ways: 50 percent is the middle, like redstone 7, and the two go on evenly from there.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void halfASignalIsTheMiddle(final GameTestHelper helper) {
        final UpperRingBlockEntity.RangeMode both = UpperRingBlockEntity.RangeMode.BOTH;
        final double[][] wanted = {{0.0, -1.0}, {0.5, 0.0}, {1.0, 1.0}, {7 / 15.0, 0.0}, {0.48, 0.0}, {8 / 15.0, 1 / 8.0}, {11 / 15.0, 0.5}, {-0.4, -1.0}, {3.5 / 15.0, -0.5}};
        for (final double[] pair : wanted) {
            helper.assertTrue(Math.abs(both.map(pair[0]) - pair[1]) < 1.0e-9, "at " + pair[0] + " it should be " + pair[1] + ", is " + both.map(pair[0]));
        }
        double last = both.map(0.0);
        double most = 0.0;
        for (int k = 1; k <= 1000; k++) {
            final double next = both.map(k / 1000.0);
            helper.assertTrue(next >= last - 1.0e-12, "it should only go up, at " + k);
            most = Math.max(most, next - last);
            last = next;
        }
        helper.assertTrue(most < 0.005, "without jumps, " + most);
        helper.succeed();
    }

    /**
     * The goggles tell the percentages, and whether redstone or a controller gives them.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void gogglesShowPercentages(final GameTestHelper helper) {
        final List<Mechanism> all = build(helper);
        helper.startSequence().thenExecuteAfter(3, () -> all.forEach(one -> {
            redstone(helper, one, one.minus(), 6);
            one.block().give(REMOTE + one.plus(), one.plus(), 0.432);
        })).thenExecuteAfter(5, () -> all.forEach(one -> {
            final Component controller = one.block().describe(one.plus());
            final Component redstone = one.block().describe(one.minus());
            // (the tooltip as a whole can only be put together on a client)
            helper.assertTrue(controller.getString().contains("43%") && redstone.getString().contains("40%"), "43 and 40 percent, got "
                    + controller.getString() + " and " + redstone.getString());
        })).thenSucceed();
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * Flown in percent. Between the two redstone signals next to hovering there are six steps now, each with a climb speed of its
     * own, and so are the angle of the craft and the speed it turns with.
     */
    @GameTest(template = "field", batch = "percent_flight", timeoutTicks = 3000)
    public static void aCraftFliesByPercentages(final GameTestHelper helper) {
        final FlightGameTests.Plan plan = new FlightGameTests.Plan("percent", 27).takeOff(256);
        final int[] thrusts = {40, 38, 36, 35, 34, 33, 32, 31, 30, 29, 28, 26};
        for (final int percent : thrusts) {
            plan.add(FlightGameTests.leg("thrust " + percent, 80).thrust(0).first(f -> {
                f.shift(0.0, 120.0 - (f.heli.position().y - f.heli.ground.getY()), 0.0);
                f.heli.thrustRing.give(REMOTE, InputRingBlockEntity.PLUS, percent / 100.0);
            }));
        }
        final int[] angles = {-50, -43, -7, 1, 22, 77, 100};
        for (final int percent : angles) {
            plan.add(FlightGameTests.leg("angle " + percent, 90).climb(0.0).first(f -> {
                f.heli.thrustRing.release(REMOTE);
                f.shift(0.0, 120.0 - (f.heli.position().y - f.heli.ground.getY()), 0.0);
                f.heli.tiltRing.give(REMOTE, f.heli.tiltRing.inputOn(Direction.EAST), percent / 100.0);
            }));
        }
        final int[] turns = {3, 10, -10, 20};
        for (final int percent : turns) {
            plan.add(FlightGameTests.leg("turn " + percent, 60).climb(0.0).first(f -> {
                f.heli.tiltRing.release(REMOTE);
                f.heli.repeater.give(REMOTE, InputRingBlockEntity.PLUS, percent / 100.0);
            }), FlightGameTests.leg("stop " + percent, 60).climb(0.0).first(f -> f.heli.repeater.release(REMOTE)));
        }
        FlightGameTests.fly(helper, plan, f -> {
            final int from = f.flown.size() - thrusts.length - angles.length - 2 * turns.length;
            final List<FlightGameTests.Flown> climbs = f.flown.subList(from, from + thrusts.length);
            final List<FlightGameTests.Flown> leans = f.flown.subList(from + thrusts.length, from + thrusts.length + angles.length);
            final List<FlightGameTests.Flown> spins = f.flown.subList(from + thrusts.length + angles.length, f.flown.size());
            AeroSwashplate.LOGGER.info("[gametest] percent thrust | {}", String.join(" | ", climbs.stream()
                    .map(leg -> String.format(Locale.ROOT, "%s%%: %.2f m/s", leg.leg.name, leg.climb)).toList()));
            AeroSwashplate.LOGGER.info("[gametest] percent angle | {}", String.join(" | ", leans.stream()
                    .map(leg -> String.format(Locale.ROOT, "%s%%: %.2f°", leg.leg.name, leg.lean)).toList()));
            AeroSwashplate.LOGGER.info("[gametest] percent turn | {}", String.join(" | ", spins.stream()
                    .map(leg -> String.format(Locale.ROOT, "%s%%: %.1f°/s", leg.leg.name, leg.yawRate)).toList()));
            for (int i = 1; i < climbs.size(); i++) {
                helper.assertTrue(climbs.get(i).climb < climbs.get(i - 1).climb - 0.01, "less thrust should climb slower, " + climbs.get(i - 1) + " and " + climbs.get(i));
            }
            for (int i = 0; i < leans.size(); i++) {
                helper.assertTrue(Math.abs(leans.get(i).lean - Math.abs(angles[i]) * 0.2) < 0.3, "it should lean by " + Math.abs(angles[i]) * 0.2 + "°, " + leans.get(i));
            }
            // (what the turn before has left)
            final double[] change = new double[turns.length];
            for (int i = 0; i < turns.length; i++) {
                change[i] = spins.get(2 * i).yawRate - (i > 0 ? spins.get(2 * i - 1).yawRate : 0.0);
            }
            helper.assertTrue(change[0] * change[1] > 0.0 && change[0] * change[2] < 0.0 && change[0] * change[3] > 0.0
                    && Math.abs(change[1]) > 1.5 * Math.abs(change[0]) && Math.abs(change[3]) > 1.4 * Math.abs(change[1]),
                    "it should turn by the percentages, the rate changed by " + java.util.Arrays.toString(change));
        });
    }
}
