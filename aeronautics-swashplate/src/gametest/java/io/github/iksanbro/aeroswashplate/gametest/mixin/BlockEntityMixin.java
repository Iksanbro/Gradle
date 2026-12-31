package io.github.iksanbro.aeroswashplate.gametest.mixin;

import io.github.iksanbro.aeroswashplate.gametest.Quill;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * What a schematic takes from a block is what a player knows of it: see {@link Quill}.
 */
@Mixin(BlockEntity.class)
public abstract class BlockEntityMixin {
    @Inject(method = "saveWithId", at = @At("HEAD"), cancellable = true)
    private void aeroswashplate$asPlayersKnowIt(final HolderLookup.Provider registries, final CallbackInfoReturnable<CompoundTag> cir) {
        final CompoundTag known = Quill.data((BlockEntity) (Object) this, registries);
        if (known != null) {
            cir.setReturnValue(known);
        }
    }
}
