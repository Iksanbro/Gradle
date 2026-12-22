package io.github.iksanbro.aeroswashplate.mixin;

import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;

/**
 * When a craft leaves the loaded chunks, Sable saves everything that hangs together with it or touches it. A sub-level
 * destroyed in the same tick (a blade broken off, say) is still among them, but its body is gone: saving it threw
 * "Body has been removed" and took the server down. What is destroyed is not saved.
 */
@Mixin(value = SubLevelHelper.class, remap = false)
public abstract class SubLevelHelperMixin {

    @Inject(method = "getLoadingDependencyChain", at = @At("RETURN"))
    private static void aeroswashplate$leaveOutDestroyed(final ServerSubLevel subLevel, final CallbackInfoReturnable<Collection<ServerSubLevel>> cir) {
        cir.getReturnValue().removeIf(ServerSubLevel::isRemoved);
    }
}
