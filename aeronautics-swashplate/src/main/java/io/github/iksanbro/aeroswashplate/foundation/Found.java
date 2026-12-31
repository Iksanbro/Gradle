package io.github.iksanbro.aeroswashplate.foundation;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Another block entity that one has found around it. The parts of a rotor head ask each other where the rotor, the rings and the hub are
 * dozens of times in a tick, and what was found once is there for the rest of it.
 * <p>
 * Only what is there is remembered: what is missing may come in the next moment.
 */
public final class Found<T extends BlockEntity> {
    private @Nullable T found;
    private long time;

    /**
     * @return what was found in this tick, null if it has to be looked for
     */
    public @Nullable T get(final Level level) {
        final T known = this.found;
        return known != null && this.time == level.getGameTime() && !known.isRemoved() ? known : null;
    }

    /**
     * @return the same
     */
    public T keep(final Level level, final T blockEntity) {
        this.found = blockEntity;
        this.time = level.getGameTime();
        return blockEntity;
    }
}
