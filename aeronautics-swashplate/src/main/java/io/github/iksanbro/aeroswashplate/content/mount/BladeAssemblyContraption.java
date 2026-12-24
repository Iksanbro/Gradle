package io.github.iksanbro.aeroswashplate.content.mount;

import dev.simulated_team.simulated.util.assembly.SimAssemblyContraption;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Simulated's block gathering for the blades of a rotor mount: the mount and the shafts on both ends of its axis stay in
 * place, everything attached to its sides is moved.
 */
final class BladeAssemblyContraption extends SimAssemblyContraption {
    private final BlockPos front;
    private final BlockPos back;

    BladeAssemblyContraption(final BlockPos mount, final Direction.Axis axis) {
        super(mount, true);
        this.front = mount.relative(axis, 1);
        this.back = mount.relative(axis, -1);
    }

    @Override
    protected boolean isAnchoringBlockAt(final BlockPos pos) {
        return super.isAnchoringBlockAt(pos) || pos.equals(this.front) || pos.equals(this.back);
    }
}
