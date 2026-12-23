package io.github.iksanbro.aeroswashplate.foundation;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Ticks the blocks of a craft that was just loaded (or just assembled) until the level does it.
 * <p>
 * Sable moves a craft from the first tick on, but Minecraft ticks the block entities of a chunk only once the entities of
 * that chunk have been read from the disk, on another thread: two ticks later, or more. Until then nothing held the
 * rotors of a craft loaded in flight: their blades flew off (and hit what was near), nothing drove them, the rings gave no
 * pitch, the craft fell and was lighter by its blades. When they came back, one rotor before the other, the craft got a
 * kick that turned it.
 * <p>
 * Sable calls the block entities it knows as {@link BlockEntitySubLevelActor actors} once per tick, right before it moves
 * the craft. There a block that the level has not ticked yet ticks itself.
 */
public final class EarlyTicks {
    private boolean tickedByLevel;
    private boolean early;
    private long earlyAt = Long.MIN_VALUE;

    /**
     * To be called at the start of every tick of the block entity.
     */
    public void ticked() {
        if (!this.early) {
            this.tickedByLevel = true;
        }
    }

    /**
     * @return whether the tick that runs now is one the level did not do
     */
    public boolean isEarly() {
        return this.early;
    }

    /**
     * @param gameTime the time of the level: a block ticks itself once per tick, however many ask for it
     * @param tick     the tick of the block entity, run if the level does not tick it yet
     */
    public void tickEarly(final long gameTime, final Runnable tick) {
        if (this.tickedByLevel || this.early || this.earlyAt == gameTime) {
            return;
        }
        this.earlyAt = gameTime;
        this.early = true;
        try {
            tick.run();
        } finally {
            this.early = false;
        }
    }

    /**
     * Makes sure that Sable knows a block entity on a craft as an actor. It learns of them when their block is set, and
     * can miss one whose block entity came later or was replaced (a craft assembled or loaded again).
     */
    public static void registerActor(final BlockEntity blockEntity) {
        if (blockEntity.getLevel() == null || blockEntity.getLevel().isClientSide
                || !(Sable.HELPER.getContaining(blockEntity) instanceof final ServerSubLevel subLevel) || subLevel.isRemoved()) {
            return;
        }
        for (final BlockEntitySubLevelActor actor : subLevel.getPlot().getBlockEntityActors()) {
            if (actor == blockEntity) {
                return;
            }
        }
        subLevel.getPlot().onBlockChange(blockEntity.getBlockPos(), blockEntity.getBlockState());
    }
}
