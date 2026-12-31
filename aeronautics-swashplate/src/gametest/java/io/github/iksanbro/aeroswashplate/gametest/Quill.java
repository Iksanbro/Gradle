package io.github.iksanbro.aeroswashplate.gametest;

import dev.ryanhcode.sable.api.schematic.SubLevelSchematicSerializationContext;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * The schematic and quill of Create saves a craft in the game of the player, with what that knows of the blocks: what the server never
 * sent is not in the schematic. There is no player in the tests, so what a schematic takes from a block goes through the data for the
 * clients first.
 */
public final class Quill {
    private static boolean saves;

    private Quill() {
    }

    static <T> T save(final Supplier<T> schematic) {
        saves = true;
        try {
            return schematic.get();
        } finally {
            saves = false;
        }
    }

    /**
     * @return what a player would save of a block, null if nobody saves a schematic now
     */
    public static @Nullable CompoundTag data(final BlockEntity blockEntity, final HolderLookup.Provider registries) {
        if (!saves || !(blockEntity.getBlockState().getBlock() instanceof final EntityBlock block)) {
            return null;
        }
        final BlockEntity known = block.newBlockEntity(blockEntity.getBlockPos(), blockEntity.getBlockState());
        if (known == null) {
            return null;
        }
        known.setLevel(blockEntity.getLevel());
        saves = false;
        // (the server told the player before anybody made a schematic)
        final SubLevelSchematicSerializationContext context = SubLevelSchematicSerializationContext.getCurrentContext();
        SubLevelSchematicSerializationContext.setCurrentContext(null);
        try {
            known.handleUpdateTag(blockEntity.getUpdateTag(registries), registries);
            SubLevelSchematicSerializationContext.setCurrentContext(context);
            return known.saveWithId(registries);
        } finally {
            SubLevelSchematicSerializationContext.setCurrentContext(context);
            saves = true;
        }
    }
}
