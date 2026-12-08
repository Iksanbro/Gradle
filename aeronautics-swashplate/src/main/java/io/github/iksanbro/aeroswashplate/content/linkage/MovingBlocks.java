package io.github.iksanbro.aeroswashplate.content.linkage;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Blocks that an assembly is moving into (or out of) a sub-level right now. Their removal from the old place is no
 * reason to drop their links. Sable first copies every block to its new place, then clears the old places, so an
 * entry stays until the old block is removed ({@link #consume}). (The blocks are also tagged
 * {@code sable:silent_assembly_removal}, which keeps Sable from handing the old block entity to the removal at all.)
 */
public final class MovingBlocks {
    private static final Map<Level, Set<BlockPos>> MOVING = Collections.synchronizedMap(new WeakHashMap<>());

    private MovingBlocks() {
    }

    public static void start(final Level level, final BlockPos pos) {
        MOVING.computeIfAbsent(level, l -> Collections.synchronizedSet(new HashSet<>())).add(pos.immutable());
    }

    /**
     * @return whether the block at {@code pos} is being moved away; the mark is used up
     */
    public static boolean consume(final Level level, final BlockPos pos) {
        final Set<BlockPos> moving = MOVING.get(level);
        return moving != null && moving.remove(pos);
    }
}
