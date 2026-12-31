package io.github.iksanbro.aeroswashplate.gametest.mixin;

import com.simibubi.create.foundation.blockEntity.SyncedBlockEntity;
import io.github.iksanbro.aeroswashplate.gametest.Packets;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Counts what blocks send to the players, see {@link Packets}. Not part of the mod.
 */
@Mixin(SyncedBlockEntity.class)
public abstract class SyncedBlockEntityMixin {
    @Inject(method = "sendData", at = @At("HEAD"))
    private void aeroswashplate$count(final CallbackInfo ci) {
        Packets.sent((BlockEntity) (Object) this);
    }
}
