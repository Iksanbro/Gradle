package io.github.iksanbro.aeroswashplate.foundation;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * A {@link ScrollValueBehaviour} with its own behaviour type and NBT key, so several of them can live on one block
 * entity (Create keys behaviours by type and every scroll value saves under the same "ScrollValue" key).
 */
public class KeyedScrollValueBehaviour extends ScrollValueBehaviour {
    private final BehaviourType<?> type;
    private final String key;

    public KeyedScrollValueBehaviour(final Component label, final SmartBlockEntity be, final ValueBoxTransform slot,
                                     final BehaviourType<?> type, final String key) {
        super(label, be, slot);
        this.type = type;
        this.key = key;
    }

    @Override
    public BehaviourType<?> getType() {
        return this.type;
    }

    @Override
    public void write(final CompoundTag nbt, final HolderLookup.Provider registries, final boolean clientPacket) {
        nbt.putInt(this.key, this.value);
    }

    @Override
    public void read(final CompoundTag nbt, final HolderLookup.Provider registries, final boolean clientPacket) {
        if (nbt.contains(this.key)) {
            this.value = nbt.getInt(this.key);
        }
    }

    @Override
    public String getClipboardKey() {
        return this.key;
    }
}
