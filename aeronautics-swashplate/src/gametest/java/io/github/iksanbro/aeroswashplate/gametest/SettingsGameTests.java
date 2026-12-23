package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsPacket;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlock;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollValueBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * The settings on the blocks of the mod, changed the way a player changes them: through Create's settings packet.
 */
@GameTestHolder(AeroSwashplate.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SettingsGameTests {
    private static final String EMPTY = "empty";

    private SettingsGameTests() {
    }

    /**
     * Every setting of every block of the mod is picked in turn, with the value the settings screen would send. Only
     * that setting changes, and a setting that goes below zero can be set below zero.
     */
    @GameTest(template = EMPTY)
    public static void everySettingChangesOnItsOwn(final GameTestHelper helper) {
        final List<BlockPos> blocks = new ArrayList<>();
        blocks.add(place(helper, new BlockPos(1, 2, 1), AeroRegistry.SWASHPLATE.get().defaultBlockState()
                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y)));
        blocks.add(place(helper, new BlockPos(3, 2, 1), AeroRegistry.UPPER_RING.get().defaultBlockState()
                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y)));
        blocks.add(place(helper, new BlockPos(5, 2, 1), AeroRegistry.REPEATER_RING.get().defaultBlockState()
                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y)));
        blocks.add(place(helper, new BlockPos(1, 2, 3), AeroRegistry.SWIVEL_PROPELLER_BEARING.get().defaultBlockState()
                .setValue(SwivelBearingBlock.FACING, Direction.UP)));
        blocks.add(place(helper, new BlockPos(3, 2, 3), AeroRegistry.COMPACT_ROTOR_BEARING.get().defaultBlockState()
                .setValue(SwivelBearingBlock.FACING, Direction.UP)));

        final BlockPos analog = place(helper, new BlockPos(5, 2, 3), AeroRegistry.COMPACT_ANALOG_BEARING.get().defaultBlockState());
        blocks.add(analog);

        // a player that is not logged in: logging one in sends packets other mods refuse to send to a mock connection
        final ServerPlayer player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("aeroswashplate settings".getBytes()), "settings_test"));
        final BlockPos near = helper.absolutePos(new BlockPos(3, 2, 2));
        player.moveTo(near.getX() + 0.5, near.getY(), near.getZ() + 0.5);

        helper.runAfterDelay(2, () -> {
            final StringBuilder report = new StringBuilder();
            for (final BlockPos relative : blocks) {
                final BlockPos pos = helper.absolutePos(relative);
                final SmartBlockEntity be = helper.getBlockEntity(relative);
                final List<ValueSettingsBehaviour> settings = new ArrayList<>();
                for (final BlockEntityBehaviour behaviour : be.getAllBehaviours()) {
                    if (behaviour instanceof final ValueSettingsBehaviour setting && setting.acceptsValueSettings()) {
                        settings.add(setting);
                    }
                }
                final String name = net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()).getPath();
                helper.assertTrue(!settings.isEmpty(), name + " should have settings, " + be.getAllBehaviours());
                for (final ValueSettingsBehaviour setting : settings) {
                    final List<ValueSettingsBehaviour.ValueSettings> before = new ArrayList<>();
                    for (final ValueSettingsBehaviour other : settings) {
                        before.add(other.getValueSettings());
                    }
                    final ValueSettingsBoard board = setting.createBoard(player, null);
                    final ValueSettingsBehaviour.ValueSettings old = setting.getValueSettings();
                    final int row;
                    final int value;
                    if (setting instanceof ScrollOptionBehaviour<?>) {
                        // the next option
                        row = 0;
                        value = (old.value() + 1) % (board.maxValue() + 1);
                    } else {
                        // the last row (the negative one, where there is one) and a value other than the current one
                        row = board.rows().size() - 1;
                        value = old.row() == row && old.value() == 1 ? 2 : 1;
                    }
                    new ValueSettingsPacket(pos, row, value, null, null, Direction.UP, false, setting.netId()).handle(player);

                    final ValueSettingsBehaviour.ValueSettings now = setting.getValueSettings();
                    report.append(String.format(" %s %s:%s->%s", name,
                            setting.getClass().getSimpleName(), old, now));
                    helper.assertTrue(now.equals(new ValueSettingsBehaviour.ValueSettings(row, value)),
                            "the picked setting should change, " + name + " " + old + " -> " + now);
                    for (int i = 0; i < settings.size(); i++) {
                        final ValueSettingsBehaviour other = settings.get(i);
                        if (other != setting) {
                            helper.assertTrue(other.getValueSettings().equals(before.get(i)),
                                    "only the picked setting should change, " + name + " " + before.get(i) + " -> " + other.getValueSettings());
                        }
                    }
                    if (setting instanceof final ScrollValueBehaviour scroll && !(setting instanceof ScrollOptionBehaviour<?>)) {
                        // (the analog bearing has two faces for its two directions)
                        final boolean signed = !relative.equals(analog);
                        helper.assertTrue(((KeyedScrollValueBehaviour) scroll).signed() == signed && board.rows().size() == (signed ? 2 : 1),
                                "a setting that goes below zero has a row for that, " + name);
                        helper.assertTrue(scroll.getValue() == (signed ? -value : value), "the row should give the value picked, " + scroll.getValue());
                    }
                }
            }
            AeroSwashplate.LOGGER.info("[gametest] settings:{}", report);
            helper.succeed();
        });
    }

    private static BlockPos place(final GameTestHelper helper, final BlockPos pos, final BlockState state) {
        helper.setBlock(pos, state);
        return pos;
    }
}
