package io.github.iksanbro.aeroswashplate.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ryanhcode.sable.api.block.BlockSubLevelLiftProvider;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.iksanbro.aeroswashplate.content.rotor.RotorRegistry;
import it.unimi.dsi.fastutil.objects.ObjectCollection;
import it.unimi.dsi.fastutil.objects.ObjectLists;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Sails of rotors and their blades are handled by the rotor's blade element model.
 * Sable's own sail lift is skipped for those sub-levels, otherwise every sail would be counted twice.
 */
@Mixin(value = ServerSubLevel.class, remap = false)
public abstract class ServerSubLevelMixin {

    @ModifyExpressionValue(
            method = "prePhysicsTick",
            at = @At(value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/sublevel/plot/ServerLevelPlot;getLiftProviders()Lit/unimi/dsi/fastutil/objects/ObjectCollection;")
    )
    private ObjectCollection<BlockSubLevelLiftProvider.LiftProviderContext> aeroswashplate$skipRotorSails(
            final ObjectCollection<BlockSubLevelLiftProvider.LiftProviderContext> original) {
        if (original.isEmpty()) {
            return original;
        }
        final ServerSubLevel self = (ServerSubLevel) (Object) this;
        if (RotorRegistry.isManaged(self.getLevel(), self.getUniqueId())) {
            return ObjectLists.emptyList();
        }
        return original;
    }
}
