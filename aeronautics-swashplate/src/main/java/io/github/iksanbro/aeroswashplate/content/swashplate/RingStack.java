package io.github.iksanbro.aeroswashplate.content.swashplate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * The rings on the shaft next to a rotor bearing.
 *
 * @param first       the ring right next to the bearing: an upper ring, a repeater ring or a lower ring
 * @param lowerBehind the lower ring behind an upper ring, if any
 */
public record RingStack(RingBlockEntity first, @Nullable SwashplateBlockEntity lowerBehind) {

    /**
     * @param from the bearing
     * @param away the direction from the bearing along its axis to look in
     */
    public static @Nullable RingStack find(final Level level, final BlockPos from, final Direction away) {
        final BlockEntity first = level.getBlockEntity(from.relative(away));
        if (!(first instanceof final RingBlockEntity ring) || ring.getAxis() != away.getAxis()) {
            return null;
        }
        SwashplateBlockEntity behind = null;
        if (ring instanceof UpperRingBlockEntity
                && level.getBlockEntity(from.relative(away, 2)) instanceof final SwashplateBlockEntity lower
                && lower.getAxis() == away.getAxis()) {
            behind = lower;
        }
        return new RingStack(ring, behind);
    }

    public @Nullable UpperRingBlockEntity upper() {
        return this.first instanceof final UpperRingBlockEntity upper ? upper : null;
    }

    public @Nullable RepeaterRingBlockEntity repeater() {
        return this.first instanceof final RepeaterRingBlockEntity repeater ? repeater : null;
    }

    /**
     * @return the lower ring (servos, cyclic pitch) of this stack
     */
    public @Nullable SwashplateBlockEntity lower() {
        return this.first instanceof final SwashplateBlockEntity lower ? lower : this.lowerBehind;
    }

    public boolean contains(final RingBlockEntity ring) {
        return this.first == ring || this.lowerBehind == ring;
    }

    /**
     * @return the pitch the rings give the blades of the rotor
     */
    public SwashplateState state() {
        return this.first.pitchState();
    }

    public double phaseDegrees() {
        return this.first.phaseDegrees();
    }
}
