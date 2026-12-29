package io.github.iksanbro.aeroswashplate.content.linkage;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Rotation;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Blocks that an assembly is moving into (or out of) a sub-level right now. Their removal from the old place is no
 * reason to drop their links. Sable first copies every block to its new place, then clears the old places, so an
 * entry stays until the old block is removed ({@link #consume}). Meanwhile a moving block must not break because the
 * block it hangs on is cleared first: it would drop itself while its copy lives on. (The blocks are also tagged
 * {@code sable:silent_assembly_removal}, which keeps Sable from handing the old block entity to the removal at all.)
 */
public final class MovingBlocks {
    /**
     * A move takes place within one tick: an older mark was left by a move that never cleared its old place
     */
    private static final long MAX_AGE = 2;
    private static final Map<Level, Map<BlockPos, Long>> MOVING = Collections.synchronizedMap(new WeakHashMap<>());
    private static Rotation turn = Rotation.NONE;

    private MovingBlocks() {
    }

    /**
     * Set by {@code SubLevelAssemblyHelperMixin} while Sable moves blocks.
     */
    public static void turning(final Rotation rotation) {
        turn = rotation;
    }

    /**
     * @return how the blocks that are moved right now are turned: a craft that landed facing another way is put back into the world
     * that way
     */
    public static Rotation turn() {
        return turn;
    }

    public static void start(final Level level, final BlockPos pos) {
        MOVING.computeIfAbsent(level, l -> Collections.synchronizedMap(new HashMap<>())).put(pos.immutable(), level.getGameTime());
    }

    /**
     * Marks the new place of a moving block, which may arrive before its neighbours. It is not used up, it expires.
     */
    public static void arriving(final Level level, final BlockPos pos) {
        start(level, pos);
    }

    /**
     * @return whether the block at {@code pos} is being moved away right now
     */
    public static boolean isMoving(final LevelAccessor level, final BlockPos pos) {
        if (!(level instanceof final Level real)) {
            return false;
        }
        final Map<BlockPos, Long> moving = MOVING.get(real);
        final Long time = moving != null ? moving.get(pos) : null;
        return time != null && real.getGameTime() - time <= MAX_AGE;
    }

    /**
     * @return whether the block at {@code pos} is being moved away; the mark is used up
     */
    public static boolean consume(final Level level, final BlockPos pos) {
        final Map<BlockPos, Long> moving = MOVING.get(level);
        final Long time = moving != null ? moving.remove(pos) : null;
        return time != null && level.getGameTime() - time <= MAX_AGE;
    }
}
