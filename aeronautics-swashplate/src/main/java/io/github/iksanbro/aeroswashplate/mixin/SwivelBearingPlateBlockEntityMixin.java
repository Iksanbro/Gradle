package io.github.iksanbro.aeroswashplate.mixin;

import dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity;
import dev.simulated_team.simulated.content.blocks.swivel_bearing.link_block.SwivelBearingPlateBlockEntity;
import io.github.iksanbro.aeroswashplate.foundation.AeroBearing;
import io.github.iksanbro.aeroswashplate.foundation.PlateLinks;
import io.github.iksanbro.aeroswashplate.foundation.PlateOwnership;
import io.github.iksanbro.aeroswashplate.loot.AeroPlateLootModifier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Our bearings reuse Simulated's link plate. Breaking a plate normally destroys a swivel bearing (without drops) and
 * drops a swivel bearing from the plate. For our bearings the bearing itself is dropped and the plate drops nothing
 * (see {@link AeroPlateLootModifier}).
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
            // (the plate of a craft that was copied can still name the bearing of the original: that one stays)
            if (!PlateLinks.isStray((BlockEntity) (Object) this)
                    && (!(level.getBlockEntity(this.parent) instanceof final SwivelBearingBlockEntity bearing)
                    || ((BlockEntity) (Object) this).getBlockPos().equals(bearing.getPlatePos()))) {
                level.destroyBlock(this.parent, true);
            }
            ci.cancel();
        }
    }

    @Override
    public @Nullable BlockPos aeroswashplate$bearing() {
        return this.parent;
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
