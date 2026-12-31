package io.github.iksanbro.aeroswashplate.gametest;

import com.simibubi.create.AllItems;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsPacket;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import io.github.iksanbro.aeroswashplate.AeroRegistry;
import io.github.iksanbro.aeroswashplate.AeroSwashplate;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkConnectorBlockEntity;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkManager;
import io.github.iksanbro.aeroswashplate.content.swashplate.UpperRingBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.KeyedScrollValueBehaviour;
import io.github.iksanbro.aeroswashplate.foundation.RingLinkBehaviour;
import io.github.iksanbro.aeroswashplate.requirements.OtherMod;
import io.github.iksanbro.aeroswashplate.requirements.Requirements;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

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

    /**
     * Who may not build does not change frequencies and does not take links off, like with the settings and the wrench of Create.
     */
    @GameTest(template = EMPTY)
    public static void whoMayNotBuildChangesNothing(final GameTestHelper helper) {
        final BlockPos ringPos = place(helper, new BlockPos(2, 2, 2), AeroRegistry.UPPER_RING.get().defaultBlockState()
                .setValue(RotatedPillarKineticBlock.AXIS, Direction.Axis.Y));
        place(helper, new BlockPos(4, 3, 2), net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
        final BlockPos connectorPos = place(helper, new BlockPos(4, 4, 2), LinkageGameTests.connector(Direction.UP));
        helper.runAfterDelay(2, () -> {
            final UpperRingBlockEntity ring = helper.getBlockEntity(ringPos);
            final LinkConnectorBlockEntity connector = helper.getBlockEntity(connectorPos);
            helper.assertTrue(LinkManager.connect(connector, ring) == LinkManager.Result.OK, "the link should hold");
            final Vector3d from = LinkManager.connectorWorld(connector, false);
            final Vector3d middle = new Vector3d(from).add(LinkManager.otherEndWorld(connector, connector.getLinks().getFirst(), false)).mul(0.5);
            final BlockPos pos = helper.absolutePos(ringPos);
            final RingLinkBehaviour input = ring.getPlus();
            for (final boolean mayBuild : new boolean[]{false, true}) {
                final Player player = helper.makeMockPlayer(mayBuild ? GameType.SURVIVAL : GameType.ADVENTURE);
                player.getAbilities().mayBuild = mayBuild;

                // a frequency
                Vec3 slot = null;
                Direction face = null;
                for (final Direction side : Direction.values()) {
                    if (input.slot(true).isOn(ring.getBlockState(), side)) {
                        input.slot(true).fromSide(side);
                        slot = Vec3.atLowerCornerOf(pos).add(input.slot(true).getLocalOffset(helper.getLevel(), pos, ring.getBlockState()));
                        face = side;
                    }
                }
                helper.assertTrue(slot != null, "the ring should have slots for a frequency");
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE));
                NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, pos, new BlockHitResult(slot, face, pos, false)));
                final boolean set = ring.saveWithoutMetadata(helper.getLevel().registryAccess()).toString().contains("minecraft:apple");
                helper.assertTrue(set == mayBuild, "who may " + (mayBuild ? "" : "not ") + "build should " + (mayBuild ? "" : "not ") + "set the frequency");

                // a link, looked at from the side
                player.moveTo(middle.x, middle.y - player.getEyeHeight(), middle.z + 2.0, 180.0f, 0.0f);
                player.setYHeadRot(180.0f);
                player.setShiftKeyDown(true);
                player.setItemInHand(InteractionHand.MAIN_HAND, AllItems.WRENCH.asStack());
                final Vec3 behind = new Vec3(middle.x, middle.y, middle.z - 1.0);
                NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, BlockPos.containing(behind),
                        new BlockHitResult(behind, Direction.SOUTH, BlockPos.containing(behind), false)));
                helper.assertTrue(connector.getLinks().size() == (mayBuild ? 0 : 1), "who may " + (mayBuild ? "" : "not ") + "build should "
                        + (mayBuild ? "" : "not ") + "take the link off, " + connector.getLinks().size() + " are left");
            }
            helper.succeed();
        });
    }

    private static BlockPos place(final GameTestHelper helper, final BlockPos pos, final BlockState state) {
        helper.setBlock(pos, state);
        return pos;
    }

    /**
     * Everything this mod uses of the other mods is there, in the versions of them that are installed: nothing to tell the player.
     */
    @GameTest(template = "empty")
    public static void theOtherModsFit(final GameTestHelper helper) {
        final Requirements requirements = Requirements.get();
        helper.assertTrue(requirements.areMet() && requirements.problems().isEmpty(), "nothing should be missing, but " + requirements.problems());
        for (final OtherMod mod : OtherMod.values()) {
            helper.assertTrue(requirements.fits(mod) == ModList.get().isLoaded(mod.id()), mod + " should be used if it is there");
        }
        helper.succeed();
    }
}
