package io.github.iksanbro.aeroswashplate.foundation;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/**
 * Numbers out of the data of a block. A broken one (left by a crash, or written by hand) would get into the physics, spoil everything that is
 * worked out from it and be saved again: it would never go away.
 */
public final class Saved {
    private Saved() {
    }

    /**
     * @param most the largest number that makes sense there, either way
     * @return the number saved under a key, 0 if there is none or it is broken
     */
    public static double number(final CompoundTag tag, final String key, final double most) {
        return sound(tag.getDouble(key), most);
    }

    /**
     * @return a number in a list, 0 if there is none or it is broken
     */
    public static double number(final ListTag list, final int index, final double most) {
        return sound(list.getDouble(index), most);
    }

    /**
     * @return the number, 0 if it is broken: not a number at all, or more than makes sense
     */
    public static double sound(final double number, final double most) {
        return Math.abs(number) <= most ? number : 0.0;
    }
}
