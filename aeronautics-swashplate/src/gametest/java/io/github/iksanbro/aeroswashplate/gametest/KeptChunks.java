package io.github.iksanbro.aeroswashplate.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.joml.Vector3dc;

import java.util.HashSet;
import java.util.Set;

/**
 * Keeps the chunks around a craft loaded, like the player who flies it would.
 */
final class KeptChunks {
    private static final int NEAR = 4;
    private static final int FAR = 6;

    private final ServerLevel level;
    private final Set<Long> kept = new HashSet<>();

    KeptChunks(final ServerLevel level) {
        this.level = level;
    }

    /**
     * Those around a place, and none that are far from it any more.
     */
    void follow(final Vector3dc at) {
        final ChunkPos here = new ChunkPos(BlockPos.containing(at.x(), 0.0, at.z()));
        this.keep(here);
        this.kept.removeIf(chunk -> {
            if (Math.max(Math.abs(ChunkPos.getX(chunk) - here.x), Math.abs(ChunkPos.getZ(chunk) - here.z)) > FAR) {
                this.level.setChunkForced(ChunkPos.getX(chunk), ChunkPos.getZ(chunk), false);
                return true;
            }
            return false;
        });
    }

    void keep(final ChunkPos middle) {
        for (int x = -NEAR; x <= NEAR; x++) {
            for (int z = -NEAR; z <= NEAR; z++) {
                // (the chunks of the test itself are held already, and stay so when the flight is over)
                final long chunk = ChunkPos.asLong(middle.x + x, middle.z + z);
                if (!this.level.getForcedChunks().contains(chunk) && this.kept.add(chunk)) {
                    this.level.setChunkForced(middle.x + x, middle.z + z, true);
                }
            }
        }
    }

    void release() {
        for (final long chunk : this.kept) {
            this.level.setChunkForced(ChunkPos.getX(chunk), ChunkPos.getZ(chunk), false);
        }
        this.kept.clear();
    }
}
