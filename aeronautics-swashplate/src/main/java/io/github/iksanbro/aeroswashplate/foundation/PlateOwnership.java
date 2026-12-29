package io.github.iksanbro.aeroswashplate.foundation;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * Implemented by Simulated's swivel bearing link plate through a mixin.
 * A plate that belongs to one of our bearings must not drop a plain swivel bearing: our bearing drops itself instead.
 */
public interface PlateOwnership {
    boolean aeroswashplate$belongsToAeroBearing();

    /**
     * @return where the bearing is that the plate belongs to, as far as the plate knows
     */
    @Nullable BlockPos aeroswashplate$bearing();
}
