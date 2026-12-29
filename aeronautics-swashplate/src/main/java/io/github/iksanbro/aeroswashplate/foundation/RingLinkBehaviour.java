package io.github.iksanbro.aeroswashplate.foundation;

import com.simibubi.create.content.redstone.link.LinkBehaviour;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.apache.commons.lang3.tuple.Pair;

import java.util.function.IntConsumer;

/**
 * A redstone link receiver (two frequency items, like Create's redstone link) that can exist several times in one
 * block entity: each has its own behaviour type and its own NBT key. Create's own click handling and rendering only
 * know the single standard link behaviour, so these slots are handled by {@link FrequencySlots}.
 * <p>
 * A receiver without any frequency item ignores the network: by default only direct redstone counts.
 */
public class RingLinkBehaviour extends LinkBehaviour {
    private final BehaviourType<?> type;
    private final String key;
    private final IntConsumer callback;
    private final FaceSlot first;
    private final FaceSlot second;
    private Component title;

    public RingLinkBehaviour(final SmartBlockEntity blockEntity, final BehaviourType<?> type, final String key,
                             final FaceSlot first, final FaceSlot second, final IntConsumer callback) {
        super(blockEntity, Pair.of(first, second));
        this.type = type;
        this.key = key;
        this.callback = callback;
        this.first = first;
        this.second = second;
    }

    /**
     * @param newTitle what the frequency is for, shown when the slots are looked at
     */
    public RingLinkBehaviour titled(final Component newTitle) {
        this.title = newTitle;
        return this;
    }

    public Component title() {
        return this.title != null ? this.title : Component.translatable("create.logistics.frequency");
    }

    public FaceSlot slot(final boolean firstSlot) {
        return firstSlot ? this.first : this.second;
    }

    public ItemStack frequency(final boolean firstSlot) {
        final Couple<RedstoneLinkNetworkHandler.Frequency> key = this.getNetworkKey();
        return key.get(firstSlot).getStack();
    }

    public boolean hasFrequency() {
        return !this.frequency(true).isEmpty() || !this.frequency(false).isEmpty();
    }

    @Override
    public BehaviourType<?> getType() {
        return this.type;
    }

    @Override
    public boolean isListening() {
        return true;
    }

    @Override
    public int getTransmittedStrength() {
        return 0;
    }

    @Override
    public void setReceivedStrength(final int strength) {
        this.callback.accept(this.hasFrequency() ? strength : 0);
    }

    @Override
    public void setFrequency(final boolean firstSlot, final ItemStack stack) {
        super.setFrequency(firstSlot, stack);
        if (!this.hasFrequency()) {
            this.callback.accept(0);
        }
    }

    @Override
    public void write(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        final CompoundTag own = new CompoundTag();
        super.write(own, registries, clientPacket);
        tag.put(this.key, own);
    }

    @Override
    public void read(final CompoundTag tag, final HolderLookup.Provider registries, final boolean clientPacket) {
        super.read(tag.getCompound(this.key), registries, clientPacket);
    }

    /**
     * Takes over the frequency another receiver of the block was saved with.
     *
     * @param saved what that one wrote
     */
    public void takeOver(final RingLinkBehaviour other, final CompoundTag saved, final HolderLookup.Provider registries) {
        super.read(saved.getCompound(other.key), registries, false);
    }

    @Override
    public String getClipboardKey() {
        return "Frequencies" + this.key;
    }
}
