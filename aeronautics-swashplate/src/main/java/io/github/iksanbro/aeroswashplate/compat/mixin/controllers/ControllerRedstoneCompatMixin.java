package io.github.iksanbro.aeroswashplate.compat.mixin.controllers;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.iksanbro.aeroswashplate.compat.gadgets.LinkerFaces;
import io.github.iksanbro.aeroswashplate.foundation.PercentInputs;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Where the controllers of Create Aeronautics: Gadgets &amp; Gizmos turn their value into redstone for a linked face: see
 * {@link LinkerFaces}. If another version of that mod does it elsewhere, its redstone is still there.
 */
@Mixin(targets = "com.rieno.gadgetsandgizmos.content.ControllerRedstoneCompat")
public abstract class ControllerRedstoneCompatMixin {
    @WrapOperation(method = "writeTarget(Lnet/minecraft/world/level/Level;Lcom/rieno/gadgetsandgizmos/lib/control/ControllerDirectTargetReference;Lnet/minecraft/world/level/block/entity/BlockEntity;Ljava/lang/String;FZ)V",
            at = @At(value = "INVOKE", target = "Lcom/rieno/gadgetsandgizmos/content/ContraptionNetworkLinkerSignalBus;setPlaneSignal(Lnet/minecraft/world/level/Level;Ljava/util/UUID;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Ljava/lang/String;I)V"),
            require = 0)
    private static void aeroswashplate$givePercentage(final Level level, final UUID craft, final BlockPos plate, final Direction side, final String source,
                                                      final int strength, final Operation<Void> original, @Local(argsOnly = true) final float value,
                                                      @Local(argsOnly = true) final boolean redstoneOnly) {
        original.call(level, craft, plate, side, source, strength);
        LinkerFaces.give(level, plate, side, source, redstoneOnly ? PercentInputs.level(strength) : value, strength);
    }

    @Inject(method = "clearSource", at = @At("RETURN"), require = 0)
    private static void aeroswashplate$takeBack(final Level level, final String source, final CallbackInfo ci) {
        LinkerFaces.clear(level, source);
    }
}
