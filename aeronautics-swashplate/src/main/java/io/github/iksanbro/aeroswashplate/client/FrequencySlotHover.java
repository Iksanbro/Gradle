package io.github.iksanbro.aeroswashplate.client;

import com.mojang.datafixers.util.Pair;
import com.simibubi.create.CreateClient;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBox;
import io.github.iksanbro.aeroswashplate.content.swashplate.FrequencyInputs;
import io.github.iksanbro.aeroswashplate.content.swashplate.FrequencySlots;
import io.github.iksanbro.aeroswashplate.content.swashplate.RingBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.RingFaceSlot;
import io.github.iksanbro.aeroswashplate.foundation.RingLinkBehaviour;
import net.createmod.catnip.outliner.Outliner;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Outlines of the frequency slots of the swashplate rings while the player looks at them, like Create's redstone link.
 */
public final class FrequencySlotHover {
    private FrequencySlotHover() {
    }

    public static void onClientTick(final ClientTickEvent.Post event) {
        final Minecraft minecraft = Minecraft.getInstance();
        final HitResult target = minecraft.hitResult;
        if (minecraft.level == null || !(target instanceof final BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        final BlockPos pos = hit.getBlockPos();
        final BlockEntity blockEntity = minecraft.level.getBlockEntity(pos);
        if (!(blockEntity instanceof final FrequencyInputs inputs)) {
            return;
        }
        final Direction face = hit.getDirection();
        if (!RingBlockEntity.SIDES.test(blockEntity.getBlockState(), face)) {
            return;
        }
        final FrequencySlots.Hit hovered = FrequencySlots.find(blockEntity, face, hit.getLocation());
        for (final RingLinkBehaviour link : inputs.frequencyInputs()) {
            for (final boolean first : new boolean[]{true, false}) {
                final RingFaceSlot slot = link.slot(first);
                if (slot.fixedSide() != null && slot.fixedSide() != face) {
                    continue;
                }
                slot.fromSide(face);
                final boolean isHovered = hovered != null && hovered.behaviour() == link && hovered.first() == first;
                final Component label = Component.translatable(first ? "create.logistics.firstFrequency" : "create.logistics.secondFrequency");
                final ValueBox box = new ValueBox(label, new AABB(Vec3.ZERO, Vec3.ZERO).inflate(0.25), pos).passive(!isHovered);
                final boolean empty = link.frequency(first).isEmpty();
                if (!empty) {
                    box.wideOutline();
                }
                Outliner.getInstance().showOutline(Pair.of(first, pos), box.transform(slot)).highlightFace(face);
                if (isHovered) {
                    final List<MutableComponent> tip = new ArrayList<>();
                    tip.add(link.title().copy());
                    tip.add(label.copy().withStyle(net.minecraft.ChatFormatting.GRAY));
                    tip.add(Component.translatable(empty ? "create.logistics.filter.click_to_set" : "create.logistics.filter.click_to_replace"));
                    CreateClient.VALUE_SETTINGS_HANDLER.showHoverTip(tip);
                }
            }
        }
    }
}
