package io.github.iksanbro.aeroswashplate.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxRenderer;
import io.github.iksanbro.aeroswashplate.foundation.FaceSlot;
import io.github.iksanbro.aeroswashplate.foundation.FrequencyInputs;
import io.github.iksanbro.aeroswashplate.foundation.RingLinkBehaviour;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Draws the items in the frequency slots of a block, on every face that has them.
 */
final class FrequencyItems {
    private FrequencyItems() {
    }

    static <T extends BlockEntity & FrequencyInputs> void render(final T blockEntity, final PoseStack poseStack,
                                                                 final MultiBufferSource buffers, final int light, final int overlay) {
        for (final RingLinkBehaviour link : blockEntity.frequencyInputs()) {
            for (final boolean first : new boolean[]{true, false}) {
                final ItemStack stack = link.frequency(first);
                if (stack.isEmpty()) {
                    continue;
                }
                final FaceSlot slot = link.slot(first);
                for (final Direction side : Direction.values()) {
                    if (!slot.isOn(blockEntity.getBlockState(), side)) {
                        continue;
                    }
                    slot.fromSide(side);
                    poseStack.pushPose();
                    slot.transform(blockEntity.getLevel(), blockEntity.getBlockPos(), blockEntity.getBlockState(), poseStack);
                    ValueBoxRenderer.renderItemIntoValueBox(stack, poseStack, buffers, light, overlay);
                    poseStack.popPose();
                }
            }
        }
    }
}
