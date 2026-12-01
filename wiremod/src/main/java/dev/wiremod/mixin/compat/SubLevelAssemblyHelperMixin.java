package dev.wiremod.mixin.compat;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper.AssemblyTransform;
import dev.wiremod.network.WireNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(
   targets = {"dev.ryanhcode.sable.api.SubLevelAssemblyHelper"},
   remap = false
)
public abstract class SubLevelAssemblyHelperMixin {
   @Inject(
      method = {"moveBlocks"},
      at = {@At("HEAD")},
      require = 0,
      remap = false
   )
   private static void wiremod$moveWireNodes(ServerLevel level, AssemblyTransform transform, Iterable<BlockPos> blocks, CallbackInfo ci) {
      if (transform.getLevel() == level) {
         WireNetwork.moveWithBlocks(level, blocks, pos -> transform.apply(pos), transform.getRotation());
      }
   }
}
