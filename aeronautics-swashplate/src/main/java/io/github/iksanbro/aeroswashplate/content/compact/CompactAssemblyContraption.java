package io.github.iksanbro.aeroswashplate.content.compact;

import dev.simulated_team.simulated.util.assembly.SimAssemblyContraption;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Simulated's block gathering for a compact rotor bearing: the bearing and the shafts on both ends of its axis stay
 * in place, everything attached to the four sides is moved.
 */
public class CompactAssemblyContraption extends SimAssemblyContraption {
    private final BlockPos front;
    private final BlockPos back;

    public CompactAssemblyContraption(final BlockPos bearing, final Direction.Axis axis) {
        super(bearing, true);
        this.front = bearing.relative(axis, 1);
        this.back = bearing.relative(axis, -1);
    }

    @Override
    protected boolean isAnchoringBlockAt(final BlockPos pos) {
        return super.isAnchoringBlockAt(pos) || pos.equals(this.front) || pos.equals(this.back);
    }
}
