package io.github.iksanbro.aeroswashplate.foundation;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * {@link ScrollOptionBehaviour} with its own behaviour type and NBT key, see {@link KeyedScrollValueBehaviour}.
 */
public class KeyedScrollOptionBehaviour<E extends Enum<E> & INamedIconOptions> extends ScrollOptionBehaviour<E> {
    private final BehaviourType<?> type;
    private final String key;
    private final int optionCount;

    public KeyedScrollOptionBehaviour(final Class<E> options, final Component label, final SmartBlockEntity be,
                                      final ValueBoxTransform slot, final BehaviourType<?> type, final String key) {
        super(options, label, be, slot);
        this.type = type;
        this.key = key;
        this.optionCount = options.getEnumConstants().length;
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
            this.value = Math.floorMod(nbt.getInt(this.key), this.optionCount);
        }
    }

    @Override
    public String getClipboardKey() {
        return this.key;
    }

    /**
     * @see KeyedScrollValueBehaviour#netId()
     */
    @Override
    public int netId() {
        return KeyedScrollValueBehaviour.netIdOf(this.key);
    }
}
