package io.github.iksanbro.aeroswashplate.gametest;

import com.rieno.gadgetsandgizmos.content.AnalogueContraptionControllerBlockEntity;
import com.rieno.gadgetsandgizmos.content.ContraptionNetworkLinkerData;
import com.rieno.gadgetsandgizmos.lib.control.AnalogueChannel;
import com.rieno.gadgetsandgizmos.lib.control.AnalogueChannelMode;
import com.rieno.gadgetsandgizmos.lib.control.ControllerDirectTargetReference;
import com.rieno.gadgetsandgizmos.lib.discovery.ControllerDiscoveryNode;
import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import com.rieno.gadgetsandgizmos.lib.item.ItemStorageData;
import com.rieno.gadgetsandgizmos.lib.probe.BlockEntityDataAdapterRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;

/**
 * A controller of Create Aeronautics: Gadgets &amp; Gizmos and its linker, used like a player uses them. Only touched if the mod
 * is there.
 */
final class GadgetsRig {
    private final GameTestHelper helper;
    private final Player player;
    private final ItemStack linker;
    private final AnalogueContraptionControllerBlockEntity controller;
    /**
     * The faces the linker was used on, by the key they are meant for
     */
    private final Map<String, BlockHitResult> faces = new LinkedHashMap<>();

    /**
     * @param cassette whether the linker keeps the faces in a cassette, like the one that can be crafted, or by itself, like the one
     *                 of older versions
     */
    GadgetsRig(final GameTestHelper helper, final BlockPos at, final boolean cassette) {
        this.helper = helper;
        helper.setBlock(at, BuiltInRegistries.BLOCK.get(id("analogue_contraption_controller")).defaultBlockState());
        this.controller = helper.getBlockEntity(at);
        this.player = helper.makeMockPlayer(GameType.SURVIVAL);
        this.linker = new ItemStack(BuiltInRegistries.ITEM.get(id(cassette ? "network_linker" : "contraption_network_linker")));
        helper.assertTrue(!this.linker.isEmpty(), "the linker should be there");
        if (cassette) {
            final ItemStack inside = new ItemStack(BuiltInRegistries.ITEM.get(id("cassette")));
            helper.assertTrue(!inside.isEmpty() && ItemStorageData.resolve(this.linker).isEmpty(), "the cassette should be there");
            ItemStorageData.insert(this.linker, inside);
        }
    }

    /**
     * Sets a key up like the menu of the controller does when it is saved: every press is one percent more, and it stays there.
     */
    void onePercentPerPress(final String key) {
        this.save(key, null);
    }

    private void save(final String key, final @Nullable ControllerDirectTargetReference target) {
        final AnalogueChannel channel = this.controller.getChannel(key);
        this.helper.assertTrue(channel != null, "the controller should have the key " + key);
        this.controller.applyChannelConfig(key, AnalogueChannelMode.STEP, channel.getRiseRate(), channel.getFallRate(), 0.01,
                channel.getDeadzone(), channel.getSmoothing(), null, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
                this.controller.getKeyBinding(key), target, null, this.controller.getBindingMode(key), this.controller.getBindingPreset(key));
    }

    private static ResourceLocation id(final String path) {
        return ResourceLocation.fromNamespaceAndPath("createthrusters", path);
    }

    /**
     * Uses the linker on a face of a block.
     *
     * @param key the key that will move this face, see {@link #insertLinker}
     */
    void link(final String key, final BlockPos pos, final Direction face) {
        final BlockPos at = this.helper.absolutePos(pos);
        final BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at).add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5)), face, at, false);
        this.player.setItemInHand(InteractionHand.MAIN_HAND, this.linker);
        final var result = this.linker.useOn(new UseOnContext(this.player, InteractionHand.MAIN_HAND, hit));
        this.helper.assertTrue(result.consumesAction(), "the linker should take the block, " + result);
        this.faces.put(key, hit);
    }

    /**
     * Puts the linker, or its cassette, into the controller, and ties the keys to the faces that the menu of the controller finds
     * then.
     */
    void insertLinker() {
        final ItemStack kept = ItemStorageData.resolve(this.linker);
        this.helper.assertTrue(this.controller.getLinkerSlotHandler().insertItem(0, kept.copy(), false).isEmpty(), "the controller should take " + kept);
        this.faces.forEach((key, hit) -> {
            // (what the linker keeps is the plate it puts on the face)
            final BlockPos plate = hit.getBlockPos().relative(hit.getDirection());
            ControllerDirectTargetReference target = null;
            for (final ControllerDiscoveryNode node : this.controller.getAssignableTargets()) {
                if (plate.equals(node.blockPos())) {
                    target = ContraptionNetworkLinkerData.directTargetForFace(node, hit.getDirection());
                }
            }
            this.helper.assertTrue(target != null, "the menu should have the face for " + key + ", has " + this.controller.getAssignableTargets());
            this.save(key, target);
        });
    }

    /**
     * Takes it out again.
     */
    void takeLinker() {
        this.helper.assertTrue(!this.controller.getLinkerSlotHandler().extractItem(0, 1, false).isEmpty(), "the linker should be in the controller");
    }

    /**
     * @param value how far the key is pressed, 0..1
     */
    void press(final String key, final double value) {
        this.controller.setChannelExactValue(key, value);
    }

    /**
     * @param down whether the player presses the key or lets it go
     */
    void key(final String key, final boolean down) {
        this.controller.handleControllerKeyInput(key, down);
    }

    /**
     * Breaks the controller like a player does.
     */
    void breakController() {
        final BlockPos at = this.controller.getBlockPos();
        final var level = this.helper.getLevel();
        final var state = level.getBlockState(at);
        state.onDestroyedByPlayer(level, at, this.player, false, level.getFluidState(at));
        this.helper.assertTrue(level.getBlockState(at).isAir(), "the controller should be gone");
    }

    /**
     * Ties a key of the controller to a whole block, as the portable controllers do.
     */
    void linkBlock(final String key, final BlockPos pos) {
        final BlockPos at = this.helper.absolutePos(pos);
        this.controller.setChannelDirectTarget(key, new ControllerDirectTargetReference("block:" + at.toShortString(), "", "", key, null, at));
    }

    void unlink(final String key) {
        this.controller.setChannelDirectTarget(key, null);
    }

    static Map<String, String> readable(final BlockEntity block) {
        return BlockEntityDataAdapterRegistry.readableData(block);
    }

    static TreeSet<String> writable(final BlockEntity block) {
        return new TreeSet<>(BlockEntityDataAdapterRegistry.writableData(block).keySet());
    }

    static double read(final BlockEntity block, final String port) {
        final GraphValue value = BlockEntityDataAdapterRegistry.read(block, port);
        return value != null ? value.asNumber() : Double.NaN;
    }

    static boolean write(final BlockEntity block, final String port, final double value) {
        return BlockEntityDataAdapterRegistry.write(block, port, GraphValue.number(value));
    }
}
