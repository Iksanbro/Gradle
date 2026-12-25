package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllItems;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dev.simulated_team.simulated.index.SimBlocks;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlock;
import io.github.iksanbro.aeroswashplate.content.analog.AnalogBearingBlockEntity;
import io.github.iksanbro.aeroswashplate.content.swashplate.InputRingBlock;
import io.github.iksanbro.aeroswashplate.content.swashplate.InputRingBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
import io.github.iksanbro.aeroswashplate.foundation.RingLinkBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Part of the client check: what shows a signal. The "+" and "−" of the rings and the gauges of the analog bearing with
 * several strengths, and the bearing in several positions. Then the same with percentages of a controller, between the steps of redstone.
 */
final class SignalVisuals {
    /**
     * The chunks round the scene take a while until they are drawn
     */
    private static final int WAIT = 70;
    static final int END = WAIT + 480;
    private static final BlockPos BASE = new BlockPos(-60, 100, 600);
    /**
     * Rows from the south to the north: thrust rings, repeater rings, bearings, bearings with something on them
     */
    private static final int REPEATERS = -5;
    private static final int BEARINGS = -10;
    private static final int LOADED = -17;

    private SignalVisuals() {
    }

    static void tick(final ServerLevel level, final ServerPlayer player, final int time) {
        final int t = time <= 10 ? time : Math.max(11, time - WAIT);
        switch (t) {
            case 0 -> build(level);
            case 1 -> VisualCheck.look(level, player, BASE.offset(4, 0, 0), 0.0, 1.1, 3.6);
            // (again and again while waiting: the links forget it when their chunk starts to tick)
            case 11 -> signals(level);
            case 40 -> VisualCheck.shot("s1_thrust_signs");
            case 42 -> VisualCheck.look(level, player, BASE.offset(2, 0, 0), 0.5, 0.45, 1.5);
            case 56 -> VisualCheck.shot("s2_thrust_sign_close");
            case 58 -> VisualCheck.look(level, player, BASE.offset(4, 0, REPEATERS), 0.0, 1.1, 3.6);
            case 72 -> VisualCheck.shot("s3_repeater_signs");
            case 74 -> VisualCheck.look(level, player, BASE.offset(4, 0, REPEATERS), 0.5, 0.45, 1.5);
            case 88 -> VisualCheck.shot("s4_repeater_sign_close");
            case 90 -> VisualCheck.look(level, player, BASE.offset(4, 0, BEARINGS), 0.0, 1.1, 3.6);
            case 104 -> VisualCheck.shot("s5_bearings");
            case 106 -> VisualCheck.look(level, player, BASE.offset(2, 0, BEARINGS), 0.7, 0.6, 1.4);
            case 120 -> VisualCheck.shot("s6_bearing_close");
            case 122 -> VisualCheck.look(level, player, BASE.offset(6, 0, BEARINGS), 0.9, 0.6, 1.5);
            case 136 -> VisualCheck.shot("s7_bearing_facing_south");
            case 138 -> VisualCheck.look(level, player, BASE.offset(1, 0, LOADED), 2.0, 2.4, 3.4);
            case 152 -> VisualCheck.shot("s8_bearing_turned");
            case 154 -> VisualCheck.look(level, player, BASE.offset(1, 0, LOADED), -1.6, 1.0, 1.0);
            case 168 -> VisualCheck.shot("s9_bearing_turned_close");
            case 170 -> VisualCheck.look(level, player, BASE.offset(7, 1, LOADED), 1.0, 0.8, 3.4);
            case 184 -> VisualCheck.shot("s10_bearing_on_a_wall");
            // the shaft goes through, and the pointer goes along with the plate while it turns
            case 186 -> bearing(level, BASE.offset(1, 0, LOADED), 0, 15);
            case 196 -> VisualCheck.look(level, player, BASE.offset(1, 0, LOADED), -1.9, 1.3, 1.2);
            case 198 -> VisualCheck.shot("s11_bearing_turning");
            case 200 -> {
                goggles(player, true);
                int slot = 0;
                for (final var item : new net.minecraft.world.level.ItemLike[]{AeroRegistry.COMPACT_ANALOG_BEARING_ITEM.get(), AeroRegistry.SWASHPLATE_ITEM.get(),
                        AeroRegistry.UPPER_RING_ITEM.get(), AeroRegistry.REPEATER_RING_ITEM.get(), AeroRegistry.ROTOR_MOUNT_ITEM.get(),
                        AeroRegistry.LINK_CONNECTOR_ITEM.get(), AeroRegistry.LINK_ITEM.get()}) {
                    player.getInventory().setItem(slot++, new ItemStack(item));
                }
                VisualCheck.look(level, player, BASE.offset(1, 0, LOADED), 0.3, 0.1, 1.9);
            }
            case 240 -> VisualCheck.shot("s12_goggles_bearing");
            case 242 -> VisualCheck.look(level, player, BASE.offset(4, 0, 0), 0.0, 0.5, 1.5);
            case 270 -> VisualCheck.shot("s13_goggles_thrust");
            case 272 -> VisualCheck.look(level, player, BASE.offset(4, 0, REPEATERS), 0.0, 0.5, 1.5);
            case 300 -> VisualCheck.shot("s14_goggles_repeater");
            case 304 -> {
                for (int slot = 0; slot < 7; slot++) {
                    player.getInventory().setItem(slot, ItemStack.EMPTY);
                }
                goggles(player, false);
                VisualCheck.look(level, player, BASE.offset(4, 0, 0), 0.0, 1.1, 3.6);
            }
            case 330 -> VisualCheck.shot("s15_thrust_signs_percent");
            case 332 -> VisualCheck.look(level, player, BASE.offset(4, 0, BEARINGS), 0.0, 1.1, 3.6);
            case 350 -> VisualCheck.shot("s16_bearings_percent");
            case 352 -> VisualCheck.look(level, player, BASE.offset(1, 0, LOADED), 2.0, 2.4, 3.4);
            case 368 -> {
                VisualCheck.shot("s17_bearing_turned_percent");
                goggles(player, true);
            }
            case 370 -> VisualCheck.look(level, player, BASE.offset(2, 0, 0), 0.0, 0.5, 1.5);
            case 400 -> VisualCheck.shot("s18_goggles_thrust_percent");
            case 402 -> VisualCheck.look(level, player, BASE.offset(10, 0, 0), 0.0, 0.5, 1.5);
            case 430 -> VisualCheck.shot("s19_goggles_tilt_percent");
            case 432 -> VisualCheck.look(level, player, BASE.offset(2, 0, BEARINGS), 0.0, 0.5, 1.5);
            case 460 -> VisualCheck.shot("s20_goggles_bearing_percent");
            case 464 -> goggles(player, false);
            default -> {
            }
        }
        if (t > 304) {
            percentages(level);
        }
    }

    /**
     * @param on with goggles and with everything a player sees on the screen (they show nothing to spectators)
     */
    static void goggles(final ServerPlayer player, final boolean on) {
        player.setItemSlot(EquipmentSlot.HEAD, on ? AllItems.GOGGLES.asStack() : ItemStack.EMPTY);
        VisualCheck.showGui(on);
        player.setGameMode(on ? GameType.CREATIVE : GameType.SPECTATOR);
        if (on) {
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.getInventory().selected = 8;
        }
    }

    private static void build(final ServerLevel level) {
        for (final BlockPos pos : BlockPos.betweenClosed(BASE.offset(-6, -1, -24), BASE.offset(14, 6, 6))) {
            level.setBlock(pos, pos.getY() == BASE.getY() - 1 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        }
        for (int i = 0; i < 5; i++) {
            // three with the "+" to the camera, two with the "-"
            final Direction plus = i < 3 ? Direction.SOUTH : Direction.NORTH;
            level.setBlock(BASE.offset(2 * i, 0, 0), InputRingBlock.withPlusSide(AeroRegistry.UPPER_RING.get().defaultBlockState()
                    .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), plus), 3);
            level.setBlock(BASE.offset(2 * i, 0, REPEATERS), InputRingBlock.withPlusSide(AeroRegistry.REPEATER_RING.get().defaultBlockState()
                    .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), plus), 3);
        }
        level.setBlock(BASE.offset(10, 0, 0), AeroRegistry.SWASHPLATE.get().defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y), 3);
        final BlockState bearing = AeroRegistry.COMPACT_ANALOG_BEARING.get().defaultBlockState();
        for (int i = 0; i < 3; i++) {
            // the face whose signal turns it by a positive angle to the camera
            level.setBlock(BASE.offset(2 * i, 0, BEARINGS), AnalogBearingBlock.withMark(bearing, Direction.UP, Direction.WEST), 3);
        }
        level.setBlock(BASE.offset(6, 0, BEARINGS), AnalogBearingBlock.withMark(bearing, Direction.SOUTH, Direction.UP), 3);
        level.setBlock(BASE.offset(8, 0, BEARINGS), AnalogBearingBlock.withMark(bearing, Direction.NORTH, Direction.UP), 3);

        // one with a rudder, on a shaft that turns
        final BlockPos rudder = BASE.offset(1, 0, LOADED);
        level.setBlock(rudder.below(), AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(DirectionalKineticBlock.FACING, Direction.UP), 3);
        level.setBlock(rudder, AnalogBearingBlock.withMark(bearing, Direction.UP, Direction.WEST), 3);
        for (int i = 0; i < 3; i++) {
            for (int y = 1; y <= 2; y++) {
                level.setBlock(rudder.offset(-i, y, 0), SimBlocks.WHITE_SYMMETRIC_SAIL.getDefaultState()
                        .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z), 3);
            }
        }
        if (level.getBlockEntity(rudder.below()) instanceof final SmartBlockEntity motor) {
            motor.getBehaviour(ScrollValueBehaviour.TYPE).setValue(8);
        }
        // one on a wall, with an arm that points up at rest
        final BlockPos wall = BASE.offset(7, 1, LOADED);
        level.setBlock(wall.north(), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
        level.setBlock(wall, AnalogBearingBlock.withMark(bearing, Direction.SOUTH, Direction.UP), 3);
        for (int i = 0; i < 3; i++) {
            level.setBlock(wall.south().above(i), Blocks.OAK_LOG.defaultBlockState(), 3);
        }
        LinkageGameTests.glueBlocks(level, wall.south(), wall.south().above(2));

        // (every new frequency puts all links of its network back to no signal, so the signals come later)
        for (final BlockPos pos : BlockPos.betweenClosed(BASE.offset(0, 0, LOADED), BASE.offset(8, 1, 0))) {
            if (level.getBlockEntity(pos) instanceof final InputRingBlockEntity ring) {
                frequencies(ring.getPlus(), ring.getMinus(), Items.IRON_INGOT);
            } else if (level.getBlockEntity(pos) instanceof final AnalogBearingBlockEntity analog) {
                frequencies(analog.getLink(0), analog.getLink(1), Items.REDSTONE);
            }
        }
    }

    private static void signals(final ServerLevel level) {
        final int[] strengths = {0, 7, 15, 0, 15};
        for (int i = 0; i < 5; i++) {
            for (final int row : new int[]{0, REPEATERS}) {
                if (level.getBlockEntity(BASE.offset(2 * i, 0, row)) instanceof final InputRingBlockEntity ring) {
                    HardStressGameTests.receive(ring.getPlus(), i < 3 ? strengths[i] : 0);
                    HardStressGameTests.receive(ring.getMinus(), i < 3 ? 0 : strengths[i]);
                }
            }
        }
        for (int i = 0; i < 3; i++) {
            bearing(level, BASE.offset(2 * i, 0, BEARINGS), strengths[i], 0);
        }
        bearing(level, BASE.offset(6, 0, BEARINGS), 0, 0);
        bearing(level, BASE.offset(8, 0, BEARINGS), 0, 0);
        bearing(level, BASE.offset(1, 0, LOADED), 12, 4);
        bearing(level, BASE.offset(7, 1, LOADED), 0, 10);
    }

    /**
     * What a controller of another mod gives, instead of the signals.
     */
    private static void percentages(final ServerLevel level) {
        for (final BlockPos pos : BlockPos.betweenClosed(BASE.offset(0, 0, LOADED), BASE.offset(8, 1, 0))) {
            if (level.getBlockEntity(pos) instanceof final InputRingBlockEntity ring) {
                HardStressGameTests.receive(ring.getPlus(), 0);
                HardStressGameTests.receive(ring.getMinus(), 0);
            } else if (level.getBlockEntity(pos) instanceof AnalogBearingBlockEntity) {
                bearing(level, pos, 0, 0);
            }
        }
        final double[] levels = {0.03, 0.43, 0.71, -0.22, -1.0};
        for (int i = 0; i < 5; i++) {
            give(level, BASE.offset(2 * i, 0, 0), 0, levels[i]);
            give(level, BASE.offset(2 * i, 0, REPEATERS), 0, levels[i]);
            give(level, BASE.offset(2 * i, 0, BEARINGS), 0, levels[i]);
        }
        give(level, BASE.offset(1, 0, LOADED), 0, 0.61);
        give(level, BASE.offset(7, 1, LOADED), 0, -0.33);
        give(level, BASE.offset(10, 0, 0), Direction.SOUTH.get3DDataValue(), 0.43);
        give(level, BASE.offset(10, 0, 0), Direction.WEST.get3DDataValue(), 0.08);
    }

    private static void give(final ServerLevel level, final BlockPos pos, final int input, final double percentage) {
        if (level.getBlockEntity(pos) instanceof final PercentInputs block) {
            // (a source sets one input at a time)
            block.give(PercentGameTests.REMOTE + input, input, percentage);
        }
    }

    private static void bearing(final ServerLevel level, final BlockPos pos, final int positive, final int negative) {
        if (level.getBlockEntity(pos) instanceof final AnalogBearingBlockEntity bearing) {
            HardStressGameTests.receive(bearing.getLink(0), positive);
            HardStressGameTests.receive(bearing.getLink(1), negative);
        }
    }

    private static void frequencies(final RingLinkBehaviour plus, final RingLinkBehaviour minus, final Item second) {
        plus.setFrequency(true, new ItemStack(Items.RED_DYE));
        plus.setFrequency(false, new ItemStack(second));
        minus.setFrequency(true, new ItemStack(Items.BLUE_DYE));
        minus.setFrequency(false, new ItemStack(second));
    }
}
