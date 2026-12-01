package dev.wiremod.mixin;

import dev.wiremod.network.WireSignals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour.BlockStateBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({BlockStateBase.class})
public abstract class BlockStateBaseMixin {
   @Inject(
      method = {"getSignal"},
      at = {@At("RETURN")},
      cancellable = true
   )
   private void wiremod$addWireSignal(BlockGetter level, BlockPos pos, Direction direction, CallbackInfoReturnable<Integer> cir) {
      int wire = WireSignals.injected(level, pos, direction, false);
      if (wire > cir.getReturnValueI()) {
         cir.setReturnValue(wire);
      }
   }

   @Inject(
      method = {"getDirectSignal"},
      at = {@At("RETURN")},
      cancellable = true
   )
   private void wiremod$addWireDirectSignal(BlockGetter level, BlockPos pos, Direction direction, CallbackInfoReturnable<Integer> cir) {
      int wire = WireSignals.injected(level, pos, direction, true);
      if (wire > cir.getReturnValueI()) {
         cir.setReturnValue(wire);
      }
   }
}
