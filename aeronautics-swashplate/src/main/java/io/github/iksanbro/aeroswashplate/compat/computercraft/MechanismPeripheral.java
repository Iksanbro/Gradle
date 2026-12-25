package io.github.iksanbro.aeroswashplate.compat.computercraft;

import dan200.computercraft.api.peripheral.IPeripheral;
import org.jetbrains.annotations.Nullable;

/**
 * A block of this mod for the computers of CC: Tweaked.
 */
abstract class MechanismPeripheral<T> implements IPeripheral {
    final T block;
    private final String type;

    MechanismPeripheral(final String type, final T block) {
        this.type = type;
        this.block = block;
    }

    @Override
    public final String getType() {
        return this.type;
    }

    @Override
    public final Object getTarget() {
        return this.block;
    }

    @Override
    public final boolean equals(@Nullable final IPeripheral other) {
        return other != null && other.getClass() == this.getClass() && ((MechanismPeripheral<?>) other).block == this.block;
    }
}
