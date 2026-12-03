package io.github.iksanbro.aeroswashplate.mixin;

import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.AeroBearing;
import io.github.iksanbro.aeroswashplate.foundation.PlateOwnership;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Our bearings reuse Simulated's link plate. Breaking a plate normally destroys a swivel bearing (without drops) and
 * drops a swivel bearing from the plate. For our bearings the bearing itself is dropped and the plate drops nothing
 * (see {@link io.github.iksanbro.aeroswashplate.loot.AeroPlateLootModifier}).
 */
@Mixin(value = SwivelBearingPlateBlockEntity.class, remap = false)
public abstract class SwivelBearingPlateBlockEntityMixin implements PlateOwnership {

    @Shadow
    private BlockPos parent;

    @Unique
    private boolean aeroswashplate$parentWasAeroBearing;

    @Inject(method = "destroyBearing", at = @At("HEAD"), cancellable = true)
    private void aeroswashplate$destroyAeroBearing(final CallbackInfo ci) {
        final Level level = ((BlockEntity) (Object) this).getLevel();
        if (this.parent == null || level == null) {
            return;
        }

        if (level.getBlockState(this.parent).getBlock() instanceof AeroBearing) {
            this.aeroswashplate$parentWasAeroBearing = true;
            level.destroyBlock(this.parent, true);
            ci.cancel();
        }
    }

    @Override
    public boolean aeroswashplate$belongsToAeroBearing() {
        if (this.aeroswashplate$parentWasAeroBearing) {
            return true;
        }
        final Level level = ((BlockEntity) (Object) this).getLevel();
        return this.parent != null && level != null && level.getBlockState(this.parent).getBlock() instanceof AeroBearing;
    }
}
