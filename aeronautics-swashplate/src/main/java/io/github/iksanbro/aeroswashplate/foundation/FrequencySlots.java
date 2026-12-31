package io.github.iksanbro.aeroswashplate.foundation;

import com.simibubi.create.AllItems;
import io.github.iksanbro.aeroswashplate.content.linkage.LinkItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Clicking the frequency slots of a block ({@link FrequencyInputs}) with an item sets the frequency, like on Create's
 * redstone link; an empty hand clears it.
 */
public final class FrequencySlots {
    private FrequencySlots() {
    }

    /**
     * A slot that was hit
     */
    public record Hit(RingLinkBehaviour behaviour, boolean first, FaceSlot slot) {
    }

    /**
     * @return the frequency slot of {@code blockEntity} at {@code location} on {@code face}, if any
     */
    public static @Nullable Hit find(final BlockEntity blockEntity, final Direction face, final Vec3 location) {
        if (!(blockEntity instanceof final FrequencyInputs inputs) || blockEntity.getLevel() == null) {
            return null;
        }
        final BlockPos pos = blockEntity.getBlockPos();
        final BlockState state = blockEntity.getBlockState();
        final Vec3 local = location.subtract(Vec3.atLowerCornerOf(pos));
        for (final RingLinkBehaviour behaviour : inputs.frequencyInputs()) {
            for (final boolean first : new boolean[]{true, false}) {
                final FaceSlot slot = behaviour.slot(first);
                if (!slot.isOn(state, face)) {
                    continue;
                }
                slot.fromSide(face);
                final Vec3 offset = slot.getLocalOffset(blockEntity.getLevel(), pos, state);
                if (offset != null && local.distanceTo(offset) < slot.getScale() / 2.0) {
                    return new Hit(behaviour, first, slot);
                }
            }
        }
        return null;
    }

    public static void onRightClickBlock(final PlayerInteractEvent.RightClickBlock event) {
        final Player player = event.getEntity();
        if (player.isShiftKeyDown() || player.isSpectator() || !player.mayBuild()) {
            return;
        }
        final ItemStack held = player.getItemInHand(event.getHand());
        if (AllItems.WRENCH.isIn(held) || AllItems.LINKED_CONTROLLER.isIn(held) || held.getItem() instanceof LinkItem) {
            return;
        }
        final Level level = event.getLevel();
        final BlockEntity blockEntity = level.getBlockEntity(event.getPos());
        final Hit hit = blockEntity == null ? null
                : find(blockEntity, event.getHitVec().getDirection(), event.getHitVec().getLocation());
        if (hit == null) {
            return;
        }
        if (!level.isClientSide) {
            hit.behaviour().setFrequency(hit.first(), held);
            level.playSound(null, event.getPos(), SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.25f, 0.1f);
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }
}
