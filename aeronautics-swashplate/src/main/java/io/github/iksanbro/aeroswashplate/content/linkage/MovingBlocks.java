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
    private static final Map<Level, Marks> MOVING = Collections.synchronizedMap(new WeakHashMap<>());
    private static Rotation turn = Rotation.NONE;

    private MovingBlocks() {
    }

    /**
     * The places of a level that blocks leave and those they arrive at, and when they were marked.
     */
    private static final class Marks {
        private final Map<BlockPos, Long> leaving = new HashMap<>();
        private final Map<BlockPos, Long> arriving = new HashMap<>();
        private long last;

        synchronized void put(final boolean leaves, final BlockPos pos, final long now) {
            if (now != this.last) {
                // the marks that nobody has used up go with the next ones
                this.last = now;
                this.leaving.values().removeIf(time -> !isFresh(time, now));
                this.arriving.values().removeIf(time -> !isFresh(time, now));
            }
            (leaves ? this.leaving : this.arriving).put(pos.immutable(), now);
        }

        synchronized boolean isMarked(final BlockPos pos, final boolean onlyLeaving, final long now) {
            return isFresh(this.leaving.get(pos), now) || !onlyLeaving && isFresh(this.arriving.get(pos), now);
        }

        synchronized boolean take(final BlockPos pos, final long now) {
            return isFresh(this.leaving.remove(pos), now);
        }

        synchronized int size() {
            return this.leaving.size() + this.arriving.size();
        }

        private static boolean isFresh(final Long time, final long now) {
            return time != null && now - time <= MAX_AGE;
        }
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

    /**
     * Marks the old place of a block that is moved.
     */
    public static void leaving(final Level level, final BlockPos pos) {
        MOVING.computeIfAbsent(level, l -> new Marks()).put(true, pos, level.getGameTime());
    }

    /**
     * Marks its new place, where it may arrive before its neighbours. That mark is not used up, it expires.
     */
    public static void arriving(final Level level, final BlockPos pos) {
        MOVING.computeIfAbsent(level, l -> new Marks()).put(false, pos, level.getGameTime());
    }

    /**
     * @return whether the block at {@code pos} is being moved away or has just arrived there
     */
    public static boolean isMoving(final LevelAccessor level, final BlockPos pos) {
        return level instanceof final Level real && isMarked(real, pos, false);
    }

    /**
     * @return whether the block at {@code pos} is being moved away
     */
    public static boolean isLeaving(final Level level, final BlockPos pos) {
        return isMarked(level, pos, true);
    }

    private static boolean isMarked(final Level level, final BlockPos pos, final boolean onlyLeaving) {
        final Marks marks = MOVING.get(level);
        return marks != null && marks.isMarked(pos, onlyLeaving, level.getGameTime());
    }

    /**
     * @return whether the block at {@code pos} is being moved away; the mark is used up
     */
    public static boolean consume(final Level level, final BlockPos pos) {
        final Marks marks = MOVING.get(level);
        return marks != null && marks.take(pos, level.getGameTime());
    }

    /**
     * @return how many places of a level are marked
     */
    public static int marked(final Level level) {
        final Marks marks = MOVING.get(level);
        return marks != null ? marks.size() : 0;
    }
}
