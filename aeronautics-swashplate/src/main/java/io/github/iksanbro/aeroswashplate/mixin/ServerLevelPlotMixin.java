package io.github.iksanbro.aeroswashplate.mixin;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minecraft remembers the last few chunks it was asked for until the end of the tick. Asked for a place where no
 * sub-level is, Sable hands out an empty chunk, and that was remembered too: a craft assembled there in the same tick got
 * its blocks, but whoever looked for them saw the empty chunk. Sable then found no block entities to give their data
 * back to: pitch links were gone from some blades (the rotors no longer matched and turned the craft), settings were back
 * at their defaults. A chunk that comes or goes is asked for anew.
 */
@Mixin(value = ServerLevelPlot.class, remap = false)
public abstract class ServerLevelPlotMixin {

    @Shadow
    public abstract ServerSubLevel getSubLevel();

    @Inject(method = {"addChunkHolder", "onRemoveChunkHolder"}, at = @At("TAIL"))
    private void aeroswashplate$forgetOldChunk(final CallbackInfo ci) {
        ((ServerChunkCacheInvoker) this.getSubLevel().getLevel().getChunkSource()).aeroswashplate$clearCache();
    }
}
