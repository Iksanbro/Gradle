package io.github.iksanbro.aeroswashplate.mixin;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import io.github.iksanbro.aeroswashplate.content.linkage.MovingBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A craft that landed facing another way is put back into the world that way. Sable turns the states of its blocks, but does not tell
 * them by how much: a block that keeps something for each of its sides has to know (see {@link MovingBlocks#turn}).
 */
@Mixin(value = SubLevelAssemblyHelper.class, remap = false)
public abstract class SubLevelAssemblyHelperMixin {

    @Inject(method = "moveBlocks", at = @At("HEAD"))
    private static void aeroswashplate$noteTurn(final ServerLevel level, final SubLevelAssemblyHelper.AssemblyTransform transform,
                                                final Iterable<BlockPos> blocks, final CallbackInfo ci) {
        MovingBlocks.turning(transform.getRotation());
    }

    @Inject(method = "moveBlocks", at = @At("RETURN"))
    private static void aeroswashplate$forgetTurn(final ServerLevel level, final SubLevelAssemblyHelper.AssemblyTransform transform,
                                                  final Iterable<BlockPos> blocks, final CallbackInfo ci) {
        MovingBlocks.turning(Rotation.NONE);
    }
}
