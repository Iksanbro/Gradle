package io.github.iksanbro.aeroswashplate.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.simulated_team.simulated.index.SimBlockMovementChecks;
import dev.simulated_team.simulated.util.assembly.SimAssemblyContraption;
import io.github.iksanbro.aeroswashplate.content.linkage.ConnectorAttachment;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Simulated's gathering of the blocks of a structure: glue and diagonal attachment never pass through a pitch link
 * connector (see {@link ConnectorAttachment}). Face attachment is handled by Create's attached checks.
 */
@Mixin(value = SimAssemblyContraption.class, remap = false)
public abstract class SimAssemblyContraptionMixin {

    @WrapOperation(method = "moveBlock", at = @At(value = "INVOKE",
            target = "Ldev/simulated_team/simulated/util/assembly/SimAssemblyContraption;checkAndCacheGlue(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;)Z"))
    private boolean aeroswashplate$glueStopsAtConnectors(final SimAssemblyContraption self, final LevelAccessor level,
                                                         final BlockPos from, final BlockPos offset, final Operation<Boolean> original) {
        // Simulated passes the offset to the neighbour, not its position
        return original.call(self, level, from, offset) && ConnectorAttachment.mayJoin(level, from, from.offset(offset));
    }

    @WrapOperation(method = "moveBlock", at = @At(value = "INVOKE",
            target = "Ldev/simulated_team/simulated/index/SimBlockMovementChecks;checkIsBlockAttachedTowards(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;)Z"))
    private static boolean aeroswashplate$diagonalStopsAtConnectors(final BlockState state, final Level level, final BlockPos pos,
                                                                    final BlockPos towards, final Operation<Boolean> original) {
        return original.call(state, level, pos, towards) && ConnectorAttachment.mayJoin(level, pos, pos.offset(towards));
    }
}
