package io.github.iksanbro.aeroswashplate.mixin;

import net.minecraft.server.level.ServerChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ServerChunkCache.class)
public interface ServerChunkCacheInvoker {
    /**
     * Forgets the last few chunks that were asked for
     */
    @Invoker("clearCache")
    void aeroswashplate$clearCache();
}
