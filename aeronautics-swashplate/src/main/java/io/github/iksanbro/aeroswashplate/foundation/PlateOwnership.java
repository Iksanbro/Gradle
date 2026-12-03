package io.github.iksanbro.aeroswashplate.foundation;

/**
 * Implemented by Simulated's swivel bearing link plate through a mixin.
 * A plate that belongs to one of our bearings must not drop a plain swivel bearing: our bearing drops itself instead.
 */
public interface PlateOwnership {
    boolean aeroswashplate$belongsToAeroBearing();
}
