package io.github.iksanbro.aeroswashplate.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import org.spongepowered.asm.mixin.Mixin;

import java.util.ArrayList;
import java.util.Collection;

/**
 * When a craft leaves the loaded chunks, Sable saves everything that hangs together with it or touches it. A sub-level
 * destroyed in the same tick (a blade broken off, say) is still among them, but its body is gone: saving it threw
 * "Body has been removed" and took the server down. What is destroyed is not saved.
 * <p>
 * (Around the whole method: other mods add their own crafts to the list and return it at once, before a change at the end of the method
 * would see it.)
 */
@Mixin(value = SubLevelHelper.class, remap = false)
public abstract class SubLevelHelperMixin {

    @WrapMethod(method = "getLoadingDependencyChain")
    private static Collection<ServerSubLevel> aeroswashplate$leaveOutDestroyed(final ServerSubLevel subLevel,
                                                                               final Operation<Collection<ServerSubLevel>> original) {
        final Collection<ServerSubLevel> chain = original.call(subLevel);
        if (chain.stream().noneMatch(ServerSubLevel::isRemoved)) {
            return chain;
        }
        final Collection<ServerSubLevel> left = new ArrayList<>(chain);
        left.removeIf(ServerSubLevel::isRemoved);
        return left;
    }
}
