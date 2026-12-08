package io.github.iksanbro.aeroswashplate.content.swashplate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * The rings on the shaft next to a rotor bearing: the upper ring right next to the bearing, the lower ring next to it
 * (or right next to the bearing without an upper ring).
 *
 * @param upper the upper ring (collective), if any
 * @param lower the lower ring (cyclic), if any
 */
public record RingStack(@Nullable UpperRingBlockEntity upper, @Nullable SwashplateBlockEntity lower) {

    /**
     * @param from the bearing
     * @param away the direction from the bearing along its axis to look in
     */
    public static @Nullable RingStack find(final Level level, final BlockPos from, final Direction away) {
        final BlockEntity first = level.getBlockEntity(from.relative(away));
        if (first instanceof final UpperRingBlockEntity upper && upper.getAxis() == away.getAxis()) {
            final BlockEntity second = level.getBlockEntity(from.relative(away, 2));
            final SwashplateBlockEntity lower = second instanceof final SwashplateBlockEntity ring && ring.getAxis() == away.getAxis()
                    ? ring : null;
            return new RingStack(upper, lower);
        }
        if (first instanceof final SwashplateBlockEntity lower && lower.getAxis() == away.getAxis()) {
            return new RingStack(null, lower);
        }
        return null;
    }

    /**
     * @return the pitch both rings together give (the lower ring tilts, the upper ring adds its collective)
     */
    public SwashplateState state() {
        final SwashplateState base = this.lower != null ? this.lower.getState() : SwashplateState.NEUTRAL;
        if (this.upper == null) {
            return base;
        }
        return new SwashplateState(base.collectiveDeg() + this.upper.getCollectiveDegrees(), new Vector3d(base.cyclicDeg()));
    }

    public double phaseDegrees() {
        return this.lower != null ? this.lower.getPhaseDegrees() : 0.0;
    }
}
