package io.github.iksanbro.aeroswashplate.foundation;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * What becomes of the bodies, places and ids the blocks of a craft know each other by when the craft is copied. A block that
 * took them along unchanged would mean the blocks of the original.
 */
public interface CopyMap {
    /**
     * @return the body of the copy that stands for a body (a sub-level), {@code null} if that one is not copied along
     */
    @Nullable UUID body(UUID body);

    /**
     * @return where a block of such a body is in the copy, {@code null} if it is not copied along
     */
    @Nullable BlockPos block(UUID body, BlockPos pos);

    /**
     * @return the id something has in the copy: the same one for all blocks of the copy, another one in every copy
     */
    UUID id(UUID id);

    /**
     * Gives an id in the data of a block its new value.
     */
    default void rename(final CompoundTag tag, final String key) {
        if (tag.hasUUID(key)) {
            tag.putUUID(key, this.id(tag.getUUID(key)));
        }
    }
}
